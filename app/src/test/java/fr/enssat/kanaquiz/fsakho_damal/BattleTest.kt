package fr.enssat.kanaquiz.fsakho_damal

import fr.enssat.kanaquiz.fsakho_damal.BattlePayload.*
import io.socket.client.Ack
import io.socket.client.IO
import io.socket.client.Manager
import io.socket.client.Socket
import io.socket.emitter.Emitter
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.net.URI
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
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
    fun socketIoRelayExtractsBattleJsonAndFiltersServiceMessages() {
        val join = BattleMessage("player2", Join("player2", 1))
        val frame = BattleCodec.encode(join, timestamp)
        val wrappedText = """{"user":"remote-socket","text":${JsonPrimitive(frame)}}"""
        val wrappedObject = """{"user":"remote-socket","text":$frame}"""

        for (argument in listOf(frame, wrappedText, wrappedObject)) {
            assertEquals(join, BattleCodec.decode(checkNotNull(socketIoBattleFrame(argument, "local-socket"))))
        }
        assertNull(socketIoBattleFrame(wrappedText, "remote-socket"))
        val notice = "Player joined"
        val oldError = assertThrows(BattleProtocolException::class.java) { BattleCodec.decode(notice) }
        assertEquals("Message JSON Battle invalide.", oldError.message)
        assertNull(socketIoBattleFrame("""{"user":"server","text":"$notice"}""", "local-socket"))
        assertNull(socketIoBattleFrame("""{"user":"server","text":{"kind":"signin"}}""", "local-socket"))
        assertNull(socketIoBattleFrame("""{"user":"server","text":["notice"]}""", "local-socket"))

    }

    @Test
    fun receivedPlayerGradesAreClampedButSentGradesStayStrict() {
        for ((received, accepted) in listOf(-1 to 1, 0 to 1, 5 to 5, 9 to 9, 12 to 9)) {
            for (payload in listOf(Join("player2", 1), JoinAck("player2", 1))) {
                val frame = BattleCodec.encode(BattleMessage("player2", payload), timestamp)
                    .replace("\"grade\":1", "\"grade\":$received")
                val expected = if (payload is Join) Join("player2", accepted) else JoinAck("player2", accepted)
                assertEquals(BattleMessage("player2", expected), BattleCodec.decode(frame))
            }
        }
        assertThrows(IllegalArgumentException::class.java) {
            BattleCodec.encode(BattleMessage("player2", Join("player2", 0)), timestamp)
        }

        val host = RemoteBattle(player1, 1)
        val join = BattleCodec.encode(BattleMessage("player2", Join("player2", 1)), timestamp)
        val reply = host.receive(join.replace("\"grade\":1", "\"grade\":0")).single()
        assertEquals(JoinAck("player1", 1), BattleCodec.decode(reply).payload)
        assertEquals(RemoteBattlePhase.JOINED, host.state.phase)
    }

    @Test
    fun recognizableJoinWithMissingFieldsReachesBattleValidation() {
        val host = RemoteBattle(player1, 1)
        val incompleteJoin = """{"kind":"join","user":"player2"}"""
        val wrapped = """{"user":"remote-socket","text":${JsonPrimitive(incompleteJoin)}}"""
        val reply = host.receive(checkNotNull(socketIoBattleFrame(wrapped, "local-socket"))).single()
        assertEquals(Leave, BattleCodec.decode(reply).payload)
        assertEquals(RemoteBattlePhase.STOPPED, host.state.phase)
        assertEquals("Message JSON Battle invalide.", host.state.error)
    }

    @Test
    fun codecRejectsInvalidFramesAndUnsupportedVersions() {
        val ready = BattleCodec.encode(BattleMessage("player2", Ready), timestamp)
        val invalid = listOf(
            "{",
            ready.replace("\"version\":1", "\"version\":2"),
            ready.replace("\"version\":1", "\"version\":\"1\""),
            """{"version":1,"kind":"join","payload":{"user":"player2","grade":"1"},"timestamp":"$timestamp","user":"player2"}""",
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
    fun hostAndClientStaySynchronizedThroughSocketIoRelayPayloads() {
        val host = RemoteBattle(player1, playerGrade = 5, maximumGrade = 8) { grade ->
            assertEquals(3, grade)
            listOf(BattleQuestionKind.KANJI to water, BattleQuestionKind.WORD to fire)
        }
        val client = RemoteBattle(player2, playerGrade = 3)

        fun relay(frame: String, sender: String, recipient: String, asObject: Boolean): String {
            val text = if (asObject) frame else JsonPrimitive(frame).toString()
            val event = """{"user":"$sender","text":$text}"""
            assertNull(socketIoBattleFrame(event, sender))
            return checkNotNull(socketIoBattleFrame(event, recipient))
        }

        fun toHost(frame: String) = host.receive(relay(frame, "client-socket", "host-socket", asObject = false))
        fun toClient(frame: String) = client.receive(relay(frame, "host-socket", "client-socket", asObject = true))

        val join = client.begin().single()
        val ack = toHost(join).single()
        val ready = toClient(ack).single()
        val startAndQuestion = toHost(ready)
        assertEquals(2, startAndQuestion.size)
        assertEquals(
            setOf("kind", "answers", "enonce"),
            Json.parseToJsonElement(startAndQuestion.last()).jsonObject.getValue("payload").jsonObject
                .getValue("question").jsonObject.keys
        )
        startAndQuestion.forEach { toClient(it) }
        assertEquals(host.state.question, client.state.question)
        assertEquals(0, client.state.number)
        assertNull(client.state.correct)

        val first = client.submit("Feu").single()
        assertTrue(client.submit("Eau").isEmpty())
        assertTrue(toHost(first).isEmpty())
        val duplicate = BattleCodec.encode(BattleMessage("player2", Submit(0, "Eau")), timestamp)
        assertTrue(toHost(duplicate).isEmpty())
        assertTrue(toHost(BattleCodec.encode(BattleMessage("player2", Submit(1, "火")), timestamp)).isEmpty())
        toClient(host.submit("Eau").single())
        assertEquals(BattleScores(1, 0), client.state.scores)
        assertEquals("Eau", client.state.correct)

        toClient(host.advance().single())
        assertEquals(host.state.question, client.state.question)
        assertEquals(1, client.state.number)
        assertTrue(toHost(first).isEmpty())
        assertTrue(host.submit("水").isEmpty())
        toClient(toHost(client.submit("火").single()).single())
        val finish = host.advance().single()
        assertEquals(Finish("draw", 1, 1), BattleCodec.decode(finish).payload)
        toClient(finish)
        assertEquals(RemoteBattlePhase.FINISHED, client.state.phase)
        assertEquals(RemoteBattlePhase.FINISHED, host.state.phase)
        assertEquals(BattleScores(1, 1), client.state.scores)
        host.stop("Connexion perdue pendant la Battle.", sendFailed = true)
        assertEquals(RemoteBattlePhase.STOPPED, host.state.phase)
    }

    @Test
    fun socketListenerBuffersEarlyJoinAndOrderedFramesUntilCollection() = runBlocking {
        val host = RemoteBattle(player1, 1) {
            listOf(BattleQuestionKind.KANJI to water)
        }
        val client = RemoteBattle(player2, 1)
        val join = client.begin().single()

        suspend fun deliver(battle: RemoteBattle, vararg arguments: String): List<String> {
            val transport = IO.socket(URI.create("http://localhost"))
            val room = SocketIoBattleSocket(transport, "local-socket") {}
            return try {
                val listener = transport.listeners("message").single()
                arguments.forEach { listener.call(it) }
                transport.listeners(Socket.EVENT_DISCONNECT).single().call()
                val replies = mutableListOf<String>()
                withTimeout(1_000) {
                    room.incoming.collect { replies += battle.receive(it) }
                }
                replies
            } finally {
                room.close()
                assertFalse(transport.hasListeners("message"))
                assertFalse(transport.hasListeners(Socket.EVENT_DISCONNECT))
            }
        }

        val notice = """{"user":"server","text":"Player joined"}"""
        val echo = """{"user":"local-socket","text":${JsonPrimitive(join)}}"""
        val wrapped = """{"user":"remote-socket","text":${JsonPrimitive(join)}}"""
        val ack = deliver(host, notice, echo, wrapped).single()
        val ready = deliver(client, ack).single()
        val start = deliver(host, ready)
        assertEquals(2, start.size)
        assertTrue(deliver(client, *start.toTypedArray()).isEmpty())
        assertEquals(RemoteBattlePhase.QUESTION, client.state.phase)
        assertEquals(host.state.question, client.state.question)
    }

    @Test
    fun serverAckDoesNotAdvanceClientWithoutJoinAck() = runBlocking {
        var serverAck: Ack? = null
        val transport = object : Socket(Manager(URI.create("http://localhost")), "/", Manager.Options()) {
            override fun connected(): Boolean = true

            override fun emit(event: String, vararg args: Any?): Emitter {
                assertEquals("sendMessage", event)
                serverAck = args.last() as Ack
                return this
            }
        }
        val room = SocketIoBattleSocket(transport, "client-socket") {}
        try {
            val client = RemoteBattle(player2, 1)
            assertTrue(room.send(client.begin().single()))
            checkNotNull(serverAck).call()
            assertEquals(RemoteBattlePhase.WAITING, client.state.phase)
            transport.listeners(Socket.EVENT_DISCONNECT).single().call()
            assertTrue(withTimeout(1_000) { room.incoming.toList() }.isEmpty())
        } finally {
            room.close()
        }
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
