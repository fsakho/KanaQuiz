package fr.enssat.kanaquiz.fsakho_damal

import io.socket.client.Ack
import io.socket.client.IO
import io.socket.client.Socket
import io.socket.emitter.Emitter
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.URI
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

internal object SocketIoBattleRoomService : BattleRoomService {
    private const val SERVER = "https://websockets-481512577946.europe-west9.run.app"
    private val http = OkHttpClient()

    override suspend fun authenticate(clientId: String, clientSecret: String): BattleRooms {
        val token = try {
            login(clientId, clientSecret).also { battleTrace("AUTH outcome=accepted") }
        } catch (failure: Exception) {
            val outcome = if (failure is BattleRoomException && failure.error == BattleRoomError.AUTHENTICATION)
                "refused" else "failed"
            battleTrace("AUTH outcome=$outcome")
            throw failure
        }
        val rooms = SocketIoBattleRooms(URI.create(SERVER), token)
        try {
            rooms.connect()
            return rooms
        } catch (failure: Exception) {
            rooms.close()
            throw failure
        }
    }

    private suspend fun login(clientId: String, clientSecret: String): String {
        val credentials = JSONObject().put("username", clientId).put("password", clientSecret)
        val request = Request.Builder()
            .url("$SERVER/auth/login")
            .header("Accept", "application/json")
            .post(RequestBody.create(MediaType.get("application/json"), credentials.toString()))
            .build()

        return suspendCancellableCoroutine { continuation ->
            val call = http.newCall(request)
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    continuation.resumeWithException(connectionError())
                }

                override fun onResponse(call: Call, response: Response) {
                    continuation.resumeWith(runCatching {
                        response.use {
                            when {
                                it.code() in 400..499 -> throw BattleRoomException(BattleRoomError.AUTHENTICATION)
                                !it.isSuccessful -> throw connectionError()
                            }
                            JSONObject(it.body()?.string().orEmpty()).getString("token")
                                .takeIf(String::isNotBlank) ?: throw connectionError()
                        }
                    })
                }
            })
        }
    }
}

private class SocketIoBattleRooms(private val server: URI, private val token: String) : BattleRooms {
    private var socket: Socket? = null
    private var match: SocketIoBattleSocket? = null
    private var closed = false

    suspend fun connect(): Socket {
        check(!closed)
        socket?.takeIf(Socket::connected)?.let { return it }
        socket?.disconnect()

        val options = IO.Options.builder()
            .setForceNew(true)
            .setReconnection(false)
            .setTransports(arrayOf("websocket"))
            .setAuth(mapOf("token" to token))
            .build()
        val candidate = IO.socket(server, options)
        val result = CompletableDeferred<Unit>()
        val connected = Emitter.Listener {
            battleTrace("SOCKET connect=accepted")
            result.complete(Unit)
        }
        val failed = Emitter.Listener {
            battleTrace("SOCKET connect=failed reason=connect_error_event")
            result.completeExceptionally(connectionError())
        }
        candidate.once(Socket.EVENT_CONNECT, connected)
        candidate.once(Socket.EVENT_CONNECT_ERROR, failed)
        socket = candidate
        try {
            battleTrace("SOCKET connect=requested transport=websocket")
            candidate.connect()
            result.await()
            return candidate
        } catch (failure: Exception) {
            candidate.disconnect()
            socket = null
            throw failure
        } finally {
            candidate.off(Socket.EVENT_CONNECT, connected)
            candidate.off(Socket.EVENT_CONNECT_ERROR, failed)
        }
    }

    override suspend fun list(): List<BattleRoom> {
        val rooms = connect().request("getRooms").firstOrNull() as? JSONArray
            ?: throw connectionError()
        // The server lists joinable names and supplies no participant counts.
        return List(rooms.length()) { BattleRoom(rooms.getString(it), participants = 1) }
    }

    override suspend fun create(): BattleSocket = enter("kanaquiz-${UUID.randomUUID()}", "create")

    override suspend fun join(roomId: String): BattleSocket = enter(roomId, "join")

    private suspend fun enter(roomId: String, operation: String): BattleSocket {
        battleTrace("ROOM operation=$operation outcome=requested event=signin")
        check(match == null)
        val connection = connect()
        val user = "kanaquiz-${UUID.randomUUID()}"
        val roomSocket = SocketIoBattleSocket(connection, user, roomId) {
            match = null
            socket = null
        }
        match = roomSocket
        try {
            val reply = connection.request("signin", JSONObject().put("user", user).put("room", roomId))
            val ackShape = reply.ackShape()
            if (reply.firstOrNull().hasServerError()) {
                battleTrace("ROOM operation=$operation server_ack=rejected $ackShape")
                throw connectionError()
            }
            battleTrace("ROOM operation=$operation server_ack=no_error $ackShape")
            return roomSocket
        } catch (failure: Exception) {
            battleTrace("ROOM operation=$operation outcome=failed")
            roomSocket.close()
            throw failure
        }
    }

    override fun close() {
        closed = true
        match?.close()
        socket?.disconnect()
        socket = null
    }
}

