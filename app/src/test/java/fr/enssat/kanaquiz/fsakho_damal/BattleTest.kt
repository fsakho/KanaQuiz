package fr.enssat.kanaquiz.fsakho_damal

import fr.enssat.kanaquiz.fsakho_damal.BattlePayload.*
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.*
import org.junit.Test

class BattleTest {
    private val player1 = BattlePlayer.HOST
    private val player2 = BattlePlayer.CLIENT
    private val water = QuizQuestion("水", listOf("Eau", "Feu", "Arbre", "Montagne"), "Eau")
    private val fire = QuizQuestion("Feu", listOf("水", "火", "木", "山"), "火")
    private val timestamp = "2026-11-30T10:30:00Z"

    @Test
    fun localPlayersAnswerIndependentlyAndOnlyTheirFirstChoiceCounts() {
        val initial = BattleEngine(listOf(water, fire))
        val first = initial.submit(player1, 0, "Feu")
        assertEquals(water, first.question)
        assertFalse(first.corrected)
        assertEquals(BattleScores(), first.scores)
        assertSame(first, first.next())
        assertSame(first, first.submit(player1, 0, "Eau"))
        assertSame(first, first.submit(player2, 1, "Eau"))
        assertSame(first, first.submit(player2, 0, "Air"))

        val corrected = first.submit(player2, 0, "Eau")
        assertTrue(corrected.corrected)
        assertEquals(BattleScores(0, 1), corrected.scores)
        val second = corrected.next()
        assertEquals(fire, second.question)
        assertSame(second, second.submit(player2, 0, "Eau"))
        val finished = second.submit(player2, 1, "火").submit(player1, 1, "火").next()
        assertTrue(finished.finished)
        assertEquals(BattleScores(1, 2), finished.scores)
        assertEquals(player2, finished.scores.winner)
        assertEquals("Égalité", battleOutcome(BattleScores(2, 2)))
        assertEquals(player1, BattleScores(2, 1).winner)
    }

    @Test
    fun codecUsesTheExactDocumentedNames() {
        val host = "player1"
        val client = "player2"
        val cases = listOf(
            Triple(client, Join(client, 1), """"join","payload":{"user":"player2","grade":1}"""),
            Triple(host, JoinAck(host, 1), """"joinACK","payload":{"user":"player1","grade":1}"""),
            Triple(client, Ready, """"ready","payload":{}"""),
            Triple(host, Start(2, 1), """"start_game","payload":{"amount":2,"grade":1}"""),
            Triple(host, Question(BattleQuestion(BattleQuestionKind.KANJI, water.choices, "水"), 0),
                """"send_question","payload":{"question":{"kind":"kanji","answers":["Eau","Feu","Arbre","Montagne"],"enonce":"水"},"question_number":0}"""),
            Triple(host, Question(BattleQuestion(BattleQuestionKind.WORD, fire.choices, "Feu"), 1),
                """"send_question","payload":{"question":{"kind":"word","answers":["水","火","木","山"],"enonce":"Feu"},"question_number":1}"""),
            Triple(client, Submit(0, "Eau"), """"submit_answer","payload":{"question_number":0,"answer":"Eau"}"""),
            Triple(host, Correction(0, "Eau", 0, 1),
                """"end_question","payload":{"question_number":0,"answer":"Eau","score_host":0,"score_client":1}"""),
            Triple(host, Finish("player2", 0, 1),
                """"end_game","payload":{"winner":"player2","score_host":0,"score_client":1}"""),
            Triple(client, Leave, """"leave","payload":{}""")
        )
        for ((user, payload, fixture) in cases) {
            val expected = """{"version":1,"kind":$fixture,"timestamp":"$timestamp","user":"$user"}"""
            val message = BattleMessage(user, payload)
            assertEquals(Json.parseToJsonElement(expected), Json.parseToJsonElement(BattleCodec.encode(message, timestamp)))
            assertEquals(message, BattleCodec.decode(expected))
        }
    }

