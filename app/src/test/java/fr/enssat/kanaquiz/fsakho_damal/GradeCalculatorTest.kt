package fr.enssat.kanaquiz.fsakho_damal

import org.junit.Assert.assertEquals
import org.junit.Test

class GradeCalculatorTest {
    @Test
    fun kanaProgressFromOneAndIgnoreFakeResults() {
        val results = listOf(
            result(1, mode = Mode.HIRAGANA),
            result(2).copy(isFake = true),
            result(3, mode = Mode.KATAKANA)
        )
        val statistics = QuizStatistics.from(results.reversed())
        assertEquals(1, QuizStatistics.from(emptyList()).grade)
        assertEquals(listOf(2, 3), statistics.gradeHistory)
        assertEquals(100, statistics.averagePercent)
        assertEquals(listOf(1L, 3L), statistics.history.map { it.id })
    }

    @Test
    fun difficultQuizzesReachNineAndOneFailureCostsAtMostOneGrade() {
        val successes = (1L..10L).map { result(it) }
        assertEquals(listOf(2, 3, 4, 5, 6, 7, 8, 9, 9, 9), GradeCalculator.history(successes))
        assertEquals(8, GradeCalculator.history(successes + result(11, score = 0)).last())
    }

    @Test
    fun recentResultsWeighMoreAndResultsOutsideTheWindowLeaveTheTarget() {
        val failures = (2L..10L).map { result(it, score = 0) }
        val earlySuccess = listOf(result(1)) + failures
        assertEquals(1, GradeCalculator.history(earlySuccess).last())
        assertEquals(2, GradeCalculator.history(failures + result(11)).last())
        assertEquals(1, GradeCalculator.history(earlySuccess + result(11, score = 3)).last())
    }

    private fun result(id: Long, score: Int = 10, mode: Mode = Mode.KANJI) =
        QuizResult(mode.name, QuestionType.CHAR_TO_READING.name, 9, score, 10, id, id)
}
