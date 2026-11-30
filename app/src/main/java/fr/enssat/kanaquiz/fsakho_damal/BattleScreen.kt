package fr.enssat.kanaquiz.fsakho_damal

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
internal fun BattleScreen(kanji: List<Kanji>, playerGrade: Int, onBack: () -> Unit) {
    var local by rememberSaveable { mutableStateOf<BattleEngine?>(null) }
    var remote by rememberSaveable { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun back() {
        when {
            local != null -> local = null
            remote -> remote = false
            else -> onBack()
        }
    }

    BackHandler { back() }
    val game = local
    val maximumGrade = remember(kanji) { kanji.mapNotNull(Kanji::grade).maxOrNull() ?: 1 }
    when {
        game != null -> LocalBattleScreen(game, onExit = ::back)
        remote -> RemoteBattleScreen(
            // The teacher's specification does not provide the server API.
            service = null,
            playerGrade = playerGrade,
            maximumGrade = maximumGrade,
            questionFactory = { grade -> battleQuestions(kanji, grade) },
            onBack = ::back
        )
        else -> Scaffold { padding ->
            Column(
                Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                TextButton(onClick = ::back) { Text("Retour") }
                Text("Battle", style = MaterialTheme.typography.headlineMedium)
                Text("Deux joueurs sur le même téléphone")
                Button(
                    onClick = {
                        try {
                            local = BattleEngine(battleQuestions(kanji, 1).map { it.second })
                            error = null
                        } catch (_: IllegalArgumentException) {
                            error = "Impossible de générer les questions de la Battle."
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Battle locale") }
                Button(onClick = { remote = true }, modifier = Modifier.fillMaxWidth()) {
                    Text("Battle distante")
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        }
    }
}

private fun battleQuestions(kanji: List<Kanji>, grade: Int): List<Pair<BattleQuestionKind, QuizQuestion>> {
    val forward = QuizGenerator.generate(QuizConfig(Mode.KANJI, QuestionType.CHAR_TO_MEANING, grade), emptyList(), kanji)
    val reverse = QuizGenerator.generate(QuizConfig(Mode.KANJI, QuestionType.MEANING_TO_CHAR, grade), emptyList(), kanji)
    return (forward.take(5).map { BattleQuestionKind.KANJI to it } +
        reverse.take(5).map { BattleQuestionKind.WORD to it }).shuffled()
}