    @Test
    fun codecRejectsInvalidFramesAndUnsupportedVersions() {
        val ready = BattleCodec.encode(BattleMessage("player2", Ready), timestamp)
        val invalid = listOf(
            "{",
            ready.replace("\"version\":1", "\"version\":2"),
            ready.replace("\"ready\"", "\"READY\""),
            ready.replace("\"payload\":{}", "\"payload\":[]"),
            ready.replace("2026-11-30", "2026-11-31"),
            ready.replace("\"payload\":{}", "\"payload\":{\"unexpected\":true}"),
            """{"version":1,"kind":"submit_answer","payload":{"question_number":-1,"answer":"Eau"},"timestamp":"$timestamp","user":"player2"}""",
            """{"version":1,"kind":"send_question","payload":{"question":{"kind":"kanji","answers":["Eau","Eau","Arbre","Montagne"],"enonce":"水"},"question_number":0},"timestamp":"$timestamp","user":"player1"}"""
        )
        invalid.forEach { assertThrows(BattleProtocolException::class.java) { BattleCodec.decode(it) } }
        val host = RemoteBattle(player1, 1)
        host.receive(ready.replace("\"version\":1", "\"version\":2"))
        assertEquals(RemoteBattlePhase.STOPPED, host.state.phase)
        assertTrue(host.state.error.orEmpty().contains("incompatible"))
    }

    @Test
    fun hostAndClientStaySynchronizedThroughAnOrderedTextRelay() {
        val host = RemoteBattle(player1, playerGrade = 5, maximumGrade = 8) { grade ->
            assertEquals(3, grade)
            listOf(BattleQuestionKind.KANJI to water, BattleQuestionKind.WORD to fire)
        }
        val client = RemoteBattle(player2, playerGrade = 3)

        val join = client.begin().single()
        val ack = host.receive(join).single()
        val ready = client.receive(ack).single()
        val startAndQuestion = host.receive(ready)
        assertEquals(2, startAndQuestion.size)
        assertEquals(
            setOf("kind", "answers", "enonce"),
            Json.parseToJsonElement(startAndQuestion.last()).jsonObject.getValue("payload").jsonObject
                .getValue("question").jsonObject.keys
        )
        startAndQuestion.forEach { client.receive(it) }
        assertEquals(host.state.question, client.state.question)
        assertEquals(0, client.state.number)
        assertNull(client.state.correct)

        val first = client.submit("Feu").single()
        assertTrue(client.submit("Eau").isEmpty())
        assertTrue(host.receive(first).isEmpty())
        val duplicate = BattleCodec.encode(BattleMessage("player2", Submit(0, "Eau")), timestamp)
        assertTrue(host.receive(duplicate).isEmpty())
        assertTrue(host.receive(BattleCodec.encode(BattleMessage("player2", Submit(1, "火")), timestamp)).isEmpty())
        client.receive(host.submit("Eau").single())
        assertEquals(BattleScores(1, 0), client.state.scores)
        assertEquals("Eau", client.state.correct)

        client.receive(host.advance().single())
        assertEquals(host.state.question, client.state.question)
        assertEquals(1, client.state.number)
        assertTrue(host.receive(first).isEmpty())
        assertTrue(host.submit("水").isEmpty())
        client.receive(host.receive(client.submit("火").single()).single())
        val finish = host.advance().single()
        assertEquals(Finish("draw", 1, 1), BattleCodec.decode(finish).payload)
        client.receive(finish)
        assertEquals(RemoteBattlePhase.FINISHED, client.state.phase)
        assertEquals(RemoteBattlePhase.FINISHED, host.state.phase)
        assertEquals(BattleScores(1, 1), client.state.scores)
    }

    @Test
    fun leaveStopsBothPlayersAndFullRoomsAreHidden() {
        val host = RemoteBattle(player1, 1)
        val client = RemoteBattle(player2, 1)
        client.receive(host.receive(client.begin().single()).single())
        host.receive(client.abandon("Délai dépassé.").single())
        assertEquals(RemoteBattlePhase.STOPPED, host.state.phase)
        assertEquals(RemoteBattlePhase.STOPPED, client.state.phase)
        assertTrue(host.state.error.orEmpty().contains("quitté"))
        val rooms = listOf(BattleRoom("ouverte", 1), BattleRoom("complète", 2))
        assertEquals(listOf(rooms.first()), availableBattleRooms(rooms))
    }
}
