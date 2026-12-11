package fr.enssat.kanaquiz.fsakho_damal

internal enum class BattlePlayer { HOST, CLIENT }

internal data class BattleScores(
    val host: Int = 0,
    val client: Int = 0
) : java.io.Serializable {

    val winner: BattlePlayer?
        get() = when {
            host > client -> BattlePlayer.HOST
            client > host -> BattlePlayer.CLIENT
            else -> null
        }

    operator fun get(player: BattlePlayer): Int =
        if (player == BattlePlayer.HOST) host else client
}

internal data class BattleEngine(
    private val questions: List<QuizQuestion>,
    val number: Int = 0,
    val answers: Map<BattlePlayer, String> = emptyMap(),
    val scores: BattleScores = BattleScores(),
    val timerSeconds: Int? = null,
    val roundPoints: Map<BattlePlayer, Int> = emptyMap()
) : java.io.Serializable {

    init {
        require(questions.isNotEmpty())
        require(timerSeconds == null || timerSeconds > 0)
    }

    val amount: Int get() = questions.size

    val finished: Boolean get() = number == amount

    val question: QuizQuestion?
        get() = questions.getOrNull(number)

    val corrected: Boolean get() = answers.size == 2

    val timedMode: Boolean get() = timerSeconds != null

    fun submit(
        player: BattlePlayer,
        questionNumber: Int,
        answer: String
    ): BattleEngine {
        return submitTimed(
            player,
            questionNumber,
            answer,
            0L
        )
    }

    fun submitTimed(
        player: BattlePlayer,
        questionNumber: Int,
        answer: String,
        remainingMs: Long
    ): BattleEngine {

        val current = question ?: return this

        if (
            number != questionNumber ||
            player in answers ||
            answer !in current.choices
        ) return this

        if (timedMode && remainingMs <= 0L) {
            return this
        }

        val points = when {
            answer != current.correctAnswer -> 0

            !timedMode -> 1

            else -> {
                val durationMs = timerSeconds!! * 1000L

                val ratio = remainingMs
                    .coerceIn(0L, durationMs)
                    .toDouble() / durationMs

                100 + (100 * ratio).toInt()
            }
        }

        val updatedAnswers = answers + (player to answer)

        val updatedPoints = roundPoints + (player to points)

        return copy(
            answers = updatedAnswers,
            roundPoints = updatedPoints,
            scores = calculateScores(
                updatedAnswers,
                updatedPoints
            )
        )
    }

    fun expireRound(): BattleEngine {

        if (!timedMode || finished || corrected) {
            return this
        }

        var updatedAnswers = answers
        var updatedPoints = roundPoints

        BattlePlayer.entries.forEach { player ->

            if (player !in updatedAnswers) {
                updatedAnswers =
                    updatedAnswers + (player to "")

                updatedPoints =
                    updatedPoints + (player to 0)
            }
        }

        return copy(
            answers = updatedAnswers,
            roundPoints = updatedPoints,
            scores = calculateScores(
                updatedAnswers,
                updatedPoints
            )
        )
    }

    private fun calculateScores(
        updatedAnswers: Map<BattlePlayer, String>,
        updatedPoints: Map<BattlePlayer, Int>
    ): BattleScores {

        if (updatedAnswers.size != 2) {
            return scores
        }

        return BattleScores(
            host = scores.host +
                    (updatedPoints[BattlePlayer.HOST] ?: 0),

            client = scores.client +
                    (updatedPoints[BattlePlayer.CLIENT] ?: 0)
        )
    }

    fun next(): BattleEngine =
        if (corrected) {
            copy(
                number = number + 1,
                answers = emptyMap(),
                roundPoints = emptyMap()
            )
        } else {
            this
        }
}

internal fun battleOutcome(
    scores: BattleScores
): String = when (scores.winner) {
    BattlePlayer.HOST -> "Joueur 1 gagne"
    BattlePlayer.CLIENT -> "Joueur 2 gagne"
    null -> "Égalité"
}