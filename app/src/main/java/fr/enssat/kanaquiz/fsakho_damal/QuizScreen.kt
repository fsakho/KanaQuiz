package fr.enssat.kanaquiz.fsakho_damal

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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
    var currentIndex by rememberSaveable {
        mutableIntStateOf(0)
    }

    var score by rememberSaveable {
        mutableIntStateOf(0)
    }

    var selectedAnswer by rememberSaveable {
        mutableStateOf<String?>(null)
    }

    var showHint by rememberSaveable {
        mutableStateOf(false)
    }

    var results by rememberSaveable {
        mutableStateOf(BooleanArray(0))
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {

        if (currentIndex < questions.size) {

            val question = questions[currentIndex]
            val answered = selectedAnswer != null

            Text(
                text = "Question ${currentIndex + 1}/${questions.size}",
                style = MaterialTheme.typography.titleLarge
            )

            LinearProgressIndicator(
                progress = {
                    currentIndex.toFloat() / questions.size
                },
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = question.question,
                fontSize = 48.sp,
                textAlign = TextAlign.Center
            )

            // Bouton de prononciation
            val reverseQuestion = config.questionType in listOf(
                QuestionType.ROMAJI_TO_CHAR,
                QuestionType.MEANING_TO_CHAR,
                QuestionType.READING_TO_CHAR
            )

            if (
                config.withTts &&
                question.speechText != null &&
                (!reverseQuestion || answered)
            ) {
                OutlinedButton(
                    onClick = {
                        onSpeak(question.speechText)
                    }
                ) {
                    Text("Écouter")
                }
            }

            // Bouton d'aide
            if (config.withHelp && question.hint != null) {

                if (!showHint) {
                    TextButton(
                        onClick = {
                            showHint = true
                        }
                    ) {
                        Text("Afficher l'indice")
                    }
                } else {
                    Text(
                        text = "Indice : ${question.hint}",
                        style = MaterialTheme.typography.bodyLarge
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Les quatre propositions
            question.choices.forEach { choice ->

                val color = when {
                    !answered ->
                        MaterialTheme.colorScheme.primary

                    choice == question.correctAnswer ->
                        Color(0xFF2E7D32)

                    choice == selectedAnswer ->
                        Color(0xFFC62828)

                    else ->
                        MaterialTheme.colorScheme.outline
                }

                OutlinedButton(
                    onClick = {
                        if (!answered) {
                            selectedAnswer = choice

                            val correct =
                                choice == question.correctAnswer

                            if (correct) {
                                score++
                            }

                            results = results + correct
                        }
                    },
                    enabled = !answered,
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = color,
                        disabledContentColor = color
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = choice,
                        fontSize = 20.sp
                    )
                }
            }

            // Résultat de la réponse
            if (answered) {

                val correct =
                    selectedAnswer == question.correctAnswer

                Text(
                    text = if (correct) {
                        "Bonne réponse !"
                    } else {
                        "Mauvaise réponse !"
                    },
                    color = if (correct) {
                        Color(0xFF2E7D32)
                    } else {
                        Color(0xFFC62828)
                    },
                    style = MaterialTheme.typography.titleMedium
                )

                if (!correct) {
                    Text(
                        text = "Bonne réponse : ${question.correctAnswer}"
                    )
                }

                if (saveFailed) {
                    Text(
                        "Enregistrement impossible. Réessayez.",
                        color = MaterialTheme.colorScheme.error
                    )
                }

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
                                } finally {
                                    saving = false
                                }
                            }
                        } else {
                            currentIndex++
                            selectedAnswer = null
                            showHint = false
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        when {
                            saving -> "Enregistrement…"
                            currentIndex == questions.lastIndex -> "Voir les résultats"
                            else -> "Question suivante"
                        }
                    )
                }
            }

            Text(
                text = "Score : $score",
                style = MaterialTheme.typography.bodyLarge
            )

        } else {

            // Écran des résultats
            Text(
                text = "Quiz terminé !",
                style = MaterialTheme.typography.headlineMedium
            )

            Text(
                text = "$score / ${questions.size}",
                fontSize = 40.sp
            )

            Text(
                text = "Résultats",
                style = MaterialTheme.typography.titleMedium
            )

            results.forEachIndexed { index, correct ->
                Text(
                    text = "Question ${index + 1} : " +
                            if (correct) "Correcte" else "Incorrecte",
                    color = if (correct) {
                        Color(0xFF2E7D32)
                    } else {
                        Color(0xFFC62828)
                    }
                )
            }

            Spacer(modifier = Modifier.height(24.dp))

            Button(
                onClick = onFinish,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Retour à l'accueil")
            }
        }
    }
}