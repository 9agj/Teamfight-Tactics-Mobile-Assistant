package com.nekodake.tft.capture

import com.nekodake.tft.Evidence
import com.nekodake.tft.vision.MobileLayout
import com.nekodake.tft.vision.Reading
import com.nekodake.tft.vision.ScanResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ScanBridgeTest {
    private val a = Reading("a", .94f, "icon")
    private val b = Reading("b", .91f, "ocr")

    @Test fun unknownDoesNotBecomeEmptyOrShiftFollowingSlot() {
        val result = ScanResult(MobileLayout(true), shop = listOf(a, Reading(null, 0f, "occluded"),
            Reading(null, .95f, "empty-template"), b))
        val observation = result.toObservation()
        assertEquals(listOf("a", null, null, "b", null), observation.shop)
        assertEquals(setOf(1, 4), observation.unknownSlots)
        assertEquals(.91f, observation.evidence.getValue("shop").confidence, .001f)
    }

    @Test fun anvilOnlyIsNotAnAugmentOrInventory() {
        val result = ScanResult(MobileLayout(false), anvilSlots = listOf(a, null, b))
        val observation = result.toObservation()
        assertEquals(listOf("a", null, "b"), observation.anvilSlots)
        assertNull(observation.items)
        assertNull(observation.choices)
    }

    @Test fun keepQuantitiesAndEvidenceWithoutInventingMissingValues() {
        val result = ScanResult(MobileLayout(false), gold = Reading(0, .81f, "ocr"), parts = listOf(a, a),
            emblems = listOf(b, b), augmentSlots = listOf(a, null, b)).toObservation()
        assertEquals(0, result.gold)
        assertEquals(Evidence("ocr", .81f), result.evidence["gold"])
        assertEquals(listOf("a", "a"), result.parts)
        assertEquals(mapOf("b" to 2), result.emblems)
        assertNull(result.shop)
        assertNull(result.choices)
    }
}
