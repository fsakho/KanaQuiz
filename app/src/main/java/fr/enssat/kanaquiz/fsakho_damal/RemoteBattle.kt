package fr.enssat.kanaquiz.fsakho_damal

import fr.enssat.kanaquiz.fsakho_damal.BattlePayload.*

internal enum class RemoteBattlePhase { WAITING, JOINED, STARTED, QUESTION, CORRECTION, FINISHED, STOPPED }

internal data class RemoteBattleState(
    val phase: RemoteBattlePhase = RemoteBattlePhase.WAITING,
    val amount: Int = 0,
    val number: Int = -1,
    val question: BattleQuestion? = null,
    val selected: String? = null,
    val correct: String? = null,
    val scores: BattleScores = BattleScores(),
    val error: String? = null
)

internal class RemoteBattle(
    val role: BattlePlayer,
    private val playerGrade: Int,
    private val maximumGrade: Int = 9,
    private val questionFactory: (Int) -> List<Pair<BattleQuestionKind, QuizQuestion>> = { emptyList() }
) {
    private val user = if (role == BattlePlayer.HOST) BattleProtocolRules.hostUser else BattleProtocolRules.clientUser
    private var peer: String? = null
    private var peerGrade: Int? = null
    private var engine: BattleEngine? = null
    private var kinds: List<BattleQuestionKind> = emptyList()
    var state = RemoteBattleState()
        private set

    fun begin(): List<String> = if (role == BattlePlayer.CLIENT && state.phase == RemoteBattlePhase.WAITING) {
        frames(Join(user, playerGrade))
    } else {
        emptyList()
    }

    fun receive(frame: String): List<String> {
        if (isTerminal()) return emptyList()
        val message = try {
            BattleCodec.decode(frame)
        } catch (error: BattleProtocolException) {
            stop(error.message ?: "Message Battle invalide.")
            return emptyList()
        }
        if (message.user == user || (peer != null && peer != message.user)) return emptyList()

        if (message.payload == Leave) {
            stop("L’autre joueur a quitté la Battle.")
            return emptyList()
        }
        return if (role == BattlePlayer.HOST) receiveAsHost(message) else receiveAsClient(message)
    }

    private fun receiveAsHost(message: BattleMessage): List<String> = when (val data = message.payload) {
        is Join -> if (state.phase == RemoteBattlePhase.WAITING) {
            peer = message.user
            peerGrade = data.grade
            state = state.copy(phase = RemoteBattlePhase.JOINED)
            frames(JoinAck(user, playerGrade))
        } else emptyList()

        Ready -> if (state.phase == RemoteBattlePhase.JOINED && message.user == peer) {
            val grade = BattleProtocolRules.commonGrade(playerGrade, checkNotNull(peerGrade), maximumGrade)
            val questions = try {
                questionFactory(grade)
            } catch (_: IllegalArgumentException) {
                emptyList()
            }
            if (questions.isEmpty()) {
                stop("Impossible de créer les questions de la Battle.")
                frames(Leave)
            } else {
                kinds = questions.map { it.first }
                val game = BattleEngine(questions.map { it.second })
                engine = game
                frames(Start(game.amount, grade), openQuestion(game))
            }
        } else emptyList()

        is Submit -> submitAsHost(BattlePlayer.CLIENT, data.question_number, data.answer)
        else -> emptyList()
    }

    private fun receiveAsClient(message: BattleMessage): List<String> = when (val data = message.payload) {
        is JoinAck -> if (state.phase == RemoteBattlePhase.WAITING) {
            peer = message.user
            state = state.copy(phase = RemoteBattlePhase.JOINED)
            frames(Ready)
        } else emptyList()

        is Start -> if (state.phase == RemoteBattlePhase.JOINED) {
            state = state.copy(phase = RemoteBattlePhase.STARTED, amount = data.amount)
            emptyList()
        } else emptyList()

        is Question -> {
            if (state.phase in listOf(RemoteBattlePhase.STARTED, RemoteBattlePhase.CORRECTION) &&
                data.question_number == state.number + 1 && data.question_number < state.amount
            ) {
                state = state.copy(
                    phase = RemoteBattlePhase.QUESTION,
                    number = data.question_number,
                    question = data.question,
                    selected = null,
                    correct = null
                )
            }
            emptyList()
        }

        is Correction -> {
            if (state.phase == RemoteBattlePhase.QUESTION && state.number == data.question_number &&
                state.selected != null && data.answer in checkNotNull(state.question).answers &&
                data.score_host - state.scores.host in 0..1 && data.score_client - state.scores.client in 0..1
            ) {
                state = state.copy(
                    phase = RemoteBattlePhase.CORRECTION,
                    correct = data.answer,
                    scores = BattleScores(data.score_host, data.score_client)
                )
            }
            emptyList()
        }

        is Finish -> {
            if (state.phase == RemoteBattlePhase.CORRECTION && state.number == state.amount - 1 &&
                state.scores == BattleScores(data.score_host, data.score_client) &&
                data.winner == wireWinner(state.scores)
            ) {
                state = state.copy(phase = RemoteBattlePhase.FINISHED)
            }
            emptyList()
        }

        else -> emptyList()
    }

    fun submit(answer: String): List<String> {
        val question = state.question ?: return emptyList()
        if (state.phase != RemoteBattlePhase.QUESTION || state.selected != null || answer !in question.answers) {
            return emptyList()
        }
        return if (role == BattlePlayer.HOST) {
            submitAsHost(role, state.number, answer)
        } else {
            state = state.copy(selected = answer)
            frames(Submit(state.number, answer))
        }
    }

    private fun submitAsHost(player: BattlePlayer, number: Int, answer: String): List<String> {
        val game = engine ?: return emptyList()
        if (state.phase != RemoteBattlePhase.QUESTION) return emptyList()
        val updated = game.submit(player, number, answer)
        if (updated === game) return emptyList()
        engine = updated
        state = state.copy(selected = updated.answers[BattlePlayer.HOST])
        if (!updated.corrected) return emptyList()

        val correct = checkNotNull(updated.question).correctAnswer
        state = state.copy(phase = RemoteBattlePhase.CORRECTION, correct = correct, scores = updated.scores)
        return frames(Correction(number, correct, updated.scores.host, updated.scores.client))
    }

    fun advance(): List<String> {
        val updated = engine?.next() ?: return emptyList()
        if (state.phase != RemoteBattlePhase.CORRECTION) return emptyList()
        engine = updated
        if (updated.finished) {
            state = state.copy(phase = RemoteBattlePhase.FINISHED)
            return frames(Finish(wireWinner(updated.scores), updated.scores.host, updated.scores.client))
        }
        return frames(openQuestion(updated))
    }

    fun stop(reason: String) {
        if (!isTerminal()) state = state.copy(phase = RemoteBattlePhase.STOPPED, error = reason)
    }

    fun abandon(reason: String): List<String> {
        if (isTerminal()) return emptyList()
        stop(reason)
        return frames(Leave)
    }

    private fun openQuestion(game: BattleEngine): Question {
        val question = checkNotNull(game.question)
        val visible = BattleQuestion(kinds[game.number], question.choices, question.question)
        state = RemoteBattleState(
            phase = RemoteBattlePhase.QUESTION, amount = game.amount, number = game.number,
            question = visible, scores = game.scores
        )
        return Question(visible, game.number)
    }

    private fun wireWinner(scores: BattleScores): String = when (scores.winner) {
        role -> user
        null -> BattleProtocolRules.draw
        else -> checkNotNull(peer)
    }

    private fun frames(vararg payloads: BattlePayload): List<String> =
        payloads.map { BattleCodec.encode(BattleMessage(user, it)) }

    private fun isTerminal(): Boolean =
        state.phase == RemoteBattlePhase.FINISHED || state.phase == RemoteBattlePhase.STOPPED
}
