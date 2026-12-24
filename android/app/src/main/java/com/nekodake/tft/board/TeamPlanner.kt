package com.nekodake.tft.board

import kotlin.math.abs

/** Riot Team Planner v02: ten 3-hex champion slots, then the season marker. */
class TeamPlanner(codes: Map<String, String>, season: Int = 19) {
    private val suffix = "TFTSet$season"
    private val hex = codes.filter { (id, code) ->
        id.isNotBlank() && code.length == 3 && code != "000" &&
            code.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }
    }.mapValues { it.value.lowercase() }

    fun encode(ids: Iterable<String>): String? {
        val payload = ids.asSequence().distinct().mapNotNull(hex::get).take(10).joinToString("")
        if (payload.isEmpty()) return null
        return "02" + payload.padEnd(30, '0') + suffix
    }

    fun decode(code: String): List<String>? {
        val text = code.trim()
        if (text.length != 32 + suffix.length || !text.startsWith("02") || !text.endsWith(suffix)) return null
        val byCode = hex.entries.groupBy({ it.value }, { it.key })
        val units = linkedSetOf<String>()
        for (slot in text.substring(2, 32).lowercase().chunked(3)) {
            if (slot != "000") units += byCode[slot]?.singleOrNull() ?: return null
        }
        return units.toList().ifEmpty { null }
    }
}

internal object HexGrid {
    const val WIDTH = 7.5f
    const val HEIGHT = 3.25f
    fun left(index: Int) = index % 7 + (index / 7 % 2) * .5f
    fun top(index: Int) = (index / 7) * .75f

    // Coordinates are in cell widths/heights. Exclude the triangular gaps at board edges.
    fun hit(x: Float, y: Float): Int? = (0..27).firstOrNull { i ->
        val dx = abs(x - left(i) - .5f)
        val dy = abs(y - top(i) - .5f)
        dx <= .5f && dy + dx * .5f <= .5f
    }
}

internal fun <T> swapCells(cells: List<T>, from: Int, to: Int): List<T> {
    if (from !in cells.indices || to !in cells.indices || from == to) return cells
    return cells.toMutableList().apply {
        this[from] = cells[to]
        this[to] = cells[from]
    }
}
