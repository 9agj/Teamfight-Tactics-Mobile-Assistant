package com.nekodake.tft.season

import com.nekodake.tft.data.Catalog
import com.nekodake.tft.data.CatalogSource
import com.nekodake.tft.data.Item
import com.nekodake.tft.library.matchScore
import kotlin.math.round
import org.json.JSONObject

data class Radiant(val tier: String, val avg: Double, val tip: String)
data class Option(val id: String, val slot: Int, val tier: String, val avg: Double, val score: Double, val summary: String)

fun parseRadiants(text: String): Map<String, Radiant> {
    val root = JSONObject(text)
    return root.keys().asSequence().associateWith { key ->
        val row = root.getJSONArray(key)
        Radiant(row.getString(0), row.getDouble(1), row.getString(2))
    }
}

internal fun baseItem(id: String) = id.removeSuffix("Radiant").removeSuffix("_")
    .replace(Regex("_?PrismaticQuestItem$"), "_Emblem")

private val universal = mapOf("RecurveBow" to 1.0, "BFSword" to .95, "NeedlesslyLargeRod" to .92,
    "TearOfTheGoddess" to .90, "ChainVest" to .88, "GiantsBelt" to .86, "NegatronCloak" to .82,
    "SparringGloves" to .84, "Spatula" to 1.10, "FryingPan" to 1.10)
private val utility = mapOf(
    "减魔抗" to setOf("DA_VoidStaff", "DA_IonicSpark", "DA_Artifact_BlightingJewel", "DA_Artifact_StatikkShiv"),
    "破甲" to setOf("DA_LastWhisper", "DA_Evenshroud"),
    "重伤" to setOf("DA_SunfireCape", "DA_Morellonomicon", "DA_RedBuff"),
)
private val crit = setOf("DA_InfinityEdge", "DA_JeweledGauntlet")
private data class Need(val item: Item, val slot: Slot?) {
    val priority get() = when (slot?.role) { "主C" -> 3; "主坦" -> 2; null -> 0; else -> 1 }
}

private fun component(id: String, index: Int, needs: List<Need>, parts: List<String>, locked: Boolean,
                      items: Map<String, Item>): Option {
    val relevant = needs.filter { id in it.item.components }
    val deficit = relevant.sumOf { it.item.components.count { part -> part == id } } - parts.count { it == id }
    fun other(need: Need) = (need.item.components - id).first()
    val instant = relevant.filter { other(it) in parts }.maxByOrNull { it.priority }
    var score = universal[id.substringAfter("Component_")] ?: .70
    val summary = when {
        instant != null -> {
            score += when (instant.priority) { 3 -> 2.6; 2 -> 2.1; 1 -> 1.4; else -> .65 }
            "与${items[other(instant)]?.nameZh ?: other(instant)}立合${instant.slot?.role ?: "过渡装"} ${instant.item.nameZh}"
        }
        locked && deficit > 0 -> {
            score += (if (relevant.any { it.priority == 3 }) 1.5 else 1.1) + minOf(.4, deficit * .15)
            "还缺 $deficit 件 · ${relevant.take(2).joinToString("、") { it.item.nameZh }}"
        }
        locked -> { score -= .4; "目标阵容暂不缺此散件" }
        else -> "通用散件"
    }
    val tier = when { score >= 2.5 -> "S"; score >= 1.5 -> "A"; else -> "B" }
    return Option(id, index, tier, 4.2, score, summary)
}

private data class Match(val slot: Slot, val target: String, val rank: Int)

