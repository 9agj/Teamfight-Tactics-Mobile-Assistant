package com.nekodake.tft

import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.nekodake.tft.OverlayContent
import com.nekodake.tft.overlay.OverlayPage
import kotlin.collections.first
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w900dp-h1100dp", application = TftApplication::class)
class WorkbenchUiTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun noPermissionsStillSearchesLocksCorrectsAndShowsRecap() {
        val app = ui.activity.application as TftApplication
        ui.waitUntil(15000) { app.catalog.value != null }
        ui.onNodeWithText("阵容").performClick()
        ui.onNodeWithText("前 15").performClick()
        ui.onNodeWithTag("library-search").performTextInput("主宰 艾希")
        ui.onNodeWithText("主宰 · 艾希").assertExists()
        ui.onNodeWithText("锁阵").performClick()
        ui.runOnIdle { assertEquals("431000", app.store.snapshot.value.lockedTeamId) }
        ui.onNodeWithText("对局").performClick()
        ui.onNodeWithText("纠偏").performClick()
        ui.onNodeWithTag("correct-阶段").performTextReplacement("3-2")
        ui.onNodeWithTag("save-阶段").performClick()
        ui.onNodeWithText("复盘").performClick()
        ui.onNodeWithText("阶段 3-2 · 等级", substring = true).assertIsDisplayed()
        ui.runOnIdle {
            val state = app.store.snapshot.value
            assertFalse(state.captureActive)
            assertFalse(state.overlayEnabled)
            assertEquals("431000", state.events.last().compId)
            assertEquals("3-2", state.events.last().stage)
        }
    }
}
