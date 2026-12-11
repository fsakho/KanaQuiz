package fr.enssat.kanaquiz.fsakho_damal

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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

@Composable
fun QuizConfigScreen(
    onStart: (QuizConfig) -> Unit,
    onBack: () -> Unit,
    maxKanjiGrade: Int,
    error: String? = null
) {
    var mode by rememberSaveable {
        mutableStateOf(Mode.HIRAGANA)
    }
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
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        TextButton(onClick = onBack) {
            Text("← Retour")
        }

        Column(
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = "練習 · PRATIQUE",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
                letterSpacing = 2.sp
            )

            Text(
                text = "Préparer un quiz",
                style = MaterialTheme.typography.headlineLarge
            )

            Text(
                text = "Personnalisez votre entraînement.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Spacer(Modifier.height(4.dp))

        ConfigSectionTitle("01", "Type de caractères")

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Mode.entries.forEach { item ->

                val selected = mode == item

                val symbol = when (item) {
                    Mode.HIRAGANA -> "あ"
                    Mode.KATAKANA -> "ア"
                    Mode.KANJI -> "漢"
                }

                val label = when (item) {
                    Mode.HIRAGANA -> "Hiragana"
                    Mode.KATAKANA -> "Katakana"
                    Mode.KANJI -> "Kanji"
                }

                OutlinedCard(
                    onClick = {
                        mode = item
                        questionType = if (item == Mode.KANJI) {
                            QuestionType.CHAR_TO_MEANING
                        } else {
                            QuestionType.CHAR_TO_ROMAJI
                        }
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.outlinedCardColors(
                        containerColor = if (selected)
                            MaterialTheme.colorScheme.primaryContainer
                        else
                            MaterialTheme.colorScheme.surface
                    ),
                    border = BorderStroke(
                        width = if (selected) 1.5.dp else 1.dp,
                        color = if (selected)
                            MaterialTheme.colorScheme.primary
                        else
                            MaterialTheme.colorScheme.outline
                    )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = symbol,
                            fontSize = 36.sp,
                            color = if (selected)
                                MaterialTheme.colorScheme.primary
                            else
                                MaterialTheme.colorScheme.onSurface
                        )

                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (selected)
                                FontWeight.Bold
                            else
                                FontWeight.Normal
                        )
                    }
                }
            }
        }

        ConfigSectionTitle("02", "Type de question")

        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            questionTypes.forEach { type ->

                val selected = questionType == type

                OutlinedCard(
                    onClick = { questionType = type },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.outlinedCardColors(
                        containerColor = if (selected)
                            MaterialTheme.colorScheme.primaryContainer
                        else
                            MaterialTheme.colorScheme.surface
                    ),
                    border = BorderStroke(
                        1.dp,
                        if (selected)
                            MaterialTheme.colorScheme.primary
                        else
                            MaterialTheme.colorScheme.outline
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = selected,
                            onClick = null,
                            modifier = Modifier.padding(end = 12.dp)
                        )

                        Text(
                            text = type.label(),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        if (mode == Mode.KANJI) {
            OutlinedCard(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp)
                ) {
                    Text(
                        text = "Grade minimal des kanji · $grade",
                        style = MaterialTheme.typography.titleMedium
                    )

                    if (maxKanjiGrade > 1) {
                        Slider(
                            value = grade.toFloat(),
                            onValueChange = {
                                grade = it.roundToInt()
                            },
                            valueRange = 1f..maxKanjiGrade.toFloat(),
                            steps = maxKanjiGrade - 2
                        )
                    }
                }
            }
        }

        ConfigSectionTitle("03", "Options")

        OutlinedCard(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.outlinedCardColors(
                containerColor = MaterialTheme.colorScheme.surface
            )
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp)
            ) {
                ConfigOption(
                    title = "Activer les aides",
                    checked = withHelp,
                    onCheckedChange = { withHelp = it }
                )

                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant
                )

                ConfigOption(
                    title = "Activer la prononciation",
                    checked = withTts,
                    onCheckedChange = { withTts = it }
                )
            }
        }

        error?.let {
            Text(
                text = it,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium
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
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp),
            shape = RoundedCornerShape(14.dp)
        ) {
            Text("Commencer le quiz →")
        }

        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun ConfigSectionTitle(
    number: String,
    title: String
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = number,
            color = MaterialTheme.colorScheme.primary,
            style = MaterialTheme.typography.labelLarge
        )

        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun ConfigOption(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium
        )

        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange
        )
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