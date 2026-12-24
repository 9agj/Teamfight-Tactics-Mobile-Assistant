package com.nekodake.tft.decision

import kotlin.math.round

internal val AdvisorInput.round get() = stage?.substringBefore('-')?.toIntOrNull() ?: 0
internal val AdvisorInput.held get() = boardUnits + benchUnits.filterNotNull()
internal val AdvisorInput.finished get() = (ownedItems + equippedCopies).map { it.replace("DA_Radiant_", "DA_") }
internal val CompCandidate.carry get() = builds.keys.firstOrNull() ?: units.firstOrNull()
internal val CompCandidate.reroll get() = pace.endsWith("reroll")
internal fun List<String>.without(copies: List<String>) = toMutableList().apply { copies.forEach { remove(it) } }

// board_directions._gear_fit: allocate each individual component to at most one build.
private fun AdvisorInput.gear(c: CompCandidate): Double {
    val partsLeft = parts.toMutableList()
    val items = finished.toMutableList()
    var points = 0.0
    var mainCrafts = 0
    var otherCraft = false
    c.builds.values.forEachIndexed { index, build ->
        for (id in build) {
            if (items.remove(id)) {
                points += if (index < 2) 1.35 else 1.0
                continue
            }
            val recipe = recipes[id] ?: continue
            if (recipe.size != 2) continue
            val hits = recipe.count { partsLeft.remove(it) }
            points += hits * if (index == 0) .26 else .18
            if (hits == 2) {
                if (index == 0) mainCrafts++ else otherCraft = true
            }
        }
    }
    points += .45 * minOf(2, mainCrafts) + if (otherCraft) .18 else 0.0
    return (points / maxOf(3.2, finished.size + .65 * parts.size)).coerceAtMost(if (finished.isEmpty()) .62 else 1.0)
}

internal fun AdvisorInput.rank(c: CompCandidate, useTraits: Boolean): CompCandidate {
    val board = held.toSet()
    val shop = shopUnits.filterNotNull().toSet()
    val early = round <= 3
    val carry = c.carry
    val tank = c.builds.keys.elementAtOrNull(1)
    val count = board.intersect(c.units).size
    val transition = if (early) c.early.intersect(board).size else 0
    val shared = c.traits.intersect(activeTraits).size
    val traitFit = shared.toDouble() / maxOf(3, activeTraits.size)
    val gear = gear(c)
    val others = shop.intersect(c.units).count { it != carry && it != tank }
    var fit = if (board.isNotEmpty()) {
        val cw = if (carry == null) 0.0 else if (early) 1.6 else 2.0
        val tw = if (tank == null) 0.0 else if (early) 1.0 else 1.2
        val points = count + .85 * transition + (if (carry in board) cw else 0.0) + (if (tank in board) tw else 0.0)
        val bonus = (if (carry in shop) .045 else 0.0) + (if (tank in shop) .030 else 0.0) + .01 * others
        val unitFit = minOf(1.0, points / maxOf(4.0, board.size + cw + tw / 2) + bonus)
        val twt = if (useTraits) .25 else 0.0
        (.30 * gear + twt * traitFit + .45 * unitFit) / (.75 + twt)
    } else {
        val shopFit = (if (carry in shop) .55 else 0.0) + (if (tank in shop) .40 else 0.0) + .14 * others
        val twt = if (useTraits) .46 else 0.0
        (.44 * gear + twt * traitFit + .10 * minOf(1.0, shopFit)) / (.54 + twt)
    }
    val unseen = carry !in board && carry !in shop
    val hits = count + transition
    val low = c.pace == "low_reroll"
    val mid = c.pace == "mid_reroll" && tank !in board && tank !in shop
    if ((board.size >= 2 || activeTraits.isNotEmpty()) && hits == 0 && shared == 0 && unseen) fit *= .55
    if (low && unseen && hits < 2) fit *= if (hits == 0) .48 else .72
    if (mid && unseen && hits == 0) fit *= .62
    val emblemsHit = c.traits.intersect(emblems).size
    val direct = c.recommended.intersect(selectedAugments) - c.required
    val synergy = ownedOptions.filterNot { it.id in c.required || it.id in c.recommended }.sumOf {
        when {
            it.linkedTraits.any(c.traits::contains) -> .15
            c.reroll && "reroll" in it.tags -> .10
            c.pace.startsWith("fast") && "econ" in it.tags -> .08
            else -> 0.0
        }
    }
    fit += minOf(.26, .18 * emblemsHit) + minOf(.22, synergy) + minOf(.12, .06 * direct.size)
    if (c.required.any(selectedAugments::contains)) fit += .28
    if (round <= 4 && c.reroll) fit += when {
        (stars[carry] ?: 0) >= 3 -> .24
        stars[carry] == 2 -> if (low) .16 else .12
        low && held.count { it == carry } >= 2 -> .06
        else -> 0.0
    }
    fit = fit.coerceAtMost(1.0)
    if (unseen && hits == 0) fit *= when { low -> .80; mid -> .88; else -> 1.0 }
    val score = round((100 * fit + .40 * c.score + .05 * c.strength) * 10000) / 10000
    val reasons = buildList {
        add("匹配 $count 名英雄、$shared 个羁绊，装备适配 ${(gear * 100).toInt()}%")
        if (emblemsHit > 0) add("纹章联动 $emblemsHit 项")
        if (synergy > 0 || direct.isNotEmpty() || c.required.isNotEmpty()) add("已选强化契合")
    }
    return c.copy(score = score, reasons = reasons)
}

internal fun AdvisorInput.highlights(target: CompCandidate?): Set<Int> {
    val heldCounts = held.groupingBy { it }.eachCount()
    val shop = shopUnits.take(5)
    val left = mutableMapOf<String, Int>()
    val priority = mutableMapOf<Int, Int>()
    for ((index,id) in shop.withIndex()) {
        if (id == null) continue
        val star = stars[id] ?: 1
        val chase = id in target?.threeStar.orEmpty()
        val copies = (heldCounts[id] ?: 0) + if (star == 2) 2 else 0
        if (star >= 3 || (!chase && star >= 2)) continue
        val remaining = left.getOrPut(id) { (if (chase) 9 else 3) - copies }
        if (remaining <= 0) continue
        val inPlan = id in target?.units.orEmpty() || (round <= 3 && id in target?.early.orEmpty())
        val rank = when {
            round != 1 || lockedTeam != null -> if (inPlan) 1 else continue
            (costs[id] ?: 1) > 2 -> continue
            copies > 0 || shop.count { it == id } > 1 -> 0
            inPlan -> 1
            id == "DA_Kennen19" -> 2
            else -> continue
        }
        priority[index] = rank
        left[id] = remaining - 1
    }
    return priority.keys.sortedBy { priority[it] }.take(if (round == 1) 2 else 5).toSet()
}
