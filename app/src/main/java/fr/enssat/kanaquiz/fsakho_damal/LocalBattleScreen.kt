package fr.enssat.kanaquiz.fsakho_damal

import android.os.SystemClock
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

@Composable
internal fun LocalBattleScreen(initial: BattleEngine, onExit: () -> Unit) {
    var game by rememberSaveable { mutableStateOf(initial) }
    val durationMs = (game.timerSeconds ?: 0) * 1000L
    var deadline by rememberSaveable(game.number) {
        mutableLongStateOf(SystemClock.elapsedRealtime() + durationMs)
    }
    var remainingMs by remember(game.number) { mutableLongStateOf(durationMs) }

    LaunchedEffect(game.number, game.corrected) {
        when {
            game.finished -> Unit
            game.corrected -> {
                delay(BattleProtocolRules.correctionMs)
                game = game.next()
            }
            game.timedMode -> {
                while (!game.corrected && !game.finished) {
                    remainingMs = (deadline - SystemClock.elapsedRealtime()).coerceIn(0L, durationMs)
                    if (remainingMs == 0L) {
                        game = game.expireRound()
                        break
                    }
                    delay(25L)
                }
            }
        }
    }

    Scaffold { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            BattlePlayer.entries.forEach { player ->
                if (player == BattlePlayer.CLIENT) {
                    Surface(color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.fillMaxWidth()) {
                        Text("対戦 · BATTLE", Modifier.padding(vertical = 5.dp),
                            color = MaterialTheme.colorScheme.background,
                            style = MaterialTheme.typography.labelSmall,
                            textAlign = TextAlign.Center, letterSpacing = 3.sp)
                    }
                }
                val modifier = Modifier.weight(1f).fillMaxWidth().testTag("battle-${player.name}")
                LocalPlayerPanel(
                    player, game, remainingMs, durationMs,
                    if (player == BattlePlayer.HOST) modifier.rotate(180f) else modifier,
                    onAnswer = { number, answer ->
                        if (game.timedMode) {
                            val left = (deadline - SystemClock.elapsedRealtime()).coerceIn(0L, durationMs)
                            remainingMs = left
                            game = if (left == 0L) game.expireRound()
                            else game.submitTimed(player, number, answer, left)
                        } else {
                            game = game.submit(player, number, answer)
                        }
                    }, onExit = onExit
                )
            }
        }
    }
}

