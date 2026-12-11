package fr.enssat.kanaquiz.fsakho_damal

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.DateFormat
import java.util.Date

@Composable
fun ProgressScreen(statistics: QuizStatistics?, onBack: () -> Unit) {
    val dateFormat = remember { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT) }
    val colors = MaterialTheme.colorScheme
    Scaffold { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                TextButton(onClick = onBack) { Text("← Retour") }
                Text("成長 · MON APPRENTISSAGE", style = MaterialTheme.typography.labelSmall,
                    color = colors.primary, letterSpacing = 2.sp)
                Text("Progression", style = MaterialTheme.typography.headlineLarge)
                Text("Chaque quiz compte.", color = colors.onSurfaceVariant)
            }
            if (statistics == null) {
                item { Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() } }
            } else {
                item {
                    Card(shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = colors.primary, contentColor = colors.onPrimary)) {
                        Box(Modifier.fillMaxWidth().padding(20.dp)) {
                            Text("級", fontSize = 80.sp, color = colors.onPrimary.copy(alpha = .18f), modifier = Modifier.align(Alignment.CenterEnd))
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("GRADE ACTUEL", style = MaterialTheme.typography.labelSmall, letterSpacing = 2.sp)
                                Text("Grade ${statistics.grade}", style = MaterialTheme.typography.headlineLarge)
                                Text("Votre niveau de maîtrise", style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
                item {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        ProgressMetric("Quiz terminés", statistics.history.size.toString(), "練", Modifier.weight(1f), false)
                        ProgressMetric("Score moyen", if (statistics.history.isEmpty()) "—" else "${statistics.averagePercent} %", "達", Modifier.weight(1f), true)
                    }
                }
                if (statistics.history.isEmpty()) {
                    item {
                        OutlinedCard(Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp)) {
                            Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("学", fontSize = 42.sp, color = colors.primary)
                                Text("Votre aventure commence", style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
                                Text("Terminez un quiz pour voir votre évolution.", textAlign = TextAlign.Center, color = colors.onSurfaceVariant)
                            }
                        }
                    }
                } else {
                    item {
                        OutlinedCard(Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp), colors = CardDefaults.outlinedCardColors(containerColor = colors.surface)) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Text("Évolution du grade", style = MaterialTheme.typography.titleMedium)
                                GradeChart(statistics.gradeHistory)
                            }
                        }
                    }
                    item { Text("Historique", style = MaterialTheme.typography.headlineSmall) }
                    items(statistics.history.asReversed(), key = { it.id }) { result ->
                        val mode = when (result.mode) {
                            Mode.HIRAGANA.name -> "Hiragana"
                            Mode.KATAKANA.name -> "Katakana"
                            else -> "Kanji · grade ${result.grade}"
                        }
                        val symbol = when (result.mode) {
                            Mode.HIRAGANA.name -> "あ"
                            Mode.KATAKANA.name -> "ア"
                            else -> "漢"
                        }
                        val type = QuestionType.entries.find { it.name == result.questionType }?.label() ?: result.questionType
                        val date = result.completedAt?.let { dateFormat.format(Date(it)) } ?: "Date inconnue"
                        val ratio = if (result.totalQuestions > 0) (result.score.toFloat() / result.totalQuestions).coerceIn(0f, 1f) else 0f
                        OutlinedCard(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), colors = CardDefaults.outlinedCardColors(containerColor = colors.surface)) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Surface(Modifier.size(46.dp), shape = RoundedCornerShape(12.dp), color = colors.primaryContainer, contentColor = colors.onPrimaryContainer) {
                                        Box(contentAlignment = Alignment.Center) { Text(symbol, fontSize = 26.sp) }
                                    }
                                    Column(Modifier.weight(1f)) {
                                        Text(mode, style = MaterialTheme.typography.titleSmall)
                                        Text(type, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                                    }
                                    Text("${(ratio * 100).toInt()} %", style = MaterialTheme.typography.titleMedium, color = colors.onSecondaryContainer, fontWeight = FontWeight.Bold)
                                }
                                LinearProgressIndicator(progress = { ratio }, modifier = Modifier.fillMaxWidth().height(5.dp), color = colors.secondary, trackColor = colors.surfaceVariant)
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("${result.score}/${result.totalQuestions}", style = MaterialTheme.typography.labelMedium)
                                    Text(date, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProgressMetric(label: String, value: String, symbol: String, modifier: Modifier, secondary: Boolean) {
    val colors = MaterialTheme.colorScheme
    Card(modifier = modifier, shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(
        containerColor = if (secondary) colors.secondaryContainer else colors.surface,
        contentColor = if (secondary) colors.onSecondaryContainer else colors.onSurface
    )) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(symbol, fontSize = 24.sp, color = if (secondary) colors.onSecondaryContainer else colors.primary)
            Text(value, style = MaterialTheme.typography.headlineMedium)
            Text(label, style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
private fun GradeChart(grades: List<Int>) {
    if (grades.isEmpty()) {
        Text("Aucune évolution disponible.", style = MaterialTheme.typography.bodySmall)
        return
    }
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val lineColor = MaterialTheme.colorScheme.primary
    val axisHeight = 180.dp
    val description = "Évolution sur ${grades.size} quiz, départ au grade 1, grade actuel ${grades.last()}"
    Row(Modifier.fillMaxWidth()) {
        Column(Modifier.height(axisHeight).padding(end = 8.dp), verticalArrangement = Arrangement.SpaceBetween) {
            for (grade in 9 downTo 1) Text(grade.toString(), style = MaterialTheme.typography.labelSmall)
        }
        Canvas(Modifier.weight(1f).height(axisHeight).semantics { contentDescription = description }) {
            val inset = 8.dp.toPx()
            val chartHeight = size.height - 2 * inset
            val chartWidth = size.width - 2 * inset
            fun y(grade: Int) = inset + (9 - grade) * chartHeight / 8
            for (grade in 1..9) drawLine(gridColor, Offset(inset, y(grade)), Offset(size.width - inset, y(grade)))
            val path = Path().apply {
                moveTo(inset, y(1))
                grades.forEachIndexed { index, grade -> lineTo(inset + (index + 1) * chartWidth / grades.size, y(grade)) }
            }
            val area = Path().apply {
                addPath(path)
                lineTo(size.width - inset, y(1))
                lineTo(inset, y(1))
                close()
            }
            drawPath(area, lineColor.copy(alpha = .12f))
            drawPath(path, lineColor, style = Stroke(width = 2.5.dp.toPx()))
            drawCircle(lineColor, 4.dp.toPx(), Offset(size.width - inset, y(grades.last())))
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text("Départ", style = MaterialTheme.typography.labelSmall)
        Text("Quiz ${grades.size}", style = MaterialTheme.typography.labelSmall)
    }
}