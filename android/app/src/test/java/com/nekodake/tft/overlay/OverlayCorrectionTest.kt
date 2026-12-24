package com.nekodake.tft.overlay

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.nekodake.tft.MatchObservation
import com.nekodake.tft.OverlayContent
import com.nekodake.tft.TftApplication
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = TftApplication::class)
class OverlayCorrectionTest {
    @get:Rule val ui = createComposeRule()

    @Test fun editAndResumeRecognition() {
        val store = (RuntimeEnvironment.getApplication() as TftApplication).store
        ui.setContent { OverlayContent(OverlayPage.CORRECT) }
        ui.onNodeWithTag("correct-阶段").performTextReplacement("3-2")
        ui.onNodeWithTag("save-阶段").performClick()
        ui.runOnIdle {
            store.observe(store.snapshot.value.revision, MatchObservation(phase = "3-3"))
            assertEquals("3-2", store.snapshot.value.phase)
        }
        ui.onNodeWithText("恢复自动识别", substring = true).performScrollTo().performClick()
        ui.runOnIdle {
            store.observe(store.snapshot.value.revision, MatchObservation(phase = "3-3"))
            assertEquals("3-3", store.snapshot.value.phase)
        }
    }
}
