package fr.enssat.kanaquiz.fsakho_damal

import android.os.Build
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import fr.enssat.kanaquiz.fsakho_damal.ui.theme.KanaQuizTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LocalBattleTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun localBattlePlaysAllTenRoundsWithoutRecordingAResult() {
        compose.activityRule.scenario.onActivity { activity ->
            if (Build.VERSION.SDK_INT >= 27) {
                activity.setShowWhenLocked(true)
                activity.setTurnScreenOn(true)
                activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            } else {
                @Suppress("DEPRECATION")
                activity.window.addFlags(
                    WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                        WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
                        WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
                )
            }
        }

        val dao = QuizDatabase.getDatabase(compose.activity).quizResultDao()
        val before = runBlocking { dao.observeHistory().first() }
        compose.setContent { KanaQuizTheme { KanaQuizScreen() } }
        compose.onNodeWithText("Battle").performClick()
        val local = compose.onNodeWithText("Battle locale")
        compose.waitUntil(5_000) { local.isDisplayed() }
        local.performClick()

        for (number in 1..10) {
            val round = compose.onAllNodesWithText("Question $number/10")
            compose.waitUntil(5_000) { round.fetchSemanticsNodes().size == 2 }
            for (player in listOf("HOST", "CLIENT")) {
                compose.onNode(
                    hasTestTag("battle-answer-0") and hasAnyAncestor(hasTestTag("battle-$player"))
                ).performScrollTo().performClick()
            }
            compose.mainClock.advanceTimeBy(BattleProtocolRules.correctionMs + 100)
        }

        val draws = compose.onAllNodesWithText("Égalité")
        compose.waitUntil(5_000) { draws.fetchSemanticsNodes().size == 2 }
        draws[1].assertIsDisplayed()
        compose.onAllNodesWithText("Quitter")[1].performClick()
        compose.onNodeWithText("Battle locale").assertIsDisplayed()
        assertEquals(before, runBlocking { dao.observeHistory().first() })
    }
}
