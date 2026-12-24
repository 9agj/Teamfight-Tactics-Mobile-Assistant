package com.nekodake.tft

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = TftApplication::class)
class WorkbenchTest {
    @Test fun rejectedCaptureKeepsOfflineManualWorkflowAvailable() {
        val app = ApplicationProvider.getApplicationContext<TftApplication>()
        val store = app.store
        store.setGold(18)
        store.setCaptureActive(true)
        store.setOverlayEnabled(true)
        store.setLockedTeam("custom:test")
        store.observe(store.snapshot.value.revision, MatchObservation(gold = 99, phase = "4-2"))
        assertEquals(18, store.snapshot.value.gold)
        store.resumeRecognition()
        store.observe(store.snapshot.value.revision, MatchObservation(gold = 21))
        assertEquals(21, store.snapshot.value.gold)
        store.resetMatch()
        assertEquals(0, store.snapshot.value.gold)
        assertTrue(store.snapshot.value.captureActive)
        assertTrue(store.snapshot.value.overlayEnabled)
        assertTrue(store.snapshot.value.customTeams.isEmpty() || store.snapshot.value.customTeams.none { it.id == "custom:test" })
    }
}
