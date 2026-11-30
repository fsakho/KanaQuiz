package fr.enssat.kanaquiz.fsakho_damal

import android.app.Activity
import android.database.sqlite.SQLiteDatabase
import android.os.Build
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import fr.enssat.kanaquiz.fsakho_damal.ui.theme.KanaQuizTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class QuizProgressTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var database: QuizDatabase

    @Before
    fun openDatabase() {
        database = Room.inMemoryDatabaseBuilder(context, QuizDatabase::class.java).build()
    }

    @After
    fun closeDatabase() {
        database.close()
    }

    @Test
    fun fakeResultsAreExcludedAndOnlyFakeRowsAreDeleted() = runBlocking {
        val dao = database.quizResultDao()
        dao.insert(result("real-1", timestamp = 1))
        dao.insert(result("fake", timestamp = 2).copy(isFake = true, score = 0))
        dao.insert(result("real-2", timestamp = 3))
        dao.insert(result("real-2", timestamp = 4).copy(score = 0))

        val before = dao.observeHistory().first()
        val stats = QuizStatistics.from(before)
        assertEquals(listOf("real-1", "real-2"), before.map { it.sessionId })
        assertEquals(listOf(2, 3), stats.gradeHistory)
        assertEquals(100, stats.averagePercent)
        assertEquals(1, dao.deleteFakeResults())
        assertEquals(0, dao.deleteFakeResults())
        assertEquals(before, dao.observeHistory().first())
    }

    @Test
    fun chartShowsGradeEvolutionFromRoomHistory() {
        val stats = runBlocking {
            val dao = database.quizResultDao()
            dao.insert(result("real-1", timestamp = 1))
            dao.insert(result("real-2", timestamp = 2).copy(mode = Mode.KATAKANA.name))
            dao.insert(result("fake", timestamp = 3).copy(isFake = true))
            QuizStatistics.from(dao.observeHistory().first())
        }
        compose.activityRule.scenario.onActivity { it.showTestWindow() }
        compose.setContent { ProgressScreen(stats, onBack = {}) }
        compose.onNodeWithText("Grade actuel · 3").assertIsDisplayed()
        compose.onNodeWithText("Quiz terminés · 2").assertIsDisplayed()
        compose.onNodeWithContentDescription(
            "Évolution sur 2 quiz, départ au grade 1, grade actuel 3"
        ).assertIsDisplayed()
    }

    @Test
    fun tp1StillBrowsesAllThreeCharacterSets() {
        compose.activityRule.scenario.onActivity { it.showTestWindow() }
        compose.setContent { KanaQuizTheme { KanaQuizScreen() } }

        val firstKana = compose.onNodeWithText("1 / 104")
        compose.waitUntil(5_000) { firstKana.isDisplayed() }
        compose.onNodeWithContentDescription(context.getString(R.string.next)).performClick()
        compose.onNodeWithText("2 / 104").assertIsDisplayed()

        compose.onNodeWithText(context.getString(R.string.mode_katakana)).performClick()
        firstKana.assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.mode_kanji)).performClick()
        compose.onNodeWithText("1 / 2136").assertIsDisplayed()
        compose.onNodeWithContentDescription(context.getString(R.string.speak)).assertIsDisplayed()

        compose.onNodeWithText(context.getString(R.string.mode_hiragana)).performClick()
        compose.onNodeWithContentDescription(context.getString(R.string.previous)).performClick()
        firstKana.assertIsDisplayed()
    }

    @Test
    fun migrationPreservesLegacyResultWithoutInventingItsDate(): Unit = runBlocking {
        val name = "quiz-migration-${UUID.randomUUID()}"
        try {
            val file = context.getDatabasePath(name)
            file.parentFile?.mkdirs()
            SQLiteDatabase.openOrCreateDatabase(file, null).use { legacy ->
                legacy.execSQL(
                    "CREATE TABLE QuizResult (mode TEXT NOT NULL, questionType TEXT NOT NULL, " +
                        "grade INTEGER NOT NULL, score INTEGER NOT NULL, totalQuestions INTEGER NOT NULL, " +
                        "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL)"
                )
                legacy.execSQL("INSERT INTO QuizResult VALUES ('KANJI', 'CHAR_TO_READING', 7, 8, 10, 42)")
                legacy.version = 1
            }

            val migrated = Room.databaseBuilder(context, QuizDatabase::class.java, name)
                .addMigrations(QuizDatabase.migration1To2)
                .build()
            try {
                val dao = migrated.quizResultDao()
                val legacy = dao.observeHistory().first().single()
                assertEquals(42L, legacy.id)
                assertEquals(8, legacy.score)
                assertNull(legacy.completedAt)
                assertEquals(0, dao.deleteFakeResults())
                dao.insert(result("new", timestamp = 1))
                assertEquals(2, dao.observeHistory().first().size)
            } finally {
                migrated.close()
            }
        } finally {
            context.deleteDatabase(name)
        }
    }

    private fun Activity.showTestWindow() {
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
                    WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
            )
        }
    }

    private fun result(session: String, timestamp: Long) = QuizResult(
        mode = Mode.HIRAGANA.name,
        questionType = QuestionType.CHAR_TO_ROMAJI.name,
        grade = 1,
        score = 10,
        totalQuestions = 10,
        completedAt = timestamp,
        sessionId = session
    )
}
