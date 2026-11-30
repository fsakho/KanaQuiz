package fr.enssat.kanaquiz.fsakho_damal

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import java.text.DateFormat
import java.util.Date

@Composable
fun ProgressScreen(statistics: QuizStatistics?, onBack: () -> Unit) {
    val dateFormat = remember { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT) }
    Scaffold { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding).padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                TextButton(onClick = onBack) { Text("Retour") }
                Text("Progression", style = MaterialTheme.typography.headlineMedium)
            }
            if (statistics == null) {
                item { CircularProgressIndicator() }
            } else {
                item {
                    Text("Grade actuel · ${statistics.grade}", style = MaterialTheme.typography.titleLarge)
                    Text("Quiz terminés · ${statistics.history.size}")
                    if (statistics.history.isNotEmpty()) {
                        Text("Score moyen · ${statistics.averagePercent} %")
                    }
                }
                if (statistics.history.isEmpty()) {
                    item { Text("Terminez un quiz pour voir votre évolution.") }
                } else {
                    item {
                        Text("Évolution du grade", style = MaterialTheme.typography.titleMedium)
                        GradeChart(statistics.gradeHistory)
                    }
                    item { Text("Historique", style = MaterialTheme.typography.titleMedium) }
                    items(statistics.history.asReversed(), key = { it.id }) { result ->
                        val mode = when (result.mode) {
                            Mode.HIRAGANA.name -> "Hiragana"
                            Mode.KATAKANA.name -> "Katakana"
                            else -> "Kanji · grade ${result.grade}"
                        }
                        val type = QuestionType.entries.find { it.name == result.questionType }?.label()
                            ?: result.questionType
                        val date = result.completedAt?.let { dateFormat.format(Date(it)) }
                            ?: "Date inconnue"
                        HorizontalDivider()
                        Text(
                            "$mode · ${result.score}/${result.totalQuestions}",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(type)
                        Text(date, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

@Composable
private fun GradeChart(grades: List<Int>) {
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val lineColor = MaterialTheme.colorScheme.primary
    val axisHeight = 168.dp
    val description = "Évolution sur ${grades.size} quiz, départ au grade 1, grade actuel ${grades.last()}"
    Row(Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.height(axisHeight).padding(end = 8.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            for (grade in 9 downTo 1) {
                Text(grade.toString(), style = MaterialTheme.typography.labelSmall)
            }
        }
        Canvas(
            modifier = Modifier.weight(1f).height(axisHeight)
                .semantics { contentDescription = description }
        ) {
            val inset = 8.dp.toPx()
            val chartHeight = size.height - 2 * inset
            val chartWidth = size.width - 2 * inset
            fun y(grade: Int) = inset + (9 - grade) * chartHeight / 8

            for (grade in 1..9) {
                drawLine(gridColor, Offset(inset, y(grade)), Offset(size.width - inset, y(grade)))
            }
            val path = Path().apply {
                moveTo(inset, y(1))
                grades.forEachIndexed { index, grade ->
                    lineTo(inset + (index + 1) * chartWidth / grades.size, y(grade))
                }
            }
            drawPath(path, lineColor, style = Stroke(width = 2.dp.toPx()))
            drawCircle(lineColor, 4.dp.toPx(), Offset(size.width - inset, y(grades.last())))
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text("Départ", style = MaterialTheme.typography.labelSmall)
        Text("Quiz ${grades.size}", style = MaterialTheme.typography.labelSmall)
    }
}
