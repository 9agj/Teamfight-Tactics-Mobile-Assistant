package com.nekodake.tft.vision

/** Coordinates in [0,1], right/bottom exclusive. Calibration overrides are content-relative. */
data class Region(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    init { require(left in 0f..1f && top in 0f..1f && right in 0f..1f && bottom in 0f..1f && left < right && top < bottom) }
    val width get() = right - left
    val height get() = bottom - top
    fun contains(x: Float, y: Float) = x >= left && x < right && y >= top && y < bottom
    fun encloses(r: Region) = left <= r.left && top <= r.top && right >= r.right && bottom >= r.bottom
    fun sub(l: Float, t: Float, r: Float, b: Float) = Region(
        left + width * l, top + height * t, minOf(right, left + width * r), minOf(bottom, top + height * b)
    )
    fun map(r: Region) = sub(r.left, r.top, r.right, r.bottom)
    fun grid(columns: Int, rows: Int) = List(columns * rows) { i ->
        val x = i % columns
        val y = i / columns
        sub(x.toFloat() / columns, y.toFloat() / rows, (x + 1f) / columns, (y + 1f) / rows)
    }
    internal fun read(words: List<Word>) = words.filter { contains(it.x, it.y) }.maxByOrNull { it.confidence }
    companion object { val FULL = Region(0f, 0f, 1f, 1f) }
}

internal data class Word(val text: String, val x: Float, val y: Float, val confidence: Float)

enum class Zone(val label: String, l: Int, t: Int, r: Int, b: Int) {
    SHOP("商店", 923, 44, 2592, 441),
    SHOP_STAGE("展开阶段", 792, 0, 886, 41), STAGE("战斗阶段", 902, 0, 974, 57),
    LEVEL("等级", 194, 1102, 234, 1154), GOLD("金币", 2486, 1040, 2570, 1115),
    TRAITS("羁绊", 28, 152, 335, 918),
    ITEMS("装备栏 2×5", 350, 467, 520, 892), STATS("统计名单", 2060, 149, 2580, 1050),
    AUGMENTS("强化三选一", 455, 220, 2153, 845),
    ANVIL("锻造图标行", 370, 390, 2238, 548);
    val bounds = Region(l / 2608f, t / 1200f, r / 2608f, b / 1200f)
}

data class Calibration(val content: Region = Region.FULL, val adjustments: Map<Zone, Region> = emptyMap()) {
    operator fun get(zone: Zone) = content.map(adjustments[zone] ?: zone.bounds)
}

class MobileLayout(val shopOpen: Boolean, val calibration: Calibration = Calibration()) {
    val stage = calibration[if (shopOpen) Zone.SHOP_STAGE else Zone.STAGE]
    val level = calibration[Zone.LEVEL]
    val gold = calibration[Zone.GOLD]
    val traits = calibration[Zone.TRAITS]
    val inventory = calibration[Zone.ITEMS].grid(2, 5)
    val statistics = calibration[Zone.STATS]
    val choices = calibration[Zone.AUGMENTS].grid(3, 1)
    val shopSlots = if (shopOpen) calibration[Zone.SHOP].grid(5, 1) else emptyList()
    val shopNames = shopSlots.map { it.sub(.035f, .814f, .78f, .98f) }
    val avoid = buildList {
        fun protect(l: Int, t: Int, r: Int, b: Int) = add(calibration.content.sub(l / 2608f, t / 1200f, r / 2608f, b / 1200f))
        addAll(listOf(stage, level, gold, traits, calibration[Zone.ITEMS]))
        protect(0, 0, 375, 148)
        protect(760, 0, 1830, 91)
        protect(0, 920, 278, 1200)
        protect(560, 971, 2070, 1200)
        protect(2350, 719, 2608, 1200)
        if (shopOpen) {
            addAll(shopSlots)
            protect(1630, 445, 2608, 580)
        } else {
            protect(1975, 0, 2608, 132)
            protect(2240, 130, 2608, 710)
        }
    }
}

internal class Pixels(val width: Int, val height: Int, private val pixel: (Int, Int) -> Int) {
    init { require(width > 0 && height > 0) }
    private fun peak(color: Int) = maxOf(color shr 16 and 255, color shr 8 and 255, color and 255)

    // Ignore isolated edge speckles. Do not fit the game's aspect ratio by trimming a live HUD.
    fun content(): Region {
        fun border(size: Int, cross: Int, vertical: Boolean, reverse: Boolean): Int {
            for (i in 0 until size / 3) {
                val a = if (reverse) size - i - 1 else i
                var lit = 0
                for (j in 1..18) {
                    val b = j * cross / 19
                    if (peak(if (vertical) pixel(a, b) else pixel(b, a)) > 19 && ++lit >= 3) return i
                }
            }
            return 0
        }
        return Region(border(width, height, true, false) / width.toFloat(), border(height, width, false, false) / height.toFloat(),
            1f - border(width, height, true, true) / width.toFloat(), 1f - border(height, width, false, true) / height.toFloat())
    }

    fun sample(box: Region, x: Float, y: Float) = pixel(
        ((box.left + x * box.width) * width).toInt().coerceIn(0, width - 1),
        ((box.top + y * box.height) * height).toInt().coerceIn(0, height - 1)
    )

    private fun dark(box: Region, limit: Int): Int {
        var count = 0
        for (y in 1..6) for (x in 1..12) if (peak(sample(box, x / 13f, y / 7f)) < limit) count++
        return count
    }

    fun emptySlot(slot: Region) = dark(slot.sub(.16f, .16f, .84f, .78f), 41) >= 68 &&
        dark(slot.sub(.06f, .82f, .94f, .97f), 36) >= 68

    fun layout(calibration: Calibration = Calibration(content())): MobileLayout {
        val expanded = MobileLayout(true, calibration)
        // Require both repeated dark name bars and the vertical card dividers, including sold slots.
        val framed = expanded.shopSlots.count { slot ->
            dark(slot.sub(.04f, .82f, .96f, .97f), 100) >= 46 && dark(slot.sub(.981f, .08f, 1f, .95f), 95) >= 48
        }
        return if (framed >= 4) expanded else MobileLayout(false, calibration)
    }
}
