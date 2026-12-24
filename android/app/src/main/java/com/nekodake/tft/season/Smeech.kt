package com.nekodake.tft.season

data class Adjustment(val drop: List<String>, val add: List<String>, val gold: Int,
                      val newTraits: List<String>, val total: Int)
data class SolveResult(val base: Evaluation, val hadSmeech: Boolean, val solutions: List<Adjustment>)

private data class Candidate(val unit: SeasonUnit, val ids: List<String>, val immediate: Int = 0,
                             val helped: Int = 0, val pairs: Int = 0)

/** Bounded search, matching s19_mechanics.py candidate windows and stable sort. */
fun SeasonTools.solve(board: List<String>, level: Int = 9, emblems: Map<String, Int> = emptyMap(),
                      collab: Set<String> = emptySet(), limit: Int = 4): SolveResult {
    val base = evaluate(board.filterNot { it == SMEECH }, emblems, collab)
    val current = base.units
    val old = base.active.map { it.id }.toSet()
    val result = SolveResult(base, SMEECH in board, emptyList())
    if (base.ready || limit <= 0) return result
    val slots = maxOf(9, level)
    val pool = champs.values.filter { it.id !in current && it.id != SMEECH && it.cost < 7 && it.condition == null }
        .map { unit -> Candidate(unit, resolved(unit, collab).filter { traits[it]?.counted == true }.sorted()) }
        .sortedWith(compareBy({ it.unit.cost }, { -it.ids.size }, { it.unit.id }))
    fun ranked(ev: Evaluation): List<SeasonUnit> {
        val seen = mutableMapOf<List<String>, Int>()
        return pool.map { c ->
            fun missing(t: String) = traits.getValue(t).min - (ev.counts[t] ?: 0)
            c.copy(immediate = c.ids.count { missing(it) == 1 }, helped = c.ids.count { missing(it) == 2 },
                pairs = c.ids.count { traits.getValue(it).min == 2 && it !in ev.counts })
        }.filter { it.immediate + it.helped > 0 }
            .sortedWith(compareBy({ -it.immediate }, { -it.helped }, { -it.pairs }, { it.unit.cost }))
            .filter { c -> ((seen[c.ids] ?: 0) + 1).also { seen[c.ids] = it } <= 2 }.map { it.unit }
    }
    val found = mutableListOf<Adjustment>()
    fun search(drop: List<String>, windows: List<Int>) {
        val kept = current - drop.toSet()
        val ranked = ranked(evaluate(kept, emblems, collab))
        for ((index, window) in windows.withIndex()) {
            val count = index + 1
            if (count > slots - kept.size || window == 0) continue
            for (cards in ranked.take(window).combinations(count)) {
                val ids = cards.map { it.id }
                val ev = evaluate(kept + ids, emblems, collab)
                if (ev.ready) found += Adjustment(drop, ids, cards.sumOf { it.cost },
                    ev.active.filterNot { it.id in old }.map { it.trait.name }, ev.active.size)
            }
            if (drop.isEmpty() && found.size >= limit * 3) break
        }
    }
    if (current.size < slots) search(emptyList(), listOf(30, 18, 12))
    if (found.size < limit) {
        val lost = current.associateWith { old.size - evaluate(current - it, emblems, collab).active.size }
        val dropOrder = current.sortedWith(compareBy({ lost[it] }, { champs.getValue(it).cost }, { it }))
        for (id in dropOrder.take(6)) {
            search(listOf(id), listOf(24, 22))
            if (found.size >= limit * 3) break
        }
        if (found.size < limit) for (pair in dropOrder.take(5).combinations(2)) {
            search(pair, listOf(0, 14, 11))
            if (found.size >= limit * 2) break
        }
    }
    val diverse = mutableListOf<Adjustment>()
    val signatures = mutableSetOf<Pair<Int, List<String>>>()
    for (sol in found.sortedWith(compareBy({ it.drop.size }, { it.add.size }, { it.gold }, { -it.total }))) {
        if (signatures.add(sol.drop.size to sol.newTraits.sorted()) || diverse.size < 2) diverse += sol
        if (diverse.size == limit) break
    }
    return result.copy(solutions = diverse)
}
