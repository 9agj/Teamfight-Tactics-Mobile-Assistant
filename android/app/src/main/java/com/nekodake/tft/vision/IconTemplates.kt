package com.nekodake.tft.vision

import android.content.Context
import com.nekodake.tft.assets.GameIcons
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlin.math.abs

/** Retains only fixed-size RGB signatures, never a screenshot or decoded icon. */
internal class IconTemplates(private val context: Context) {
    private val cache = mutableMapOf<String, Map<String, IntArray>>()

    private fun signature(pixels: Pixels, region: Region) = IntArray(64) { i ->
        val x = (i % 8 + 1f) / 9
        val y = (i / 8 + 1f) / 9
        var rb = 0
        var green = 0
        for (dx in -1..1) for (dy in -1..1) {
            val color = pixels.sample(region, x + dx * .026f, y + dy * .026f)
            rb += color and 0xff00ff
            green += color shr 8 and 255
        }
        ((rb shr 16) / 9 shl 16) or (green / 9 shl 8) or ((rb and 65535) / 9)
    }

    private suspend fun load(kind: String): Map<String, IntArray> {
        cache[kind]?.let { return it }
        val signatures = mutableMapOf<String, IntArray>()
        for (id in GameIcons.entries(context, kind).keys) {
            currentCoroutineContext().ensureActive()
            val icon = GameIcons.decode(context, kind, id) ?: continue
            try {
                signatures[id] = signature(Pixels(icon.width, icon.height, icon::getPixel), Region.FULL)
            } finally {
                icon.recycle()
            }
        }
        cache[kind] = signatures
        return signatures
    }

    suspend fun match(kind: String, pixels: Pixels, box: Region): Reading<String>? {
        val candidates = load(kind)
        val scores = mutableMapOf<String, Float>()
        for (margin in listOf(0f, .06f, .12f)) {
            val sample = signature(pixels, box.sub(margin, margin, 1 - margin, 1 - margin))
            for ((id, template) in candidates) {
                var error = 0
                for (i in template.indices) {
                    val a = sample[i]
                    val b = template[i]
                    error += abs((a and 255) - (b and 255)) + abs((a shr 8 and 255) - (b shr 8 and 255)) + abs((a shr 16) - (b shr 16))
                }
                val score = 1f - error / (64f * 3 * 255)
                if (score > (scores[id] ?: .80f)) scores[id] = score
            }
        }
        val best = scores.maxByOrNull { it.value } ?: return null
        if (best.value < .87f || scores.any { it.key != best.key && it.value > best.value - .036f }) return null
        return Reading(best.key, best.value, "icon:$kind")
    }
}
