package fr.enssat.kanaquiz.fsakho_damal

import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.enssat.kanaquiz.fsakho_damal.ui.theme.KanaQuizTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            KanaQuizTheme {
                KanaQuizScreen()
            }
        }
    }
}

private class Characters(
    val hiragana: List<Kana>,
    val katakana: List<Kana>,
    val kanji: List<Kanji>
) {
    fun size(mode: Mode): Int = when (mode) {
        Mode.HIRAGANA -> hiragana.size
        Mode.KATAKANA -> katakana.size
        Mode.KANJI -> kanji.size
    }
}

private fun loadCharacters(context: Context): Characters {
    val kana = loadJsonFromRaw(context, R.raw.kana_data)

    return Characters(
        hiragana = parseKana(kana, "hiragana"),
        katakana = parseKana(kana, "katakana"),
        kanji = parseKanji(
            loadJsonFromRaw(context, R.raw.kanji_jouyou)
        )
    )
}

private val japanese = LocaleList("ja")

@Composable
fun KanaQuizScreen() {

    val context = LocalContext.current

    val database = remember {
        QuizDatabase.getDatabase(context)
    }

    val quizResultDao = remember(database) {
        database.quizResultDao()
    }

    val characters by produceState<Characters?>(null) {
        value = withContext(Dispatchers.Default) {
            loadCharacters(context)
        }
    }

    val tts = remember { TtsHelper(context) }

    DisposableEffect(Unit) {
        onDispose {
            tts.close()
        }
    }

    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val ttsError = stringResource(R.string.tts_unavailable)

    var mode by rememberSaveable {
        mutableStateOf(Mode.HIRAGANA)
    }

    var showQuizConfig by rememberSaveable {
        mutableStateOf(false)
    }

    var session by rememberSaveable { mutableStateOf<QuizSession?>(null) }
    var showBattle by rememberSaveable { mutableStateOf(false) }
    var showProgress by rememberSaveable { mutableStateOf(false) }
    var quizError by remember { mutableStateOf<String?>(null) }
    val historyFlow = remember(quizResultDao) { quizResultDao.observeHistory() }
    val history by historyFlow.collectAsState(initial = null)
    val statistics = remember(history) { history?.let(QuizStatistics::from) }

    var positions by rememberSaveable {
        mutableStateOf(IntArray(Mode.entries.size))
    }

    if (showBattle) {
        val data = characters
        if (data == null) {
            BackHandler { showBattle = false }
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else {
            BattleScreen(data.kanji, statistics?.grade ?: 1, onBack = { showBattle = false })
        }
        return
    }

    if (showProgress) {
        BackHandler { showProgress = false }
        ProgressScreen(statistics, onBack = { showProgress = false })
        return
    }

    val activeSession = session
    if (activeSession != null) {
        Scaffold(snackbarHost = { SnackbarHost(snackbar) }) { padding ->
            Box(Modifier.padding(padding)) {
                QuizScreen(
                    questions = activeSession.questions,
                    config = activeSession.config,
                    onSpeak = { text ->
                        if (!tts.speak(text)) {
                            scope.launch { snackbar.showSnackbar(ttsError) }
                        }
                    },
                    onSaveResult = { score, total ->
                        val config = activeSession.config
                        quizResultDao.insert(
                            QuizResult(
                                mode = config.mode.name,
                                questionType = config.questionType.name,
                                grade = config.grade,
                                score = score,
                                totalQuestions = total,
                                completedAt = System.currentTimeMillis(),
                                sessionId = activeSession.id
                            )
                        )
                    },
                    onFinish = {
                        session = null
                        showQuizConfig = false
                    }
                )
            }
        }
        return
    }

    // Affichage de la configuration du quiz
    if (showQuizConfig) {
        BackHandler { showQuizConfig = false }
        val data = characters

        if (data == null) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
        } else {
            Scaffold { padding ->
                Box(Modifier.padding(padding)) {
                    QuizConfigScreen(
                        maxKanjiGrade = remember(data) { data.kanji.mapNotNull { it.grade }.maxOrNull() ?: 1 },
                        onStart = { config ->
                            val kanaList = when (config.mode) {
                                Mode.HIRAGANA -> data.hiragana
                                Mode.KATAKANA -> data.katakana
                                Mode.KANJI -> emptyList()
                            }
                            try {
                                session = QuizSession(
                                    id = UUID.randomUUID().toString(),
                                    config = config,
                                    questions = QuizGenerator.generate(config, kanaList, data.kanji)
                                )
                                quizError = null
                            } catch (error: IllegalArgumentException) {
                                quizError = error.message
                            }
                        },
                        onBack = { showQuizConfig = false },
                        error = quizError
                    )
                }
            }
        }
        return
    }
    // Écran principal
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        snackbarHost = {
            SnackbarHost(snackbar)
        }
    ) { innerPadding ->

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {

            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("かなクイズ", color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.labelLarge)
                    Text("KanaQuiz", style = MaterialTheme.typography.headlineLarge)
                    Text("Un caractère à la fois.", style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Surface(shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer) {
                    TextButton(onClick = { showProgress = true }) {
                        Text(statistics?.let { "Grade ${it.grade}" } ?: "Progression",
                            color = MaterialTheme.colorScheme.onSecondaryContainer)
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Button(onClick = { quizError = null; showQuizConfig = true },
                    modifier = Modifier.weight(1f).height(48.dp)) { Text("Faire un quiz") }
                OutlinedButton(onClick = { showBattle = true },
                    modifier = Modifier.weight(1f).height(48.dp)) { Text("Battle") }
            }

            // Onglets Hiragana, Katakana et Kanji
            PrimaryTabRow(
                selectedTabIndex = mode.ordinal
            ) {
                Mode.entries.forEach { m ->
                    Tab(
                        selected = m == mode,
                        onClick = {
                            mode = m
                        },
                        text = {
                            Text(stringResource(m.label()))
                        }
                    )
                }
            }

            val data = characters

            if (data == null) {

                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
                }

            } else {

                val size = data.size(mode)
                val position = positions[mode.ordinal]

                val moveBy = { delta: Int ->
                    positions = positions.copyOf().also {
                        it[mode.ordinal] =
                            (position + delta + size) % size
                    }
                }

                val char = when (mode) {
                    Mode.HIRAGANA -> data.hiragana[position].char
                    Mode.KATAKANA -> data.katakana[position].char
                    Mode.KANJI -> data.kanji[position].char
                }

                // Affichage du caractère
                OutlinedCard(
                    modifier = Modifier.weight(1f).fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                    shape = RoundedCornerShape(24.dp)
                ) {
                    Column(
                        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(stringResource(mode.label()).uppercase(),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary)
                        when (mode) {
                            Mode.HIRAGANA -> KanaCard(data.hiragana[position])
                            Mode.KATAKANA -> KanaCard(data.katakana[position])
                            Mode.KANJI -> KanjiCard(data.kanji[position])
                        }
                    }
                }

                // Position du caractère
                Text(
                    text = stringResource(
                        R.string.position,
                        position + 1,
                        size
                    ),
                    style = MaterialTheme.typography.labelLarge,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )

                LinearProgressIndicator(
                    progress = { (position + 1).toFloat() / size.coerceAtLeast(1) },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp)
                )

                // Boutons de navigation et prononciation
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {

                    // Caractère précédent
                    OutlinedIconButton(
                        onClick = {
                            moveBy(-1)
                        }
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(
                                R.string.previous
                            )
                        )
                    }

                    // Prononciation
                    FilledIconButton(
                        modifier = Modifier.size(60.dp),
                        onClick = {
                            if (!tts.speak(char)) {
                                scope.launch {
                                    snackbar.showSnackbar(ttsError)
                                }
                            }
                        }
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.VolumeUp,
                            contentDescription = stringResource(
                                R.string.speak
                            )
                        )
                    }

                    // Caractère suivant
                    OutlinedIconButton(
                        onClick = {
                            moveBy(1)
                        }
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = stringResource(
                                R.string.next
                            )
                        )
                    }
                }

                // Crédits
                Text(
                    text = stringResource(R.string.credits),
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp)
                )
            }
        }
    }
}

