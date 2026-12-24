package com.nekodake.tft.season

data class Inference(val certain: Set<String>, val inferred: Set<String>, val solutions: Int, val mode: String)
private data class Holder(val id: String, val cost: Int, val visible: List<String>, val hidden: List<String>)

private fun MutableMap<String, Int>.consume(id: String) {
    val n = get(id) ?: return
    if (n <= 1) remove(id) else put(id, n - 1)
}

fun SeasonTools.emblemCounts(items: List<String>): Map<String, Int> {
    val stems = traits.keys.associateWith { it.removePrefix("DA_").removeSuffix("19").replace("_", "").lowercase() }
        .entries.filter { it.value.length >= 3 }.sortedByDescending { it.value.length }
    return items.filter { it.contains("emblem", true) }.mapNotNull { item ->
        val key = item.replace("_", "").lowercase()
        stems.firstOrNull { it.value in key }?.key
    }.groupingBy { it }.eachCount()
}

fun SeasonTools.infer(counts: Map<String, Int>, level: Int = 0, seed: Set<String> = emptySet(),
                      preferred: Set<String> = emptySet(), bought: Set<String> = emptySet(),
                      unlocked: Set<String> = emptySet(), equipped: List<String> = emptyList(),
                      inactive: Set<String> = emptySet()): Inference {
    val early = level in 1..6
    val pop = if (level > 0) level + 1 else Int.MAX_VALUE
    val prior = seed + preferred + bought
    val known = seed + bought
    val forced = mutableSetOf<String>()
    val visible = counts.filterValues { it > 0 }
    val evolved = setOf("Indie", "RisingStar", "Superstar").map { "DA_Seraphine19_${it}Trait" }
    if (visible.keys.any { it in evolved }) forced += "DA_Seraphine19_Indie"
    val raw = visible.filterKeys { it in traits && it != COLLAB && it !in evolved }
    if (raw.isEmpty() && forced.isEmpty()) return Inference(emptySet(), emptySet(), 0, "empty")
    val obs = raw.toMutableMap()
    for ((id, n) in emblemCounts(equipped)) repeat(n) { obs.consume(id) }
    fun deduct(id: String) = champs[id]?.traits?.forEach { obs.consume(it) }
    forced.forEach { deduct(it) }
    for (id in obs.keys.toList()) {
        if (traits[id]?.unique != true || obs[id] != 1) continue
        val unit = champs.values.singleOrNull { id in it.traits } ?: continue
        if (forced.add(unit.id)) deduct(unit.id)
    }
    fun allowed(c: SeasonUnit): Boolean {
        if (level <= 0 || c.id in known || c.id in unlocked) return true
        if (c.condition != null && (early || (c.level ?: 0) > level)) return false
        return !(level <= 5 && c.cost >= 4 || early && c.cost >= 5)
    }
    val order = if (early) compareBy<Holder>(
        { when (it.id) { in bought -> 0; in seed -> 1; else -> 2 } },
        { it.cost >= 4 && it.id !in known }, { it.cost }, { it.id !in preferred }, { it.hidden.size }, { it.id })
    else compareBy<Holder>({ when (it.id) { in bought -> 0; in prior -> 1; else -> 2 } },
        { it.hidden.size }, { it.cost }, { it.id })

    fun search(target: Map<String, Int>, overflow: Boolean, gate: Boolean): List<Set<String>> {
        val candidates = champs.values.mapNotNull { c ->
            if (c.id in forced || gate && !allowed(c)) return@mapNotNull null
            val ids = c.traits.filter { it in traits && it != COLLAB }
            val seen = ids.filter { it in target }
            val hidden = ids.filterNot { it in raw }
            if (seen.isEmpty() || hidden.any { !overflow || traits.getValue(it).unique || traits.getValue(it).min <= 1 }) null
            else Holder(c.id, c.cost, seen, hidden)
        }.sortedWith(order)
        val result = mutableListOf<Set<String>>()
        var budget = if (overflow) 15000 else 2500
        val cap = if (overflow) 64 else 32
        fun dfs(left: Map<String, Int>, chosen: Set<String>, unseen: Map<String, Int>, pool: List<Holder>) {
            if (--budget < 0 || result.size >= cap || chosen.size > pop) return
            if (left.isEmpty()) { result += chosen; return }
            if (chosen.size == pop) return
            val valid = pool.filter { h -> h.id !in chosen && h.visible.all { it in left } &&
                h.hidden.all { (unseen[it] ?: 0) + 1 < traits.getValue(it).min } }
            // Branch on the most constrained trait first, preferring larger demand on ties.
            val choices = left.map { (id, n) -> n to valid.filter { id in it.visible } }
            if (choices.any { (n, holders) -> holders.size < n || n > pop - chosen.size }) return
            val (n, holders) = choices.minWith(compareBy({ it.second.size }, { -it.first }))
            for (group in holders.combinations(n)) {
                if (budget <= 0 || result.size >= cap) return
                val remaining = left.toMutableMap()
                val hidden = unseen.toMutableMap()
                if (group.any { h -> h.visible.any { id ->
                    if (id !in remaining) true else { remaining.consume(id); false }
                } || h.hidden.any { id ->
                    val next = (hidden[id] ?: 0) + 1
                    hidden[id] = next
                    next >= traits.getValue(id).min
                } }) continue
                dfs(remaining, chosen + group.map { it.id }, hidden, valid)
            }
        }
        dfs(target, forced, emptyMap(), candidates)
        return result
    }
    var mode = "exact"
    fun attempt(overflow: Boolean, gate: Boolean): List<Set<String>> {
        val strict = search(obs, overflow, gate)
        if (strict.isNotEmpty()) return strict
        val stars = obs[KDA] ?: 0
        val maxKda = champs.values.count { KDA in it.traits }
        if (stars in 2..(3 * maxKda)) for (n in (stars + 2) / 3 until stars) {
            val relaxed = search(obs + (KDA to n), overflow, gate)
            if (relaxed.isNotEmpty()) { if (!overflow) mode = "kda_star"; return relaxed }
        }
        return emptyList()
    }
    var solutions = attempt(false, true)
    if (solutions.isEmpty()) {
        val grey = obs.keys.filter { it in inactive && raw[it] == 1 && traits.getValue(it).min >= 3 && !traits.getValue(it).unique }
        for (k in 1..2) {
            for (ids in (if (k == 1) grey else grey.take(5)).combinations(k)) {
                solutions += search(obs + ids.associateWith { 2 }, false, true)
                if (solutions.size >= 32) break
            }
            if (solutions.isNotEmpty()) { mode = "inactive_2of3"; break }
        }
    }
    fun high(ids: Set<String>) = ids.count { (champs[it]?.cost ?: 1) >= 4 && it !in known }
    val full = visible.size >= 5 || raw.size + forced.size >= 5
    val expensive = early && visible.size >= 9 && solutions.isNotEmpty() && solutions.all { high(it) > 0 }
    if (solutions.isEmpty() && full || expensive) {
        val relaxed = attempt(true, true).filter { !expensive || high(it) == 0 }
        if (relaxed.isNotEmpty()) { mode = "overflow"; solutions = relaxed }
    }
    if (solutions.isEmpty() && level > 0) {
        solutions = attempt(false, false)
        if (solutions.isEmpty() && full) { mode = "overflow"; solutions = attempt(true, false) }
    }
    if (solutions.isEmpty()) return Inference(forced, forced + seed.filter { id ->
        champs[id]?.traits?.any { it in raw } == true
    }, 0, "fallback")
    val certain = solutions.reduce { a, b -> a intersect b }
    val best = solutions.maxWith(compareBy({ it.intersect(bought).size }, { it.intersect(seed).size },
        { if (early) -high(it) else 0 }, { it.intersect(preferred).size },
        { -it.sumOf { id -> champs[id]?.cost ?: 1 } }, { -it.size }))
    return Inference(certain, certain + best.intersect(prior), solutions.size, mode)
}
