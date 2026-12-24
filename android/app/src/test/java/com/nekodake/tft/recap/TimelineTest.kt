package com.nekodake.tft.recap

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TimelineTest {
    @Test
    fun appendDeduplicatesSameObservationAndSortsChronologically() {
        val timeline = Timeline()
        val early = TimelineEvent("2026-12-24T10:00:00Z", "2-1", 4, 20, "comp-a", emptyList())
        val late = TimelineEvent("2026-12-24T10:02:00Z", "2-2", 5, 26, "comp-a", listOf("econ"))

        timeline.append(late)
        timeline.append(early)
        timeline.append(early)

        assertEquals(listOf("2-1", "2-2"), timeline.events().map { it.stage })
        assertEquals(2, timeline.events().size)
    }

    @Test
    fun exportAndRestorePreserveDecisionTimeline() {
        val source = Timeline().apply {
            append(TimelineEvent("2026-12-24T10:00:00Z", "1-4", 3, 8, null, listOf("combat")))
        }

        val restored = Timeline.restore(source.encode())

        assertEquals(source.events(), restored.events())
        assertTrue(restored.encode().isNotBlank())
    }
}