@Composable
private fun LocalPlayerPanel(
    player: BattlePlayer, game: BattleEngine, remainingMs: Long, durationMs: Long,
    modifier: Modifier, onAnswer: (Int, String) -> Unit, onExit: () -> Unit
) {
    val accent = if (player == BattlePlayer.HOST) Color(0xFFB63D40) else Color(0xFF536D56)
    val scroll = rememberScrollState()
    LaunchedEffect(game.number) { scroll.scrollTo(0) }
    Column(modifier.verticalScroll(scroll).padding(horizontal = 12.dp, vertical = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Surface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp),
            color = accent, contentColor = Color.White) {
            Row(Modifier.padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically) {
                Column {
                    Text("JOUEUR ${player.ordinal + 1}", style = MaterialTheme.typography.labelSmall)
                    Text("${game.scores[player]} pts", style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold)
                }
                TextButton(onClick = onExit, colors = ButtonDefaults.textButtonColors(contentColor = Color.White)) {
                    Text("Quitter")
                }
            }
        }
        val question = game.question
        if (question == null) {
            BattleResult(game.scores)
        } else {
            if (game.timedMode) {
                val fraction = if (durationMs > 0) (remainingMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
                val timerColor = when {
                    fraction > 0.6f -> Color(0xFF718675)
                    fraction > 0.25f -> Color(0xFFD6A34D)
                    else -> Color(0xFFB63D40)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(if (game.corrected) "Correction" else "Temps restant", style = MaterialTheme.typography.labelSmall)
                    Text("${(remainingMs + 999L) / 1000L} s", color = timerColor, style = MaterialTheme.typography.labelMedium)
                }
                LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth(),
                    color = timerColor, trackColor = MaterialTheme.colorScheme.surfaceVariant)
            }
            BattleRound(question.question, question.choices, game.number, game.amount,
                game.answers[player], question.correctAnswer.takeIf { game.corrected },
                onAnswer = { onAnswer(game.number, it) })
            if (game.timedMode && game.corrected) {
                val points = game.roundPoints[player] ?: 0
                Text("+$points pts", color = if (points > 0) Color(0xFF376747) else MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
internal fun BattleRound(enonce: String, answers: List<String>, number: Int, amount: Int,
                         selected: String?, correct: String?, onAnswer: (String) -> Unit) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("QUESTION ${number + 1} / $amount", style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, letterSpacing = 1.sp)
        OutlinedCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Box(Modifier.fillMaxWidth().padding(6.dp), contentAlignment = Alignment.Center) {
                Text(enonce, fontSize = if (enonce.length <= 2) 34.sp else 22.sp, textAlign = TextAlign.Center)
            }
        }
        answers.chunked(2).forEachIndexed { rowIndex, row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEachIndexed { columnIndex, answer ->
                    val isCorrect = correct != null && answer == correct
                    val isWrong = correct != null && answer == selected && answer != correct
                    val isSelected = answer == selected
                    val background = when {
                        isCorrect -> Color(0xFFE5E9DF)
                        isWrong -> MaterialTheme.colorScheme.errorContainer
                        isSelected -> MaterialTheme.colorScheme.primaryContainer
                        else -> MaterialTheme.colorScheme.surface
                    }
                    val foreground = when {
                        isCorrect -> Color(0xFF376747)
                        isWrong -> MaterialTheme.colorScheme.onErrorContainer
                        isSelected -> MaterialTheme.colorScheme.onPrimaryContainer
                        else -> MaterialTheme.colorScheme.onSurface
                    }
                    OutlinedButton(onClick = { onAnswer(answer) }, enabled = selected == null && correct == null,
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("battle-answer-${rowIndex * 2 + columnIndex}"),
                        shape = RoundedCornerShape(10.dp), border = BorderStroke(1.dp, when {
                            isCorrect -> Color(0xFF718675)
                            isWrong -> MaterialTheme.colorScheme.error
                            isSelected -> MaterialTheme.colorScheme.primary
                            else -> MaterialTheme.colorScheme.outline
                        }), colors = ButtonDefaults.outlinedButtonColors(containerColor = background,
                            contentColor = foreground, disabledContainerColor = background, disabledContentColor = foreground),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)) {
                        Text(answer, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
        when {
            correct != null -> Text(when {
                selected == correct -> "✓ Bonne réponse"
                selected == "" -> "Temps écoulé · $correct"
                else -> "Bonne réponse · $correct"
            }, color = if (selected == correct) Color(0xFF376747) else MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
            selected != null -> Text("✓ Réponse enregistrée · $selected", color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
        }
    }
}

@Composable
internal fun BattleResult(scores: BattleScores) {
    OutlinedCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.fillMaxWidth().padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("結果 · RÉSULTATS", style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary, letterSpacing = 2.sp)
            Text(battleOutcome(scores), style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BattleScoreCard("Joueur 1", scores.host.toString(), Color(0xFFB63D40), Color(0xFFF5DDDA), Modifier.weight(1f))
                BattleScoreCard("Joueur 2", scores.client.toString(), Color(0xFF376747), Color(0xFFE5E9DF), Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun BattleScoreCard(title: String, score: String, accent: Color, background: Color, modifier: Modifier) {
    Surface(modifier = modifier, color = background, contentColor = accent, shape = RoundedCornerShape(12.dp)) {
        Column(Modifier.padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(score, fontSize = 28.sp, fontWeight = FontWeight.Bold)
            Text(title, style = MaterialTheme.typography.labelMedium)
        }
    }
}