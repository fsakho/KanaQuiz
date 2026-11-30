package fr.enssat.kanaquiz.fsakho_damal

import kotlin.math.roundToInt

object GradeCalculator {
    private const val windowSize = 10

    /**
     * Pour chaque quiz réel, la fenêtre contient ce quiz et jusqu’à neuf précédents.
     * Elle pondère les résultats de 1 (le plus ancien) à N (le plus récent).
     * La contribution d’un quiz vaut 1 + (plafond - 1) × taux de réussite.
     * Le plafond vaut 3 pour les kana et min(9, grade choisi + 2) pour les kanji.
     * La moyenne arrondie fournit le grade cible. Le grade part de 1 et se
     * rapproche de la cible d’au plus un niveau par quiz, à la hausse ou à la baisse.
     * Les résultats datés sont ordonnés par date, puis par ID. Les anciens
     * résultats sans date précèdent les autres, dans l’ordre de leur ID.
     */
    fun history(results: List<QuizResult>): List<Int> {
        val ordered = realQuizHistory(results)
        var grade = 1
        return ordered.indices.map { index ->
            val window = ordered.subList((index - windowSize + 1).coerceAtLeast(0), index + 1)
            val weightedSum = window.withIndex().sumOf { (position, result) ->
                val ceiling = if (result.mode == Mode.KANJI.name) {
                    (result.grade.coerceIn(1, 9) + 2).coerceAtMost(9)
                } else {
                    3
                }
                (position + 1) * (1 + (ceiling - 1) * result.successRate())
            }
            val weightSum = window.size * (window.size + 1) / 2
            val target = (weightedSum / weightSum).roundToInt()
            grade += (target - grade).coerceIn(-1, 1)
            grade
        }
    }
}
