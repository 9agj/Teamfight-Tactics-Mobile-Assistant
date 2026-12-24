package com.nekodake.tft.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CaptureTest {
    private val gate = CaptureGate()

    @Test fun deniedOrMissingDataDoesNotStart() {
        assertFalse(granted(false, true))
        assertFalse(granted(true, false))
        assertTrue(granted(true, true))
        assertNull(gate.take(1000, "2-1", 1))
    }

    @Test fun revoke() {
        gate.start()
        val frame = requireNotNull(gate.take(1000, "2-1", 1))
        gate.stop()
        val manual = 42
        var state = manual
        if (gate.accept(frame, 1)) state = 13
        assertFalse(gate.active)
        assertEquals(manual, state)
        gate.start()
        assertFalse(gate.accept(frame, 1))
    }

    @Test fun correctionOrNewMatchDropsLateResult() {
        gate.start()
        val frame = requireNotNull(gate.take(1000, "2-1", 1))
        assertTrue(gate.accept(frame, 1))
        assertFalse(gate.accept(frame, 2))
    }

    @Test fun overlayInvalidatesEvenIfClosedBeforeRecognitionEnds() {
        gate.start()
        val frame = requireNotNull(gate.take(1000, "2-1", 1))
        gate.blocked(true, 1100)
        gate.request()
        assertNull(gate.take(4000, "2-1", 1))
        gate.blocked(false, 4100)
        assertFalse(gate.accept(frame, 1))
        assertNull(gate.take(4110, "2-1", 1))
        requireNotNull(gate.take(5000, "2-1", 1))
    }

    @Test fun manualRefreshBypassesStageThrottle() {
        gate.start()
        requireNotNull(gate.take(1000, "1-1", 0))
        assertNull(gate.take(1100, "1-1", 0))
        gate.request()
        requireNotNull(gate.take(1200, "1-1", 0))
        assertEquals(3000L, intervalMs("1-1"))
        assertEquals(5000L, intervalMs("4-2"))
        assertEquals(6500L, intervalMs("未开始", empty = 3))
        assertEquals(750L, intervalMs("2-1", choices = 2))
        assertEquals(1200L, intervalMs("2-1", choices = 3))
    }

    @Test fun sameRoundSuddenBoardChangeRequiresConfirmation() {
        gate.start()
        val mine = Board("2-1", setOf("a", "b"), emptySet())
        val other = mine.copy(traits = setOf("c", "d"))
        assertTrue(gate.observe(0, mine, false, 0))
        assertFalse(gate.observe(5000, other, false, 0))
        assertTrue(gate.observe(10000, other, false, 0))
        assertTrue(gate.observe(15000, mine.copy(phase = "2-2"), false, 0))
    }
}
