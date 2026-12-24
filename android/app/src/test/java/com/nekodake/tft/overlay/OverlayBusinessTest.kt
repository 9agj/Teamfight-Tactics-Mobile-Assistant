package com.nekodake.tft.overlay

import com.nekodake.tft.*
import com.nekodake.tft.data.Catalog
import com.nekodake.tft.data.Composition
import com.nekodake.tft.decision.MatchAdvisor
import org.junit.Assert.*
import org.junit.Test

class OverlayBusinessTest {
    @Test fun lockedCatalogTeamUsesAdvisorSlotLimitNotCompIds() {
        val catalog = Catalog("test", 19, "test", "test", comps = listOf(
            Composition("expert", "攻略阵", champions = listOf("A"))))
        val state = MatchSnapshot(phase = "4-1", lockedTeamId = "expert", recommendedPool = setOf("expert"),
            board = listOf(BoardSlot("A")), bench = listOf("A"), shop = listOf("expert", null, "A", null, "A"))
        val result = MatchAdvisor(catalog).evaluate(state)
        val target = overlayTargets(state, catalog, result)
        assertEquals("攻略阵", target.lockedName)
        assertEquals(listOf(2), target.markedSlots(5))
        assertTrue(overlayTargets(state.copy(reminders = false), catalog, result).markedSlots(5).isEmpty())
    }
}
