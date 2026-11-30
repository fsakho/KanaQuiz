package fr.enssat.kanaquiz.fsakho_damal

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

@Composable
internal fun LocalBattleScreen(initial: BattleEngine, onExit: () -> Unit) {
    var game by rememberSaveable { mutableStateOf(initial) }
    var timedOut by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(game.number, game.corrected) {
        when {
            game.finished || timedOut -> Unit
            game.corrected -> {
                delay(BattleProtocolRules.correctionMs)
                game = game.next()
            }
            else -> {
                delay(BattleProtocolRules.answerTimeoutMs)
                timedOut = true
            }
        }
    }

    Scaffold { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            BattlePlayer.entries.forEach { player ->
                if (player == BattlePlayer.CLIENT) HorizontalDivider()
                val modifier = Modifier.weight(1f).fillMaxWidth().testTag("battle-${player.name}")
                LocalPlayerPanel(
                    player = player,
                    game = game,
                    timedOut = timedOut,
                    modifier = if (player == BattlePlayer.HOST) modifier.rotate(180f) else modifier,
                    onAnswer = { number, answer -> game = game.submit(player, number, answer) },
                    onExit = onExit
                )
            }
        }
    }
}

@Composable
private fun LocalPlayerPanel(
    player: BattlePlayer,
    game: BattleEngine,
    timedOut: Boolean,
    modifier: Modifier,
    onAnswer: (Int, String) -> Unit,
    onExit: () -> Unit
) {
    val playerNumber = player.ordinal + 1
    Column(
        modifier.verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Joueur $playerNumber · ${game.scores[player]} pt")
            TextButton(onClick = onExit) { Text("Quitter") }
        }
        val question = game.question
        when {
            timedOut -> Text("Battle interrompue. Le délai de réponse est écoulé.")
            question == null -> BattleResult(game.scores)
            else -> {
                BattleRound(
                    enonce = question.question,
                    answers = question.choices,
                    number = game.number,
                    amount = game.amount,
                    selected = game.answers[player],
                    correct = question.correctAnswer.takeIf { game.corrected },
                    onAnswer = { onAnswer(game.number, it) }
                )
            }
        }
    }
}

@Composable
internal fun BattleRound(
    enonce: String,
    answers: List<String>,
    number: Int,
    amount: Int,
    selected: String?,
    correct: String?,
    onAnswer: (String) -> Unit
) {
    Text("Question ${number + 1}/$amount", style = MaterialTheme.typography.labelLarge)
    Text(
        enonce,
        style = MaterialTheme.typography.headlineSmall,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth()
    )
    answers.chunked(2).forEachIndexed { rowIndex, row ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            row.forEachIndexed { columnIndex, answer ->
                val color = when {
                    answer == correct -> MaterialTheme.colorScheme.primary
                    correct != null && answer == selected -> MaterialTheme.colorScheme.error
                    else -> MaterialTheme.colorScheme.onSurface
                }
                OutlinedButton(
                    onClick = { onAnswer(answer) },
                    enabled = selected == null && correct == null,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                        .testTag("battle-answer-${rowIndex * 2 + columnIndex}"),
                    colors = ButtonDefaults.outlinedButtonColors(disabledContentColor = color)
                ) {
                    Text(answer, textAlign = TextAlign.Center)
                }
            }
        }
    }
    when {
        correct != null -> Text(
            if (selected == correct) "Bonne réponse" else "Bonne réponse · $correct",
            style = MaterialTheme.typography.bodyMedium
        )
        selected != null -> Text("Réponse enregistrée · $selected", style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
internal fun BattleResult(scores: BattleScores) {
    Text(battleOutcome(scores), style = MaterialTheme.typography.headlineSmall)
    Text("Joueur 1 · ${scores.host}    Joueur 2 · ${scores.client}")
}
