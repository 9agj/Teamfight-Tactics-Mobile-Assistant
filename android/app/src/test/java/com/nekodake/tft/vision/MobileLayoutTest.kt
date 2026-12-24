package com.nekodake.tft.vision

import android.graphics.BitmapFactory
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = android.app.Application::class)
class MobileLayoutTest {
    @Test fun shopOpen() {
        val layout = MobileLayout(true)
        val names = listOf("佐伊", "塔里克", "韦鲁斯", null, "奥拉夫")
        val lines = listOf(950, 1280, 1620, 1950, 2280).mapIndexedNotNull { i, x ->
            names[i]?.let { Word(it, x / 2608f, 398 / 1200f, .95f) }
        }.reversed()
        assertEquals(names, layout.shopNames.map { it.read(lines)?.text })
        assertTrue(layout.stage.contains(839 / 2608f, 17 / 1200f))
        assertTrue(MobileLayout(false).stage.contains(936 / 2608f, 29 / 1200f))
        assertTrue(MobileLayout(false).shopSlots.isEmpty())
    }

    @Test fun contentBoundsAndAvoidRegions() {
        val frame = Pixels(1404, 640) { x, y -> if (x in 50..1353 && y in 20..619) 0xff9966 else 0 }
        val content = frame.content()
        assertEquals(50 / 1404f, content.left, .001f)
        assertEquals(620 / 640f, content.bottom, .001f)
        for (open in listOf(false, true)) {
            val layout = MobileLayout(open, Calibration(content))
            assertTrue(layout.avoid.all { content.encloses(it) })
            for (area in layout.shopSlots + listOf(layout.stage, layout.level, layout.gold, layout.traits)) {
                assertTrue(layout.avoid.any { it.encloses(area) })
            }
        }
    }

    @Test fun privateFrames() {
        val shop = System.getenv("TFT_SHOP_IMAGE")
        val battle = System.getenv("TFT_BATTLE_IMAGE")
        assumeTrue(shop != null && battle != null)
        for ((path, open) in listOf(shop to true, battle to false)) {
            val image = requireNotNull(BitmapFactory.decodeFile(requireNotNull(path)))
            for (scale in 1..2) {
                val w = image.width / scale
                val h = image.height / scale
                val pad = (scale - 1) * 40
                val frame = Pixels(w + 2 * pad, h + 2 * pad) { x, y ->
                    if (x - pad in 0 until w && y - pad in 0 until h) image.getPixel((x - pad) * scale, (y - pad) * scale) else 0
                }
                val layout = frame.layout()
                assertEquals(open, layout.shopOpen)
                assertEquals(if (open) listOf(false, false, false, true, false) else emptyList<Boolean>(), layout.shopSlots.map(frame::emptySlot))
            }
        }
    }
}
