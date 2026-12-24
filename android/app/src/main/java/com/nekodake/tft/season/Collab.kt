package com.nekodake.tft.season

import com.nekodake.tft.data.Composition

data class Pivot(val comp: Composition, val overlap: List<String>) {
    val average get() = comp.meta?.avgPlace?.takeIf { it > 0 } ?: 5.0
}
data class CollabReport(val units: List<String>, val opener: List<String>, val pivots: List<Pivot>,
                        val band: Band, val bandCounts: Map<String, Int>, val score: Int, val grade: String,
                        val verdict: String, val reasons: List<String>, val active: List<Progress>, val pending: List<Progress>)

private val anchors = setOf("DA_19_Ahri", "DA_Mel19", "DA_Garen19", "DA_DrMundo19", "DA_KSante19",
    "DA_Galio19", "DA_Rell19", "DA_TwistedFate19", "DA_Jinx19", "DA_Xayah19", "DA_Vladimir19", "DA_Vi19")

fun SeasonTools.report(group: List<String>, comps: List<Composition> = emptyList()): CollabReport {
    val units = group.distinct().filter { it != SONA && it in champs }
        .sortedWith(compareBy({ champs.getValue(it).cost }, { champs.getValue(it).name }))
    val pool = units.toSet()
    val ev = evaluate(units, collab = pool)
    val active = ev.active.filter { it.id != COLLAB && it.trait.min >= 2 }
    val solo = ev.active.filter { it.id != COLLAB && it.trait.min == 1 }
    val low = units.count { champs.getValue(it).cost <= 2 }
    val pivots = comps.map { Pivot(it, units.intersect(it.champions.toSet()).toList()) }
        .filter { it.overlap.size >= 2 }.sortedWith(compareBy({ -it.overlap.size }, { it.average })).take(4)
    val opener = units.combinations(3).maxByOrNull { trio ->
        val state = evaluate(trio, collab = pool)
        25 * state.active.count { it.id != COLLAB } + 8 * state.pending.count { it.id != COLLAB } -
            5 * trio.sumOf { champs.getValue(it).cost }
    } ?: units
    val counts = bands.associate { it.id to (ev.counts[it.id] ?: 0) }
    val band = bands.minWith(compareBy({ -counts.getValue(it.id) }, { it.id != KDA }))
    val reasons = mutableListOf<String>()
    var score = 42 + when (low) {
        0, 1 -> -10
        2 -> 4
        3 -> 12
        else -> 18
    }
    reasons += "${low} 张低费牌，" + when (low) {
        0, 1 -> "前期较难开出 3 合奏"
        2 -> "需补 1 张中高费牌开 3 合奏"
        else -> "前期可开 3 合奏积攒灵感"
    }
    when {
        active.isNotEmpty() -> {
            score += minOf(24, 14 * active.size)
            reasons += "天然联动：${traitNames(active.map { it.id })}"
        }
        solo.isNotEmpty() -> {
            score += 4
            reasons += "单挂：${traitNames(solo.map { it.id })}，建议外补前排"
        }
        else -> { score -= 6; reasons += "无天然成对羁绊，建议外补前排" }
    }
    val late = units.filter { it in anchors }
    if (late.isNotEmpty()) {
        score += minOf(18, late.size * 9)
        reasons += "后期骨架：${names(late.take(3))}，8 至 9 级可转九五"
    }
    pivots.firstOrNull { it.average <= 4.30 }?.let {
        score += 10
        reasons += "契合强势阵容：${it.comp.name}"
    }
    val (grade, verdict) = when {
        score >= 82 -> "S" to "经济或连胜局，推荐冲 10 玩琴女"
        score >= 66 -> "A" to "顺风可挂 3 合奏转九五或琴女"
        else -> "B" to "前期打工印牌，不建议硬冲 10"
    }
    return CollabReport(units, opener, pivots, band, counts, score, grade, verdict, reasons, active,
        ev.pending.filter { it.id != COLLAB })
}
