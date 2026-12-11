package fr.enssat.kanaquiz.fsakho_damal

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
fun QuizScreen(
    questions: List<QuizQuestion>,
    config: QuizConfig,
    onSpeak: (String) -> Unit,
    onSaveResult: suspend (Int, Int) -> Unit,
    onFinish: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var saving by remember { mutableStateOf(false) }
    var saveFailed by rememberSaveable { mutableStateOf(false) }
    var currentIndex by rememberSaveable { mutableIntStateOf(0) }
    var score by rememberSaveable { mutableIntStateOf(0) }
    var selectedAnswer by rememberSaveable { mutableStateOf<String?>(null) }
    var showHint by rememberSaveable { mutableStateOf(false) }
    var results by rememberSaveable { mutableStateOf(BooleanArray(0)) }
    var showQuitDialog by rememberSaveable { mutableStateOf(false) }
    BackHandler {
        if (!saving) {
            if (currentIndex < questions.size) showQuitDialog = true
            else onFinish()
        }
    }
    if (showQuitDialog) {
        AlertDialog(
            onDismissRequest = { showQuitDialog = false },
            title = { Text("Quitter le quiz ?") },
            text = { Text("Votre quiz en cours ne sera pas enregistré.") },
            confirmButton = {
                TextButton(onClick = {
                    showQuitDialog = false
                    onFinish()
                }) { Text("Quitter") }
            },
            dismissButton = {
                TextButton(onClick = { showQuitDialog = false }) { Text("Continuer le quiz") }
            }
        )
    }
    val colors = MaterialTheme.colorScheme
    val scroll = rememberScrollState()
    LaunchedEffect(currentIndex) { scroll.scrollTo(0) }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(scroll).padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (currentIndex < questions.size) {
            val question = questions[currentIndex]
            val answered = selectedAnswer != null
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Start) {
                TextButton(enabled = !saving, onClick = { showQuitDialog = true }) {
                    Text("Quitter le quiz")
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("練習 · QUIZ", color = colors.primary, style = MaterialTheme.typography.labelSmall, letterSpacing = 2.sp)
                    Text("Question ${currentIndex + 1}/${questions.size}", style = MaterialTheme.typography.headlineMedium)
                }
                Surface(shape = RoundedCornerShape(20.dp), color = colors.secondaryContainer, contentColor = colors.onSecondaryContainer) {
                    Text("Score : $score", Modifier.padding(horizontal = 12.dp, vertical = 8.dp), style = MaterialTheme.typography.labelLarge)
                }
            }
            LinearProgressIndicator(progress = { (currentIndex + if (answered) 1 else 0).toFloat() / questions.size }, modifier = Modifier.fillMaxWidth(), trackColor = colors.surfaceVariant)
            OutlinedCard(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), colors = CardDefaults.outlinedCardColors(containerColor = colors.surface)) {
                Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(config.questionType.label().uppercase(), style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant, textAlign = TextAlign.Center)
                    Text(question.question, fontSize = if (question.question.length <= 2) 76.sp else 32.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(vertical = 12.dp))
                    val reverseQuestion = config.questionType in listOf(QuestionType.ROMAJI_TO_CHAR, QuestionType.MEANING_TO_CHAR, QuestionType.READING_TO_CHAR)
                    if (config.withTts && question.speechText != null && (!reverseQuestion || answered)) {
                        OutlinedButton(onClick = { onSpeak(question.speechText) }) { Text("Écouter") }
                    }
                    if (config.withHelp && question.hint != null) {
                        if (!showHint) TextButton(onClick = { showHint = true }) { Text("Afficher l'indice") }
                        else Text("Indice : ${question.hint}", style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
                    }
                }
            }
            Text("Choisissez votre réponse", style = MaterialTheme.typography.titleMedium, modifier = Modifier.fillMaxWidth())
            question.choices.forEachIndexed { index, choice ->
                val correctChoice = answered && choice == question.correctAnswer
                val wrongChoice = answered && choice == selectedAnswer && !correctChoice
                val background = when { correctChoice -> colors.secondaryContainer; wrongChoice -> colors.primaryContainer; else -> colors.surface }
                val foreground = when { correctChoice -> colors.onSecondaryContainer; wrongChoice -> colors.onPrimaryContainer; else -> colors.onSurface }
                val border = when { correctChoice -> colors.secondary; wrongChoice -> colors.error; else -> colors.outline }
                OutlinedButton(
                    onClick = {
                        if (selectedAnswer == null) {
                            selectedAnswer = choice
                            val correct = choice == question.correctAnswer
                            if (correct) score++
                            results = results + correct
                        }
                    },
                    enabled = !answered,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, border),
                    colors = ButtonDefaults.outlinedButtonColors(containerColor = background, contentColor = foreground, disabledContainerColor = background, disabledContentColor = foreground)
                ) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(('A' + index).toString(), style = MaterialTheme.typography.labelLarge, modifier = Modifier.width(24.dp))
                        Text(choice, fontSize = 20.sp, textAlign = TextAlign.Center, modifier = Modifier.weight(1f).padding(vertical = 4.dp))
                        Text(if (correctChoice) "✓" else if (wrongChoice) "×" else "", modifier = Modifier.width(24.dp), textAlign = TextAlign.End)
                    }
                }
            }
            if (answered) {
                val correct = selectedAnswer == question.correctAnswer
                Surface(shape = RoundedCornerShape(12.dp), color = if (correct) colors.secondaryContainer else colors.primaryContainer, contentColor = if (correct) colors.onSecondaryContainer else colors.onPrimaryContainer, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(if (correct) "✓ Bonne réponse !" else "× Mauvaise réponse !", style = MaterialTheme.typography.titleMedium)
                        if (!correct) Text("Bonne réponse : ${question.correctAnswer}", textAlign = TextAlign.Center)
                    }
                }
                if (saveFailed) Text("Enregistrement impossible. Réessayez.", color = colors.error)
                Button(
                    enabled = !saving,
                    onClick = {
                        if (saving) return@Button
                        if (currentIndex == questions.lastIndex) {
                            saving = true
                            saveFailed = false
                            scope.launch {
                                try {
                                    onSaveResult(score, questions.size)
                                    currentIndex++
                                } catch (error: CancellationException) {
                                    throw error
                                } catch (_: Exception) {
                                    saveFailed = true
                                } finally { saving = false }
                            }
                        } else {
                            currentIndex++
                            selectedAnswer = null
                            showHint = false
                        }
                    },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp), shape = RoundedCornerShape(14.dp)
                ) {
                    Text(when { saving -> "Enregistrement…"; currentIndex == questions.lastIndex -> "Voir les résultats"; else -> "Question suivante" })
                }
            }
        } else {
            val fraction = if (questions.isEmpty()) 0f else score.toFloat() / questions.size
            Text("結果 · RÉSULTATS", color = colors.primary, style = MaterialTheme.typography.labelSmall, letterSpacing = 2.sp)
            Text("Quiz terminé !", style = MaterialTheme.typography.headlineLarge, textAlign = TextAlign.Center)
            Box(Modifier.size(176.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxSize(), color = colors.secondary, trackColor = colors.surfaceVariant, strokeWidth = 9.dp)
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("${(fraction * 100).toInt()}%", fontSize = 40.sp, fontWeight = FontWeight.Bold)
                    Text("$score / ${questions.size}", color = colors.onSurfaceVariant)
                }
            }
            Text(when { fraction >= .8f -> "Très bien !"; fraction >= .5f -> "Bien joué !"; else -> "Continuez à pratiquer !" }, style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                QuizStatCard(score, "Correctes", true, Modifier.weight(1f))
                QuizStatCard(questions.size - score, "Incorrectes", false, Modifier.weight(1f))
            }
            Text("Détail des réponses", style = MaterialTheme.typography.titleMedium, modifier = Modifier.fillMaxWidth())
            results.toList().chunked(5).forEachIndexed { rowIndex, row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    row.forEachIndexed { index, correct ->
                        Surface(modifier = Modifier.weight(1f), shape = RoundedCornerShape(8.dp), color = if (correct) colors.secondaryContainer else colors.primaryContainer, contentColor = if (correct) colors.onSecondaryContainer else colors.onPrimaryContainer) {
                            Text("${rowIndex * 5 + index + 1} ${if (correct) "✓" else "×"}", Modifier.padding(vertical = 10.dp), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                    repeat(5 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
            Button(onClick = onFinish, modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp), shape = RoundedCornerShape(14.dp)) { Text("Retour à l'accueil") }
        }
    }
}

@Composable
private fun QuizStatCard(value: Int, label: String, correct: Boolean, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Surface(modifier = modifier, shape = RoundedCornerShape(14.dp), color = if (correct) colors.secondaryContainer else colors.primaryContainer, contentColor = if (correct) colors.onSecondaryContainer else colors.onPrimaryContainer) {
        Column(Modifier.padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(value.toString(), style = MaterialTheme.typography.headlineMedium)
            Text(label, style = MaterialTheme.typography.labelMedium)
        }
    }
}