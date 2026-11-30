package fr.enssat.kanaquiz.fsakho_damal

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

@Composable
fun QuizConfigScreen(
    onStart: (QuizConfig) -> Unit,
    onBack: () -> Unit,
    maxKanjiGrade: Int,
    error: String? = null
) {
    var mode by rememberSaveable { mutableStateOf(Mode.HIRAGANA) }
    var questionType by rememberSaveable {
        mutableStateOf(QuestionType.CHAR_TO_ROMAJI)
    }
    var grade by rememberSaveable { mutableIntStateOf(1) }
    var withHelp by rememberSaveable { mutableStateOf(false) }
    var withTts by rememberSaveable { mutableStateOf(false) }

    val questionTypes = when (mode) {
        Mode.HIRAGANA, Mode.KATAKANA -> listOf(
            QuestionType.CHAR_TO_ROMAJI,
            QuestionType.ROMAJI_TO_CHAR
        )

        Mode.KANJI -> listOf(
            QuestionType.CHAR_TO_MEANING,
            QuestionType.MEANING_TO_CHAR,
            QuestionType.CHAR_TO_READING,
            QuestionType.READING_TO_CHAR
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Configuration du quiz",
            style = MaterialTheme.typography.headlineMedium
        )

        Text("Type de caractères")

        Mode.entries.forEach { item ->
            Row {
                RadioButton(
                    selected = mode == item,
                    onClick = {
                        mode = item
                        questionType = if (item == Mode.KANJI) {
                            QuestionType.CHAR_TO_MEANING
                        } else {
                            QuestionType.CHAR_TO_ROMAJI
                        }
                    }
                )
                Text(
                    text = item.name,
                    modifier = Modifier.padding(top = 12.dp)
                )
            }
        }

        HorizontalDivider()

        Text("Type de question")

        questionTypes.forEach { type ->
            Row {
                RadioButton(
                    selected = questionType == type,
                    onClick = { questionType = type }
                )
                Text(
                    text = type.label(),
                    modifier = Modifier.padding(top = 12.dp)
                )
            }
        }

        if (mode == Mode.KANJI) {
            HorizontalDivider()

            Text("Grade minimal des kanji · $grade")
            if (maxKanjiGrade > 1) {
                Slider(
                    value = grade.toFloat(),
                    onValueChange = { grade = it.roundToInt() },
                    valueRange = 1f..maxKanjiGrade.toFloat(),
                    steps = maxKanjiGrade - 2
                )
            }
        }

        HorizontalDivider()

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("Activer les aides")
            Switch(
                checked = withHelp,
                onCheckedChange = { withHelp = it }
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("Activer la prononciation")
            Switch(
                checked = withTts,
                onCheckedChange = { withTts = it }
            )
        }

        Button(
            onClick = {
                onStart(
                    QuizConfig(
                        mode = mode,
                        questionType = questionType,
                        grade = if (mode == Mode.KANJI) grade else 1,
                        withHelp = withHelp,
                        withTts = withTts
                    )
                )
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Commencer le quiz")
        }

        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }

        OutlinedButton(
            onClick = onBack,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Retour")
        }
    }
}

internal fun QuestionType.label(): String = when (this) {
    QuestionType.CHAR_TO_ROMAJI -> "Trouver le romaji"
    QuestionType.ROMAJI_TO_CHAR -> "Trouver le caractère"
    QuestionType.CHAR_TO_MEANING -> "Trouver la signification"
    QuestionType.MEANING_TO_CHAR -> "Trouver le Kanji"
    QuestionType.CHAR_TO_READING -> "Trouver la prononciation"
    QuestionType.READING_TO_CHAR -> "Trouver le Kanji (prononciation)"
}
