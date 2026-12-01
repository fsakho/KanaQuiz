package fr.enssat.kanaquiz.fsakho_damal

import io.socket.client.Ack
import io.socket.client.IO
import io.socket.client.Socket
import io.socket.emitter.Emitter
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.suspendCancellableCoroutine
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
        val token = login(clientId, clientSecret)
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
        val connected = Emitter.Listener { result.complete(Unit) }
        val failed = Emitter.Listener { result.completeExceptionally(connectionError()) }
        candidate.once(Socket.EVENT_CONNECT, connected)
        candidate.once(Socket.EVENT_CONNECT_ERROR, failed)
        socket = candidate
        try {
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

    override suspend fun create(): BattleSocket = enter("kanaquiz-${UUID.randomUUID()}")

    override suspend fun join(roomId: String): BattleSocket = enter(roomId)

    private suspend fun enter(roomId: String): BattleSocket {
        check(match == null)
        val connection = connect()
        val user = "kanaquiz-${UUID.randomUUID()}"
        val roomSocket = SocketIoBattleSocket(connection, user) {
            match = null
            socket = null
        }
        match = roomSocket
        try {
            val reply = connection.request("signin", JSONObject().put("user", user).put("room", roomId))
            if (reply.firstOrNull().hasServerError()) throw connectionError()
            return roomSocket
        } catch (failure: Exception) {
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

private class SocketIoBattleSocket(
    private val socket: Socket,
    private val user: String,
    private val onClose: () -> Unit
) : BattleSocket {
    private val frames = Channel<String>(capacity = 64)
    private val closed = AtomicBoolean()
    override val incoming = frames.receiveAsFlow()

    private val message = Emitter.Listener { args ->
        val payload = args.firstOrNull() as? JSONObject
        val frame = payload?.opt("text") as? String
        if (frame != null && payload.optString("user") != user && frames.trySend(frame).isFailure) {
            frames.close(connectionError())
        }
    }
    private val disconnected = Emitter.Listener { frames.close() }

    init {
        // Register before signin so the first live frame can arrive before collection starts.
        socket.on("message", message)
        socket.on(Socket.EVENT_DISCONNECT, disconnected)
    }

    override fun send(frame: String): Boolean {
        if (closed.get() || !socket.connected()) return false
        socket.emit("sendMessage", frame, Ack { args ->
            if (args.firstOrNull().hasServerError()) frames.close(connectionError())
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

private fun Any?.hasServerError(): Boolean =
    this != null && this != JSONObject.NULL && this != false && this != ""

private fun connectionError() = BattleRoomException(BattleRoomError.CONNECTION)
