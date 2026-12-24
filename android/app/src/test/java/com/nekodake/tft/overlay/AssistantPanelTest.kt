package com.nekodake.tft.overlay

import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w640dp-h360dp-land")
class AssistantPanelTest {
    @get:Rule val ui = createComposeRule()

    @Test fun rememberTeamAcrossTabsAndFold() {
        ui.setContent {
            var state by remember { mutableStateOf(PanelState()) }
            var alpha by remember { mutableFloatStateOf(1f) }
            AssistantPanel(state, OverlayTargets(emptyList(), emptySet(), null), alpha,
                { state = it }, { alpha = it }, {}, {}, {}, false, {}) { page ->
                if (page == OverlayPage.LIBRARY) {
                    var selected by rememberSaveable { mutableStateOf("A") }
                    Button({ selected = "B" }) { Text("详情 $selected") }
                } else Text(page.name)
            }
        }
        ui.onNodeWithText("TFT").performClick()
        ui.onNodeWithContentDescription("透明度 100%").performClick()
        ui.onNodeWithContentDescription("透明度 85%").assertExists()
        ui.onNodeWithText("阵容").performClick()
        ui.onNodeWithText("详情 A").performClick()
        ui.onNodeWithContentDescription("固定详情").performClick()
        ui.onNodeWithText("机制").performClick()
        ui.onNodeWithText("SEASON").assertIsDisplayed()
        ui.onNodeWithText("纠偏").performClick()
        ui.onNodeWithText("CORRECT").assertIsDisplayed()
        ui.onNodeWithContentDescription("收起").performClick()
        ui.onNodeWithText("TFT").performClick()
        ui.onNodeWithText("详情 B").assertIsDisplayed()
        ui.onNodeWithContentDescription("取消固定").assertExists()
    }
}