internal class SocketIoBattleSocket(
    private val socket: Socket,
    private val user: String,
    override val roomId: String = "",
    private val onClose: () -> Unit
) : BattleSocket {
    private val frames = Channel<String>(capacity = 64)
    private val closed = AtomicBoolean()
    override val incoming = frames.receiveAsFlow()

    private val message = Emitter.Listener { args ->
        val argument = when (val value = args.firstOrNull()) {
            is JSONObject -> value.toString()
            is String -> value
            else -> null
        }
        battleTrace("SOCKET RECEIVE event=message argc=${args.size} argument=" + when (args.firstOrNull()) {
            is JSONObject -> "object"
            is String -> "string"
            null -> "absent"
            else -> "unsupported_type"
        })
        val frame = if (argument == null) {
            rejectedRelay("absent_or_unsupported_argument")
        } else {
            socketIoBattleFrame(argument, user)
        }
        if (frame != null && frames.trySend(frame).isFailure) {
            battleTrace("RECEIVE ${battleFrameLabel(frame)} relay=rejected reason=queue_full_or_closed")
            frames.close(connectionError())
        }
    }
    private val disconnected = Emitter.Listener {
        battleTrace("SOCKET disconnected")
        frames.close()
    }

    init {
        // Register before signin so the first live frame can arrive before collection starts.
        socket.on("message", message)
        socket.on(Socket.EVENT_DISCONNECT, disconnected)
    }

    override fun send(frame: String): Boolean {
        val label = battleFrameLabel(frame)
        if (closed.get() || !socket.connected()) {
            battleTrace("SEND $label relay=rejected reason=socket_closed_or_disconnected")
            return false
        }
        battleTrace("SEND $label event=sendMessage argument=string")
        socket.emit("sendMessage", frame, Ack { args ->
            val rejected = args.firstOrNull().hasServerError()
            battleTrace("SEND $label server_ack=${if (rejected) "rejected" else "no_error"} ${args.ackShape()}")
            if (rejected) frames.close(connectionError())
        })
        return true
    }

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        socket.off("message", message)
        socket.off(Socket.EVENT_DISCONNECT, disconnected)
        frames.cancel()
        socket.disconnect()
        onClose()
    }
}

// Socket.IO's "message" event can carry service notices as well as relayed frames.
internal fun socketIoBattleFrame(argument: String, localUser: String): String? {
    val message = parseSocketIoObject(argument, "argument") ?: return null
    val battle = if ("text" in message && !message.looksLikeBattle()) {
        if (message["user"] == JsonPrimitive(localUser)) return rejectedRelay("own_socket_echo")
        when (val text = message["text"]) {
            is JsonObject -> text.also { battleTrace("RECEIVE relay=text_object") }
            is JsonPrimitive -> if (text.isString) {
                battleTrace("RECEIVE relay=text_string")
                parseSocketIoObject(text.content, "text")
            } else {
                rejectedRelay("text_wrong_type")
            }
            else -> rejectedRelay("text_wrong_type")
        }
    } else {
        message
    } ?: return null

    val label = battleFrameLabel(battle)
    if (!battle.looksLikeBattle()) return rejectedRelay("battle_envelope_absent", label)
    battleTrace("RECEIVE $label relay=forwarded")
    return battle.toString()
}

// Let the codec diagnose missing fields on recognizable Battle messages.
private fun JsonObject.looksLikeBattle(): Boolean =
    ("version" in this && ("kind" in this || "payload" in this)) ||
        ("payload" in this && "timestamp" in this) ||
        (isKnownBattleKind(battleKind(this)) && ("user" in this || "payload" in this || "timestamp" in this))

private fun rejectedRelay(reason: String, label: String = "kind=unavailable"): Nothing? {
    battleTrace("RECEIVE $label relay=rejected reason=$reason")
    return null
}

private fun parseSocketIoObject(value: String, source: String): JsonObject? =
    try {
        Json.parseToJsonElement(value) as? JsonObject ?: rejectedRelay("${source}_not_json_object")
    } catch (_: IllegalArgumentException) {
        rejectedRelay("${source}_invalid_json")
    }

private suspend fun Socket.request(event: String, vararg arguments: Any): Array<out Any?> {
    if (!connected()) throw connectionError()
    val result = CompletableDeferred<Array<out Any?>>()
    val disconnected = Emitter.Listener { result.completeExceptionally(connectionError()) }
    on(Socket.EVENT_DISCONNECT, disconnected)
    try {
        if (!connected()) throw connectionError()
        emit(event, *arguments, Ack { args -> result.complete(args) })
        return result.await()
    } finally {
        off(Socket.EVENT_DISCONNECT, disconnected)
    }
}

private fun Array<out Any?>.ackShape(): String {
    val first = firstOrNull()
    val type = when {
        isEmpty() -> "absent"
        first == null || first === JSONObject.NULL -> "null"
        first is Boolean -> "boolean"
        first is Number -> "number"
        first is String -> "string"
        first is JSONObject -> "object"
        first is JSONArray -> "array"
        else -> "other"
    }
    return "argc=$size first_type=$type"
}

private fun Any?.hasServerError(): Boolean =
    this != null && this != JSONObject.NULL && this != false && this != ""

private fun connectionError() = BattleRoomException(BattleRoomError.CONNECTION)
