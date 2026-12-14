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
        val label = battleFrameLabel(frame)
        if (isTerminal()) return reject(label, "terminal_phase")
        val message = try {
            BattleCodec.decode(frame)
        } catch (error: BattleProtocolException) {
            // Tell the peer, which would otherwise wait for its timeout.
            return abandon(error.message ?: "Message Battle invalide.")
        }
        if (message.user == user) return reject(label, "own_battle_echo")
        if (peer != null && peer != message.user) return reject(label, "unexpected_peer")

        if (message.payload == Leave) {
            stop("L’autre joueur a quitté la Battle.")
            battleTrace("RECEIVE $label state=accepted role=$role phase=${state.phase}")
            return emptyList()
        }
        val before = state
        val replies = if (role == BattlePlayer.HOST) receiveAsHost(message, label) else receiveAsClient(message, label)
        if (before !== state) {
            battleTrace("RECEIVE $label state=accepted role=$role phase=${before.phase}->${state.phase}")
        }
        return replies
    }

    private fun receiveAsHost(message: BattleMessage, label: String): List<String> = when (val data = message.payload) {
        is Join -> if (state.phase == RemoteBattlePhase.WAITING) {
            peer = message.user
            peerGrade = data.grade
            state = state.copy(phase = RemoteBattlePhase.JOINED)
            frames(JoinAck(user, playerGrade))
        } else reject(label, "expected_waiting_phase")

        Ready -> if (state.phase == RemoteBattlePhase.JOINED && message.user == peer) {
            val grade = BattleProtocolRules.commonGrade(playerGrade, checkNotNull(peerGrade), maximumGrade)
            val questions = try {
                questionFactory(grade)
            } catch (_: IllegalArgumentException) {
                emptyList()
            }
            if (questions.isEmpty()) {
                battleTrace("RECEIVE $label role=$role outcome=game_setup_failed reason=no_questions")
                stop("Impossible de créer les questions de la Battle.")
                frames(Leave)
            } else {
                kinds = questions.map { it.first }
                val game = BattleEngine(questions.map { it.second })
                engine = game
                frames(Start(game.amount, grade), openQuestion(game))
            }
        } else reject(label, if (state.phase != RemoteBattlePhase.JOINED) "expected_joined_phase" else "peer_not_registered")

        is Submit -> submitAsHost(BattlePlayer.CLIENT, data.question_number, data.answer, label)
        else -> reject(label, "unexpected_kind_for_host")
    }

    private fun receiveAsClient(message: BattleMessage, label: String): List<String> = when (val data = message.payload) {
        is JoinAck -> if (state.phase == RemoteBattlePhase.WAITING) {
            peer = message.user
            state = state.copy(phase = RemoteBattlePhase.JOINED)
            frames(Ready)
        } else reject(label, "expected_waiting_phase")

        is Start -> if (state.phase == RemoteBattlePhase.JOINED) {
            state = state.copy(phase = RemoteBattlePhase.STARTED, amount = data.amount)
            emptyList()
        } else reject(label, "expected_joined_phase")

        is Question -> {
            val rejection = when {
                state.phase !in listOf(RemoteBattlePhase.STARTED, RemoteBattlePhase.CORRECTION) -> "expected_start_or_correction_phase"
                data.question_number != state.number + 1 -> "unexpected_question_number"
                data.question_number >= state.amount -> "question_number_out_of_range"
                else -> null
            }
            if (rejection == null) {
                state = state.copy(
                    phase = RemoteBattlePhase.QUESTION,
                    number = data.question_number,
                    question = data.question,
                    selected = null,
                    correct = null
                )
                emptyList()
            } else reject(label, rejection)
        }

        is Correction -> {
            val rejection = when {
                state.phase != RemoteBattlePhase.QUESTION -> "expected_question_phase"
                state.number != data.question_number -> "unexpected_question_number"
                state.selected == null -> "local_answer_missing"
                data.answer !in checkNotNull(state.question).answers -> "correction_answer_not_in_choices"
                data.score_host - state.scores.host !in 0..1 ||
                    data.score_client - state.scores.client !in 0..1 -> "invalid_score_increment"
                else -> null
            }
            if (rejection == null) {
                state = state.copy(
                    phase = RemoteBattlePhase.CORRECTION,
                    correct = data.answer,
                    scores = BattleScores(data.score_host, data.score_client)
                )
                emptyList()
            } else reject(label, rejection)
        }

        is Finish -> {
            val rejection = when {
                state.phase != RemoteBattlePhase.CORRECTION -> "expected_correction_phase"
                state.number != state.amount - 1 -> "last_question_not_reached"
                state.scores != BattleScores(data.score_host, data.score_client) -> "final_score_mismatch"
                data.winner != wireWinner(state.scores) -> "winner_mismatch"
                else -> null
            }
            if (rejection == null) {
                state = state.copy(phase = RemoteBattlePhase.FINISHED)
                emptyList()
            } else reject(label, rejection)
        }

        else -> reject(label, "unexpected_kind_for_client")
    }

    private fun reject(label: String, reason: String): List<String> {
        battleTrace("RECEIVE $label state=rejected role=$role phase=${state.phase} active_question=${state.number} reason=$reason")
        return emptyList()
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

    private fun submitAsHost(player: BattlePlayer, number: Int, answer: String, label: String? = null): List<String> {
        val game = engine
        if (game == null || state.phase != RemoteBattlePhase.QUESTION) {
            return if (label == null) emptyList() else reject(label, "expected_active_question")
        }
        val updated = game.submit(player, number, answer)
        if (updated === game) {
            if (label == null) return emptyList()
            val reason = when {
                number != game.number -> "unexpected_question_number"
                player in game.answers -> "duplicate_answer"
                answer !in checkNotNull(state.question).answers -> "answer_not_in_choices"
                else -> "round_already_closed"
            }
            return reject(label, reason)
        }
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

    fun stop(reason: String, sendFailed: Boolean = false) {
        if (!isTerminal() || (sendFailed && role == BattlePlayer.HOST && state.phase == RemoteBattlePhase.FINISHED)) {
            battleTrace("MATCH role=$role phase=${state.phase}->STOPPED question=${state.number}")
            state = state.copy(phase = RemoteBattlePhase.STOPPED, error = reason)
        }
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
