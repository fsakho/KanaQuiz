package fr.enssat.kanaquiz.fsakho_damal

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** Conventions provisoires des sections 3 et 8 de WEBSOCKET_PROTOCOL_v3.md. */
internal object BattleProtocolRules {
    const val version = 1
    const val hostUser = "player1"
    const val clientUser = "player2"
    const val draw = "draw"
    const val answerCount = 4
    const val correctionMs = 2_500L
    const val answerTimeoutMs = 60_000L
    const val negotiationTimeoutMs = 30_000L
    val grades = 1..9

    fun commonGrade(host: Int, client: Int, maximumAvailable: Int): Int =
        minOf(host, client, maximumAvailable)

    fun now(): String = timestampFormat().format(Date())

    fun validTimestamp(value: String): Boolean {
        if (!Regex("""\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}(\.\d{1,9})?Z""").matches(value)) {
            return false
        }
        return runCatching { timestampFormat().parse(value.take(19) + "Z") }.isSuccess
    }

    private fun timestampFormat() = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.ROOT).apply {
        timeZone = TimeZone.getTimeZone("UTC")
        isLenient = false
    }
}

@Serializable
internal enum class BattleQuestionKind {
    @kotlinx.serialization.SerialName("kanji") KANJI,
    @kotlinx.serialization.SerialName("word") WORD
}

@Serializable
internal data class BattleQuestion(val kind: BattleQuestionKind, val answers: List<String>, val enonce: String)

internal sealed interface BattlePayload {
    @Serializable data class Join(val user: String, val grade: Int) : BattlePayload
    @Serializable data class JoinAck(val user: String, val grade: Int) : BattlePayload
    data object Ready : BattlePayload
    @Serializable data class Start(val amount: Int, val grade: Int) : BattlePayload
    @Serializable data class Question(val question: BattleQuestion, val question_number: Int) : BattlePayload
    @Serializable data class Submit(val question_number: Int, val answer: String) : BattlePayload
    @Serializable data class Correction(
        val question_number: Int, val answer: String, val score_host: Int, val score_client: Int
    ) : BattlePayload
    @Serializable data class Finish(val winner: String, val score_host: Int, val score_client: Int) : BattlePayload
    data object Leave : BattlePayload
}

internal data class BattleMessage(val user: String, val payload: BattlePayload)

internal class BattleProtocolException(message: String) : IllegalArgumentException(message)

internal object BattleCodec {
    @Serializable
    private data class Envelope(
        val version: Int,
        val kind: String,
        val payload: JsonObject,
        val timestamp: String,
        val user: String
    )

    private val json = Json
    private val emptyPayload = JsonObject(emptyMap())

    fun encode(message: BattleMessage, timestamp: String = BattleProtocolRules.now()): String {
        validate(message, timestamp)
        val (kind, payload) = when (val data = message.payload) {
            is BattlePayload.Join -> "join" to encodePayload(data)
            is BattlePayload.JoinAck -> "joinACK" to encodePayload(data)
            BattlePayload.Ready -> "ready" to emptyPayload
            is BattlePayload.Start -> "start_game" to encodePayload(data)
            is BattlePayload.Question -> "send_question" to encodePayload(data)
            is BattlePayload.Submit -> "submit_answer" to encodePayload(data)
            is BattlePayload.Correction -> "end_question" to encodePayload(data)
            is BattlePayload.Finish -> "end_game" to encodePayload(data)
            BattlePayload.Leave -> "leave" to emptyPayload
        }
        return json.encodeToString(Envelope(BattleProtocolRules.version, kind, payload, timestamp, message.user))
    }

    fun decode(frame: String): BattleMessage {
        try {
            val envelope = json.decodeFromString<Envelope>(frame)
            if (envelope.version != BattleProtocolRules.version) {
                throw BattleProtocolException("Version du protocole Battle incompatible.")
            }
            val data = envelope.payload
            val payload = when (envelope.kind) {
                "join" -> json.decodeFromJsonElement<BattlePayload.Join>(data)
                "joinACK" -> json.decodeFromJsonElement<BattlePayload.JoinAck>(data)
                "ready" -> BattlePayload.Ready.also { require(data.isEmpty()) }
                "start_game" -> json.decodeFromJsonElement<BattlePayload.Start>(data)
                "send_question" -> json.decodeFromJsonElement<BattlePayload.Question>(data)
                "submit_answer" -> json.decodeFromJsonElement<BattlePayload.Submit>(data)
                "end_question" -> json.decodeFromJsonElement<BattlePayload.Correction>(data)
                "end_game" -> json.decodeFromJsonElement<BattlePayload.Finish>(data)
                "leave" -> BattlePayload.Leave.also { require(data.isEmpty()) }
                else -> throw BattleProtocolException("Type de message Battle inconnu.")
            }
            return BattleMessage(envelope.user, payload).also { validate(it, envelope.timestamp) }
        } catch (error: BattleProtocolException) {
            throw error
        } catch (error: IllegalArgumentException) {
            android.util.Log.e("BattleJSON", "Decoding failed", error)
            throw BattleProtocolException(
                "JSON invalide : ${error.message}"
            )
        }
    }

    private inline fun <reified T> encodePayload(value: T): JsonObject =
        json.encodeToJsonElement(value) as JsonObject

    private fun validate(message: BattleMessage, timestamp: String) {
        require(message.user.isNotBlank() && BattleProtocolRules.validTimestamp(timestamp))
        val grades = BattleProtocolRules.grades
        when (val data = message.payload) {
            is BattlePayload.Join -> require(data.user == message.user && data.grade in grades)
            is BattlePayload.JoinAck -> require(data.user == message.user && data.grade in grades)
            is BattlePayload.Start -> require(data.amount > 0 && data.grade in grades)
            is BattlePayload.Question -> with(data.question) {
                require(data.question_number >= 0 && enonce.isNotBlank())
                require(answers.size == BattleProtocolRules.answerCount &&
                    answers.none(String::isBlank) && answers.distinct().size == answers.size)
            }
            is BattlePayload.Submit -> require(data.question_number >= 0 && data.answer.isNotBlank())
            is BattlePayload.Correction -> require(
                data.question_number >= 0 && data.answer.isNotBlank() && data.score_host >= 0 && data.score_client >= 0
            )
            is BattlePayload.Finish -> require(data.winner.isNotBlank() && data.score_host >= 0 && data.score_client >= 0)
            BattlePayload.Ready, BattlePayload.Leave -> Unit
        }
    }
}
