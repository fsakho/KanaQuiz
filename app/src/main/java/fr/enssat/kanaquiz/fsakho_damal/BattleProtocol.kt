package fr.enssat.kanaquiz.fsakho_damal

import android.util.Log
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.MissingFieldException
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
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

// Temporary diagnostics. Only pass protocol metadata and fixed diagnostic text.
internal fun battleTrace(message: String) {
    runCatching { Log.i("KANABATTLE", message) }
}

internal fun battleFrameLabel(frame: String): String =
    battleFrameLabel(runCatching { Json.parseToJsonElement(frame) as? JsonObject }.getOrNull())

internal fun battleKind(frame: JsonObject?): String? =
    (frame?.get("kind") as? JsonPrimitive)?.takeIf { it.isString }?.content

internal fun isKnownBattleKind(kind: String?): Boolean = when (kind) {
    "join", "joinACK", "ready", "start_game", "send_question", "submit_answer",
    "end_question", "end_game", "leave" -> true
    else -> false
}

internal fun battleFrameLabel(frame: JsonObject?): String {
    val kind = battleKind(frame)
    val knownKind = when {
        kind == null -> "absent_or_invalid"
        isKnownBattleKind(kind) -> kind
        else -> "unknown"
    }
    val number = ((frame?.get("payload") as? JsonObject)?.get("question_number") as? JsonPrimitive)
        ?.takeUnless { it.isString }?.intOrNull
    return "kind=$knownKind" + (number?.let { " question=$it" } ?: "")
}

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
        val label = battleFrameLabel(JsonObject(mapOf("kind" to JsonPrimitive(kind), "payload" to payload)))
        validateWithTrace(message, timestamp, "SEND", label)
        return json.encodeToString(Envelope(BattleProtocolRules.version, kind, payload, timestamp, message.user))
    }

    @OptIn(ExperimentalSerializationApi::class)
    fun decode(frame: String): BattleMessage {
        val frameObject = try {
            json.parseToJsonElement(frame)
        } catch (_: IllegalArgumentException) {
            battleTrace("RECEIVE kind=unavailable validation=rejected reason=invalid_json")
            throw BattleProtocolException("Message JSON Battle invalide.")
        }
        if (frameObject !is JsonObject) {
            battleTrace("RECEIVE kind=unavailable validation=rejected reason=envelope_not_object")
            throw BattleProtocolException("Message JSON Battle invalide.")
        }
        val label = battleFrameLabel(frameObject)
        var stage = "envelope"
        try {
            validateIntegerFields(frameObject, listOf("version"), label, stage)
            val envelope = json.decodeFromJsonElement<Envelope>(frameObject)
            if (envelope.version != BattleProtocolRules.version) {
                battleTrace("RECEIVE $label validation=rejected reason=unsupported_version")
                throw BattleProtocolException("Version du protocole Battle incompatible.")
            }
            stage = "payload"
            val data = envelope.payload
            val integerFields = when (envelope.kind) {
                "join", "joinACK" -> listOf("grade")
                "start_game" -> listOf("amount", "grade")
                "send_question", "submit_answer" -> listOf("question_number")
                "end_question" -> listOf("question_number", "score_host", "score_client")
                "end_game" -> listOf("score_host", "score_client")
                else -> emptyList()
            }
            validateIntegerFields(data, integerFields, label, stage)
            val payload = when (envelope.kind) {
                "join" -> json.decodeFromJsonElement<BattlePayload.Join>(data)
                    .let { it.copy(grade = receivedGrade(it.grade, label)) }
                "joinACK" -> json.decodeFromJsonElement<BattlePayload.JoinAck>(data)
                    .let { it.copy(grade = receivedGrade(it.grade, label)) }
                "ready" -> BattlePayload.Ready.also { require(data.isEmpty()) { "expected_empty_payload" } }
                "start_game" -> json.decodeFromJsonElement<BattlePayload.Start>(data)
                "send_question" -> json.decodeFromJsonElement<BattlePayload.Question>(data)
                "submit_answer" -> json.decodeFromJsonElement<BattlePayload.Submit>(data)
                "end_question" -> json.decodeFromJsonElement<BattlePayload.Correction>(data)
                "end_game" -> json.decodeFromJsonElement<BattlePayload.Finish>(data)
                "leave" -> BattlePayload.Leave.also { require(data.isEmpty()) { "expected_empty_payload" } }
                else -> {
                    battleTrace("RECEIVE $label validation=rejected reason=unknown_kind")
                    throw BattleProtocolException("Type de message Battle inconnu.")
                }
            }
            return BattleMessage(envelope.user, payload).also { validateWithTrace(it, envelope.timestamp, "RECEIVE", label) }
        } catch (error: BattleProtocolException) {
            throw error
        } catch (error: MissingFieldException) {
            // Generated serializers supply these names from the declared schema.
            battleTrace("RECEIVE $label validation=rejected stage=$stage reason=missing_fields fields=${error.missingFields.joinToString(",")}")
            throw BattleProtocolException("Message JSON Battle invalide.")
        } catch (_: SerializationException) {
            battleTrace("RECEIVE $label validation=rejected stage=$stage reason=invalid_field_type_or_value_or_unexpected_field")
            throw BattleProtocolException("Message JSON Battle invalide.")
        } catch (_: IllegalArgumentException) {
            battleTrace("RECEIVE $label validation=rejected stage=$stage reason=expected_empty_payload")
            throw BattleProtocolException("Message JSON Battle invalide.")
        }
    }

    // The protocol does not define the allowed grades, so other apps may use another range.
    private fun receivedGrade(grade: Int, label: String): Int {
        val accepted = grade.coerceIn(BattleProtocolRules.grades)
        battleTrace("RECEIVE $label grade=$grade accepted_grade=$accepted")
        return accepted
    }

    // The JSON serializer accepts quoted integers. The wire format requires JSON numbers.
    private fun validateIntegerFields(data: JsonObject, fields: List<String>, label: String, stage: String) {
        for (field in fields) {
            val value = data[field] ?: continue // The serializer reports missing fields.
            if (value !is JsonPrimitive || value.isString || value.intOrNull == null) {
                battleTrace("RECEIVE $label validation=rejected stage=$stage reason=expected_integer field=$field")
                throw BattleProtocolException("Message JSON Battle invalide.")
            }
        }
    }

    private inline fun <reified T> encodePayload(value: T): JsonObject =
        json.encodeToJsonElement(value) as JsonObject

    private class InvalidField(val reason: String) : IllegalArgumentException()

    private fun validateWithTrace(message: BattleMessage, timestamp: String, direction: String, label: String) {
        try {
            validate(message, timestamp)
        } catch (error: InvalidField) {
            battleTrace("$direction $label validation=rejected reason=${error.reason}")
            if (direction == "RECEIVE") throw BattleProtocolException("Message JSON Battle invalide.")
            throw error
        }
        battleTrace("$direction $label validation=accepted")
    }

    private fun validate(message: BattleMessage, timestamp: String) {
        if (message.user.isBlank()) throw InvalidField("blank_user")
        if (!BattleProtocolRules.validTimestamp(timestamp)) throw InvalidField("invalid_timestamp")
        val problem = when (val data = message.payload) {
            is BattlePayload.Join -> playerProblem(data.user, data.grade, message.user)
            is BattlePayload.JoinAck -> playerProblem(data.user, data.grade, message.user)
            is BattlePayload.Start -> when {
                data.amount <= 0 -> "invalid_amount"
                data.grade !in BattleProtocolRules.grades -> "invalid_grade"
                else -> null
            }
            is BattlePayload.Question -> with(data.question) {
                when {
                    data.question_number < 0 -> "invalid_question_number"
                    enonce.isBlank() -> "blank_question_prompt"
                    answers.size != BattleProtocolRules.answerCount -> "invalid_answer_count"
                    answers.any(String::isBlank) -> "blank_choice"
                    answers.distinct().size != answers.size -> "duplicate_choices"
                    else -> null
                }
            }
            is BattlePayload.Submit -> answerProblem(data.question_number, data.answer)
            is BattlePayload.Correction -> answerProblem(data.question_number, data.answer)
                ?: scoreProblem(data.score_host, data.score_client)
            is BattlePayload.Finish -> if (data.winner.isBlank()) "blank_winner"
                else scoreProblem(data.score_host, data.score_client)
            BattlePayload.Ready, BattlePayload.Leave -> null
        }
        if (problem != null) throw InvalidField(problem)
    }

    private fun playerProblem(payloadUser: String, grade: Int, envelopeUser: String): String? = when {
        payloadUser != envelopeUser -> "payload_user_mismatch"
        grade !in BattleProtocolRules.grades -> "invalid_grade"
        else -> null
    }

    private fun answerProblem(number: Int, answer: String): String? = when {
        number < 0 -> "invalid_question_number"
        answer.isBlank() -> "blank_answer"
        else -> null
    }

    private fun scoreProblem(host: Int, client: Int): String? =
        if (host < 0 || client < 0) "negative_score" else null
}
