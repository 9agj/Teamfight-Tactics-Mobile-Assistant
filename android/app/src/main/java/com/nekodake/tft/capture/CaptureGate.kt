package com.nekodake.tft.capture

internal fun granted(ok: Boolean, hasData: Boolean) = ok && hasData

internal fun intervalMs(stage: String, empty: Int = 0, choices: Int = 0): Long = when {
    choices in 1..2 -> 750L
    choices >= 3 -> 1200L
    empty >= 3 -> 6500L
    stage.startsWith("1-") -> 3000L
    else -> 5000L
}

internal data class Board(val phase: String, val traits: Set<String>, val items: Set<String>) {
    fun disjoint(other: Board): Boolean {
        fun changed(a: Set<String>, b: Set<String>) = a.size >= 2 && b.size >= 2 && a.none { it in b }
        return phase.isNotBlank() && phase == other.phase &&
            (changed(traits, other.traits) || changed(items, other.items))
    }
}

/** Main-thread only: invalidate both pending OCR and frames buffered during UI transitions. */
internal class CaptureGate {
    data class Frame(val generation: Long, val revision: Long)
    var active = false
        private set
    private var generation = 0L
    private var paused = false
    private var settleUntil = 0L
    private var last: Long? = null

    private var previous: Board? = null
    private var pending: Pair<Board, Long>? = null
    private var emptyCount = 0
    private var choices = 0

    fun observe(now: Long, board: Board, empty: Boolean, augmentCount: Int): Boolean {
        choices = augmentCount
        emptyCount = if (empty) emptyCount + 1 else 0
        if (empty) return false
        if (choices == 0 && previous?.disjoint(board) == true) {
            val suspect = pending
            if (suspect == null || now - suspect.second > 12000L || suspect.first != board) {
                pending = board to now
                return false
            }
        }
        pending = null
        if (board.phase.isNotBlank() && (board.traits.isNotEmpty() || board.items.isNotEmpty())) previous = board
        return true
    }

    fun start() {
        previous = null
        pending = null
        emptyCount = 0
        choices = 0
        generation++
        active = true
        last = null
    }

    fun stop() {
        generation++
        active = false
    }

    fun blocked(value: Boolean, now: Long) {
        generation++
        paused = value
        settleUntil = now + 400L
        last = null
    }

    fun request() { last = null }

    fun take(now: Long, stage: String, revision: Long): Frame? {
        if (!active || paused || now < settleUntil) return null
        last?.let { if (now - it < intervalMs(stage, emptyCount, choices)) return null }
        last = now
        return Frame(generation, revision)
    }

    fun accept(frame: Frame, revision: Long) = active && !paused &&
        generation == frame.generation && revision == frame.revision
}