private fun Mode.label(): Int = when (this) {
    Mode.HIRAGANA -> R.string.mode_hiragana
    Mode.KATAKANA -> R.string.mode_katakana
    Mode.KANJI -> R.string.mode_kanji
}

@Composable
private fun BigCharacter(char: String) {
    Text(
        text = char,
        style = TextStyle(
            fontSize = 120.sp,
            lineHeight = 140.sp,
            localeList = japanese
        ),
        textAlign = TextAlign.Center
    )
}

@Composable
private fun KanaCard(kana: Kana) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        BigCharacter(kana.char)

        Text(
            text = kana.romaji,
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.primary
        )
    }
}

@Composable
private fun KanjiCard(kanji: Kanji) {

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {

        BigCharacter(kanji.char)

        Text(
            text = kanji.meanings.joinToString(", "),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center
        )

        val readingStyle =
            MaterialTheme.typography.bodyLarge.copy(
                localeList = japanese
            )

        if (kanji.readingsOn.isNotEmpty()) {
            Text(
                text = stringResource(
                    R.string.readings_on,
                    kanji.readingsOn.joinToString("、")
                ),
                style = readingStyle,
                textAlign = TextAlign.Center
            )
        }

        if (kanji.readingsKun.isNotEmpty()) {
            Text(
                text = stringResource(
                    R.string.readings_kun,
                    kanji.readingsKun.joinToString("、")
                ),
                style = readingStyle,
                textAlign = TextAlign.Center
            )
        }

        kanji.grade?.let {
            Text(
                text = stringResource(R.string.grade, it),
                style = MaterialTheme.typography.labelLarge
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
fun KanaCardPreview() {
    KanaQuizTheme {
        KanaCard(
            Kana("あ", "a")
        )
    }
}

@Preview(showBackground = true)
@Composable
fun KanjiCardPreview() {
    KanaQuizTheme {
        KanjiCard(
            Kanji(
                "一",
                listOf("One"),
                listOf("いち", "いつ"),
                listOf("ひと", "ひとつ"),
                1
            )
        )
    }

}