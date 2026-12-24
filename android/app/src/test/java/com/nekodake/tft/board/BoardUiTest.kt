package com.nekodake.tft.board

import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.nekodake.tft.BoardSlot
import com.nekodake.tft.data.Catalog
import com.nekodake.tft.data.Champion
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w640dp-h480dp-land")
class BoardUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun placeThenSwap() {
        val catalog = Catalog("test", 19, "19", "", champions = listOf(
            Champion("DA_Zoe19", "佐伊", cost = 1), Champion("DA_Taric19", "塔里克", cost = 1)))
        val cells = mutableStateOf(List(28) { if (it == 1) BoardSlot("DA_Taric19") else null })
        compose.setContent {
            MaterialTheme { BoardEditor(catalog, cells.value, { cells.value = it }, Modifier.width(420.dp)) }
        }
        val grid = compose.onNodeWithTag("board-grid")
        grid.performTouchInput { click(Offset(width / 15f, height / 6.5f)) }
        compose.onNodeWithText("1费 · 佐伊").performClick()
        compose.onNodeWithText("确定").performClick()
        compose.runOnIdle { assertEquals("DA_Zoe19", cells.value[0]?.unitId) }
        grid.performTouchInput {
            down(Offset(width / 15f, height / 6.5f))
            advanceEventTime(800)
            moveTo(Offset(width / 5f, height / 6.5f))
            up()
        }
        compose.runOnIdle {
            assertEquals("DA_Taric19", cells.value[0]?.unitId)
            assertEquals("DA_Zoe19", cells.value[1]?.unitId)
        }
    }
}
