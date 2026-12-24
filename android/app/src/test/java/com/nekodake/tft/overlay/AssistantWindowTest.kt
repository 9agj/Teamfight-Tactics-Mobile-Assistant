package com.nekodake.tft.overlay

import org.junit.Assert.*
import org.junit.Test

class AssistantWindowTest {
    @Test fun dragSnapsIntoGapAndClampsAfterRotation() {
        val bounds = BoxPx(10, 20, 990, 480)
        val avoid = listOf(BoxPx(0, 0, 1000, 150), BoxPx(0, 150, 200, 500), BoxPx(800, 0, 1000, 500))
        assertEquals(BoxPx(200, 150, 300, 200), dock(bounds, 100, 50, -100, 0, avoid))
        assertEquals(BoxPx(700, 430, 800, 480), dock(bounds, 100, 50, 3000, 700, avoid))
        assertNull(dock(bounds, 100, 50, 0, 0, listOf(bounds)))
    }

    @Test fun emptyShopSlotDoesNotShiftHighlights() {
        val targets = OverlayTargets(listOf("A", null, "B", null, "B"), setOf("B"), null)
        assertEquals(listOf(2, 4), targets.markedSlots(5))
        assertTrue(targets.markedSlots(0).isEmpty())
        assertTrue(targets.copy(enabled = false).markedSlots(5).isEmpty())
        assertTrue(targets.copy(shop = listOf("B")).markedSlots(5).isEmpty())
    }

    @Test fun pinnedDetailsSurviveCorrectionAndCollapse() {
        val details = PanelState().toggle().navigate(OverlayPage.LIBRARY).pin()
        val folded = details.navigate(OverlayPage.CORRECT).toggle()
        assertFalse(folded.expanded)
        assertEquals(OverlayPage.LIBRARY, folded.toggle().page)
        assertEquals(OverlayPage.MATCH, folded.toggle().pin().toggle().toggle().page)
    }
}
