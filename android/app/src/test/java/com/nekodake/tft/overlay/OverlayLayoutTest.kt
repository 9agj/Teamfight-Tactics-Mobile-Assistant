package com.nekodake.tft.overlay

import com.nekodake.tft.vision.Calibration
import com.nekodake.tft.vision.MobileLayout
import com.nekodake.tft.vision.Region
import kotlin.math.ceil
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class OverlayLayoutTest {
    @Test fun chooseLeastOverlapIfNoClearPlacementExists() {
        val safe = BoxPx(0, 0, 480, 240)
        val blocked = listOf(BoxPx(0, 0, 480, 100), BoxPx(0, 100, 200, 240))
        val best = requireNotNull(expandedDock(safe, 0, 0, blocked, 1f))
        assertEquals(300, best.width)
        assertEquals(164, best.height)
        assertEquals(480, best.right)
        assertEquals(240, best.bottom)
    }

    @Test fun avoidEveryProtectedControlInBothStates() {
        for (open in listOf(true, false)) for (width in listOf(1920, 2608)) {
            val height = 1200
            val calibration = Calibration(Region(.04f, .02f, .96f, .98f))
            val layout = MobileLayout(open, calibration)
            val avoid = layout.avoid.map { region ->
                BoxPx((region.left * width).toInt(), (region.top * height).toInt(),
                    ceil(region.right * width).toInt(), ceil(region.bottom * height).toInt())
            }
            val expanded = requireNotNull(expandedDock(BoxPx(0, 0, width, height), 0, 0, avoid, 2.5f))
            assertFalse(avoid.any(expanded::overlaps))

            for (control in avoid) {
                val box = requireNotNull(dock(BoxPx(0, 0, width, height), 192, 132, control.left, control.top, avoid))
                assertFalse(avoid.any(box::overlaps))
            }
        }
    }
}
