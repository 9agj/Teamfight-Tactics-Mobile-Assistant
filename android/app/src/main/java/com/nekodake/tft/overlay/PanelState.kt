package com.nekodake.tft.overlay

enum class OverlayPage(val title: String) {
    MATCH("对局"), LIBRARY("阵容"), SEASON("机制"), CORRECT("纠偏")
}

data class OverlayTargets(
    val shop: List<String?>,
    val wanted: Set<String>,
    val lockedName: String?,
    val enabled: Boolean = true,
) {
    internal fun markedSlots(count: Int): List<Int> =
        if (!enabled || count != 5 || shop.size != count) emptyList()
        else shop.indices.filter { index -> shop[index]?.let { it.isNotBlank() && it in wanted } == true }
}

internal data class PanelState(
    val expanded: Boolean = false,
    val page: OverlayPage = OverlayPage.MATCH,
    val pinned: OverlayPage? = null,
) {
    fun toggle() = if (expanded) copy(expanded = false)
        else copy(expanded = true, page = pinned ?: OverlayPage.MATCH)
    fun navigate(target: OverlayPage) = copy(page = target)
    fun pin() = copy(pinned = page.takeUnless { it == pinned })
}

internal data class BoxPx(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width get() = right - left
    val height get() = bottom - top
    fun overlaps(other: BoxPx) = left < other.right && right > other.left &&
        top < other.bottom && bottom > other.top
}

// The nearest legal origin lies at the requested coordinate or an obstacle/screen edge on each axis.
internal fun dock(bounds: BoxPx, width: Int, height: Int, x: Int, y: Int, avoid: List<BoxPx>): BoxPx? {
    if (width !in 1..bounds.width || height !in 1..bounds.height) return null
    val xs = listOf(x.coerceIn(bounds.left, bounds.right - width)) + avoid.flatMap { listOf(it.left - width, it.right) }
    val ys = listOf(y.coerceIn(bounds.top, bounds.bottom - height)) + avoid.flatMap { listOf(it.top - height, it.bottom) }
    var best: BoxPx? = null
    var distance = Long.MAX_VALUE
    for (left in xs) {
        if (left !in bounds.left..bounds.right - width) continue
        for (top in ys) {
            if (top !in bounds.top..bounds.bottom - height) continue
            val dx = left.toLong() - x
            val dy = top.toLong() - y
            val score = dx * dx + dy * dy
            if (score >= distance) continue
            val box = BoxPx(left, top, left + width, top + height)
            if (avoid.none(box::overlaps)) {
                best = box
                distance = score
            }
        }
    }
    return best
}

internal fun expandedDock(bounds: BoxPx, x: Int, y: Int, avoid: List<BoxPx>, density: Float): BoxPx? {
    if (bounds.width <= 0 || bounds.height <= 0) return null
    for ((width, height) in listOf(464 to 320, 420 to 264, 372 to 220, 332 to 190)) {
        dock(bounds, (width * density).toInt(), (height * density).toInt(), x, y, avoid)?.let { return it }
    }
    val w = minOf(bounds.width, (300 * density).toInt())
    val h = minOf(bounds.height, (164 * density).toInt())
    dock(bounds, w, h, x, y, avoid)?.let { return it }

    // Intersection area is piecewise bilinear. Minima occur at edge alignments.
    val xs = (listOf(bounds.left, bounds.right - w, x) + avoid.flatMap {
        listOf(it.left - w, it.left, it.right - w, it.right)
    }).filter { it in bounds.left..bounds.right - w }.distinct()
    val ys = (listOf(bounds.top, bounds.bottom - h, y) + avoid.flatMap {
        listOf(it.top - h, it.top, it.bottom - h, it.bottom)
    }).filter { it in bounds.top..bounds.bottom - h }.distinct()
    var best: BoxPx? = null
    var cost = Long.MAX_VALUE
    var distance = Long.MAX_VALUE
    for (l in xs) for (t in ys) {
        val overlap = avoid.sumOf {
            (minOf(l + w, it.right) - maxOf(l, it.left)).coerceAtLeast(0).toLong() *
                (minOf(t + h, it.bottom) - maxOf(t, it.top)).coerceAtLeast(0)
        }
        val dx = l.toLong() - x
        val dy = t.toLong() - y
        val score = dx * dx + dy * dy
        if (overlap < cost || overlap == cost && score < distance) {
            best = BoxPx(l, t, l + w, t + h)
            distance = score
            cost = overlap
        }
    }
    return best
}
