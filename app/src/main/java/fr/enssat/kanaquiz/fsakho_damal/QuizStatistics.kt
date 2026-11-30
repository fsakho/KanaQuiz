package fr.enssat.kanaquiz.fsakho_damal

data class QuizStatistics(
    val history: List<QuizResult>,
    val averagePercent: Int,
    val gradeHistory: List<Int>
) {
    val grade: Int get() = gradeHistory.lastOrNull() ?: 1

    companion object {
        fun from(results: List<QuizResult>): QuizStatistics {
            val history = realQuizHistory(results)
            return QuizStatistics(
                history = history,
                averagePercent = if (history.isEmpty()) 0 else {
                    kotlin.math.round(history.map { it.successRate() }.average() * 100).toInt()
                },
                gradeHistory = GradeCalculator.history(history)
            )
        }
    }
}

internal fun realQuizHistory(results: List<QuizResult>): List<QuizResult> =
    results.filterNot { it.isFake }.sortedWith(compareBy({ it.completedAt }, { it.id }))

internal fun QuizResult.successRate(): Double =
    if (totalQuestions > 0) score.coerceIn(0, totalQuestions).toDouble() / totalQuestions else 0.0