fun rankArmory(catalog: Catalog, options: List<String>, radiant: Map<String, Radiant>, artifacts: List<Artifact>,
               locked: String? = null, held: List<String> = emptyList(), parts: List<String> = emptyList(),
               augments: List<String> = emptyList()): List<Option> {
    val items = catalog.items.associateBy { it.id }
    val comp = catalog.comps.find { it.id == locked }
    val slots = comp?.slots().orEmpty()
    val owned = held.map(::baseItem)
    val stock = owned.toMutableList()
    val lotus = augments.any { it == "DA_JeweledLotus_I" || it == "DA_JeweledLotus_II" || it.contains("珠光莲花") }
    val needs = if (comp == null) catalog.items.filter { it.components.size == 2 && "Emblem" !in it.id && "Tactician" !in it.id }
        .map { Need(it, null) } else slots.flatMap { slot -> slot.gear.mapNotNull { target ->
            if (stock.remove(target) || lotus && target in crit) null
            else items[target]?.takeIf { it.components.size == 2 }?.let { Need(it, slot) }
        } }
    val usage = catalog.comps.filter { it.source == CatalogSource.METATFT }.flatMap { it.items.values.flatten() }
        .groupingBy(::baseItem).eachCount()
    val rows = options.take(5).mapIndexedNotNull { index, id ->
        if (id.isBlank()) return@mapIndexedNotNull null
        if ("Component_" in id) return@mapIndexedNotNull component(id, index, needs, parts, comp != null, items)
        if ("Artifact" in id) {
            val a = artifacts.find { it.item.id == id } ?: return@mapIndexedNotNull null
            val p = a.placement
            val score = maxOf(0.0, (4.75 - p.avg) * 3) + (4 - "SABC".indexOf(p.tier)) * .4 + a.fitDelta
            val summary = a.locked?.let { fit ->
                val name = catalog.champions.find { it.id == fit.holder }?.nameZh ?: fit.holder
                if (fit.score < 0) "不契合当前阵容" else "给 $name" + (fit.replacement?.let { "，替 ${items[it]?.nameZh ?: it}" } ?: "")
            } ?: a.teams.take(2).joinToString("、") { it.comp.name }.ifBlank { a.profile.tag }
            return@mapIndexedNotNull Option(id, index, p.tier, p.avg, score, (listOf(summary) + a.notes).joinToString(" · "))
        }
        val base = baseItem(id)
        val isRad = "Radiant" in id
        val n = usage[base] ?: 0
        val info = radiant[id] ?: when {
            n >= 10 -> Radiant("S", 4.15, "主流配装出现 $n 次")
            n >= 5 -> Radiant("A", 4.30, "主流配装出现 $n 次")
            else -> Radiant("B", 4.45, "功能补位装")
        }
        val score = maxOf(0.0, (4.75 - info.avg) * 3) + when (info.tier) { "S" -> 1.0; "A" -> .55; else -> .2 }
        val overlap = utility.entries.find { base in it.value && owned.any(it.value::contains) }
        val match = slots.flatMap { slot ->
            if (base in slot.gear) listOf(Match(slot, base, when { base in owned -> 1; slot.primary -> 4; else -> 3 }))
            else slot.gear.filterNot { it in owned }.mapNotNull { target ->
                val strength = matchScore(target, base, emptyMap())
                if (strength == 0) null else Match(slot, target, if (strength >= 80 && slot.primary) 2 else 1)
            }
        }.maxWithOrNull(compareBy({ it.rank }, { it.slot.role == "主C" }))
        val holder = match?.let { m -> "${m.slot.role} ${catalog.champions.find { it.id == m.slot.id }?.nameZh ?: m.slot.id}" }
        val (delta, text) = when {
            lotus && base in crit -> (if (isRad) -.95 else -1.35) to "已有珠光莲花，技能暴击重叠"
            comp == null -> 0.0 to info.tip
            match == null -> (if (isRad) 0.0 else -.25) to "非核心 · ${info.tip}"
            match.target != base -> (if (match.slot.primary) .95 else .55) to "可替 $holder ${items[match.target]?.nameZh ?: match.target}"
            base in owned -> (if (isRad) -.35 else -.55) to "已有同类装备，可转给副核"
            else -> when (match.slot.role) { "主C" -> 1.9; "主坦" -> 1.55; else -> .95 } to "直补 $holder 核心装"
        }
        val penalty = when {
            overlap == null || delta < 0 -> 0.0
            comp == null -> .45
            match != null || isRad && info.tier == "S" -> .65
            else -> 0.0
        }
        Option(id, index, info.tier, info.avg, score + delta - penalty,
            text + if (penalty > 0) " · ${overlap?.key}重复" else "")
    }
    return rows.map { it.copy(score = round(it.score * 1000) / 1000) }
        .sortedWith(compareBy({ -it.score }, { it.avg }, { it.slot }))
}
