package fr.enssat.kanaquiz.fsakho_damal

internal enum class BattlePlayer { HOST, CLIENT }

internal data class BattleScores(val host: Int = 0, val client: Int = 0) : java.io.Serializable {
    val winner: BattlePlayer?
        get() = when {
            host > client -> BattlePlayer.HOST
            client > host -> BattlePlayer.CLIENT
            else -> null
        }

    operator fun get(player: BattlePlayer): Int = if (player == BattlePlayer.HOST) host else client
}

internal data class BattleEngine(
    private val questions: List<QuizQuestion>,
    val number: Int = 0,
    val answers: Map<BattlePlayer, String> = emptyMap(),
    val scores: BattleScores = BattleScores()
) : java.io.Serializable {
    init {
        require(questions.isNotEmpty())
    }

    val amount: Int get() = questions.size
    val finished: Boolean get() = number == amount
    val question: QuizQuestion? get() = questions.getOrNull(number)
    val corrected: Boolean get() = answers.size == 2

    fun submit(player: BattlePlayer, questionNumber: Int, answer: String): BattleEngine {
        val current = question ?: return this
        if (number != questionNumber || player in answers || answer !in current.choices) return this

        val updatedAnswers = answers + (player to answer)
        val updatedScores = if (updatedAnswers.size == 2) {
            BattleScores(
                scores.host + (if (updatedAnswers[BattlePlayer.HOST] == current.correctAnswer) 1 else 0),
                scores.client + (if (updatedAnswers[BattlePlayer.CLIENT] == current.correctAnswer) 1 else 0)
            )
        } else {
            scores
        }
        return copy(answers = updatedAnswers, scores = updatedScores)
    }

    fun next(): BattleEngine = if (corrected) copy(number = number + 1, answers = emptyMap()) else this
}

internal fun battleOutcome(scores: BattleScores): String = when (scores.winner) {
    BattlePlayer.HOST -> "Joueur 1 gagne"
    BattlePlayer.CLIENT -> "Joueur 2 gagne"
    null -> "Égalité"
}
