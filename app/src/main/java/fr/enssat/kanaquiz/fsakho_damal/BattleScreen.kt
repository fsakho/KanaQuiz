package fr.enssat.kanaquiz.fsakho_damal

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun BattleScreen(
    kanji: List<Kanji>,
    playerGrade: Int,
    onBack: () -> Unit
) {
    var local by rememberSaveable {
        mutableStateOf<BattleEngine?>(null)
    }
    var remote by rememberSaveable {
        mutableStateOf(false)
    }
    var error by remember {
        mutableStateOf<String?>(null)
    }

    var showLocalConfig by rememberSaveable {
        mutableStateOf(false)
    }

    var timerEnabled by rememberSaveable {
        mutableStateOf(false)
    }

    var timerSeconds by rememberSaveable {
        mutableIntStateOf(15)
    }

    fun back() {
        when {
            local != null -> local = null
            remote -> remote = false
            else -> onBack()
        }
    }
    if (showLocalConfig) {
        AlertDialog(
            onDismissRequest = {
                showLocalConfig = false
            },
            shape = RoundedCornerShape(24.dp),
            title = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "対戦 · CONFIGURATION",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        letterSpacing = 2.sp
                    )

                    Text(
                        text = "Battle locale",
                        style = MaterialTheme.typography.headlineMedium
                    )
                }
            },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Text("Personnalisez votre duel.")

                    HorizontalDivider()

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Column(
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = "Mode chronométré",
                                style = MaterialTheme.typography.titleMedium
                            )

                            Text(
                                text = "Plus vite, plus de points !",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Switch(
                            checked = timerEnabled,
                            onCheckedChange = {
                                timerEnabled = it
                            }
                        )
                    }

                    if (timerEnabled) {
                        Text(
                            text = "Temps par question",
                            style = MaterialTheme.typography.titleSmall
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf(10, 15, 30).forEach { seconds ->
                                FilterChip(
                                    selected = timerSeconds == seconds,
                                    onClick = {
                                        timerSeconds = seconds
                                    },
                                    label = {
                                        Text("$seconds s")
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        Text(
                            text = "Une bonne réponse rapporte de 100 à 200 points selon votre rapidité.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    } else {
                        Text(
                            text = "Jouez à votre rythme. Chaque bonne réponse rapporte 1 point.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        try {
                            local = BattleEngine(
                                questions = battleQuestions(kanji, 1)
                                    .map { it.second },
                                timerSeconds = if (timerEnabled)
                                    timerSeconds
                                else null
                            )

                            error = null
                            showLocalConfig = false

                        } catch (_: IllegalArgumentException) {
                            error = "Impossible de générer les questions de la Battle."
                            showLocalConfig = false
                        }
                    }
                ) {
                    Text("Commencer →")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showLocalConfig = false
                    }
                ) {
                    Text("Annuler")
                }
            }
        )
    }
    BackHandler { back() }

    val game = local
    val maximumGrade = remember(kanji) {
        kanji.mapNotNull(Kanji::grade).maxOrNull() ?: 1
    }

    when {
        game != null -> LocalBattleScreen(
            game,
            onExit = ::back
        )

        remote -> RemoteBattleScreen(
            service = SocketIoBattleRoomService,
            playerGrade = playerGrade,
            maximumGrade = maximumGrade,
            questionFactory = { grade ->
                battleQuestions(kanji, grade)
            },
            onBack = ::back
        )

        else -> Scaffold { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
                    .padding(
                        horizontal = 20.dp,
                        vertical = 12.dp
                    ),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                TextButton(onClick = ::back) {
                    Text("← Retour")
                }

                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "対戦 · COMPÉTITION",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        letterSpacing = 2.sp
                    )

                    Text(
                        text = "Battle",
                        style = MaterialTheme.typography.headlineLarge
                    )

                    Text(
                        text = "Défiez vos connaissances.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                // Bannière principale
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp)
                    ) {
                        Text(
                            text = "戦",
                            fontSize = 88.sp,
                            color = MaterialTheme.colorScheme.onPrimary
                                .copy(alpha = 0.15f),
                            modifier = Modifier.align(
                                Alignment.CenterEnd
                            )
                        )

                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "LE DÉFI",
                                style = MaterialTheme.typography.labelSmall,
                                letterSpacing = 2.sp
                            )

                            Text(
                                text = "Prêt à jouer ?",
                                style = MaterialTheme.typography.headlineMedium
                            )

                            Text(
                                text = "Deux joueurs · Jusqu'à 10 questions",
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }

                Spacer(Modifier.height(4.dp))

                Text(
                    text = "Choisissez votre mode",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )

                // Battle locale
                BattleModeCard(
                    symbol = "対",
                    title = "Battle locale",
                    description = "Sur le même téléphone",
                    action = "Jouer ensemble →",
                    accent = MaterialTheme.colorScheme.primary,
                    accentBackground =
                        MaterialTheme.colorScheme.primaryContainer,
                    onClick = {
                        showLocalConfig = true
                    }
                )

                // Battle distante
                BattleModeCard(
                    symbol = "遠",
                    title = "Battle distante",
                    description = "Affrontez un joueur en ligne",
                    action = "Jouer à distance →",
                    accent = MaterialTheme.colorScheme.onSecondaryContainer,
                    accentBackground =
                        MaterialTheme.colorScheme.secondaryContainer,
                    onClick = {
                        remote = true
                    }
                )

                error?.let {
                    Text(
                        text = it,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }

                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

@Composable
private fun BattleModeCard(
    symbol: String,
    title: String,
    description: String,
    action: String,
    accent: Color,
    accentBackground: Color,
    onClick: () -> Unit
) {
    OutlinedCard(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.outlinedCardColors(
            containerColor = MaterialTheme.colorScheme.surface
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Surface(
                    modifier = Modifier.size(60.dp),
                    shape = RoundedCornerShape(14.dp),
                    color = accentBackground
                ) {
                    Box(
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = symbol,
                            fontSize = 30.sp,
                            color = accent
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleLarge
                    )

                    Text(
                        text = description,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant
            )

            Text(
                text = action,
                style = MaterialTheme.typography.labelLarge,
                color = accent
            )
        }
    }
}

private fun battleQuestions(
    kanji: List<Kanji>,
    grade: Int
): List<Pair<BattleQuestionKind, QuizQuestion>> {

    val forward = QuizGenerator.generate(
        QuizConfig(
            Mode.KANJI,
            QuestionType.CHAR_TO_MEANING,
            grade
        ),
        emptyList(),
        kanji
    )

    val reverse = QuizGenerator.generate(
        QuizConfig(
            Mode.KANJI,
            QuestionType.MEANING_TO_CHAR,
            grade
        ),
        emptyList(),
        kanji
    )

    return (
            forward.take(5).map {
                BattleQuestionKind.KANJI to it
            } +
                    reverse.take(5).map {
                        BattleQuestionKind.WORD to it
                    }
            ).shuffled()
}