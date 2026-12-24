package com.nekodake.tft.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nekodake.tft.MatchSnapshot
import com.nekodake.tft.assets.GameIcon

private data class Carrier(val unit: String, val role: String, val items: List<String>)

private fun Entry.carriers(index: LibraryIndex): List<Carrier> {
    val roleOrder = listOf("主C", "主坦", "副C", "副坦")
    val provided = comp.roles.filterKeys { it in comp.items }.filterValues { it in roleOrder }
    var carry = "主C" in provided.values
    var tank = "主坦" in provided.values
    return comp.items.filter { (id, items) -> id in comp.champions && items.isNotEmpty() }.map { (id, items) ->
        val parts = items.take(3).flatMap { index.recipes[it].orEmpty() }
        val defensive = parts.count { it.endsWith("ChainVest") || it.endsWith("GiantsBelt") || it.endsWith("NegatronCloak") } * 2 > parts.size
        val role = provided[id] ?: when {
            !carry && (!defensive || source != Source.META) -> { carry = true; "主C" }
            !tank && defensive -> { tank = true; "主坦" }
            defensive -> "副坦"
            else -> "副C"
        }
        Carrier(id, role, items.take(3))
    }.sortedBy { roleOrder.indexOf(it.role) }
}

@Composable
internal fun GearDetails(row: Entry, index: LibraryIndex, state: MatchSnapshot) {
    val comp = row.comp
    val carriers = remember(row, index) { row.carriers(index) }
    if (carriers.isEmpty()) {
        Text("来源暂无配装")
        return
    }
    val tank = carriers.find { it.role == "主坦" }
    val carryRate = carriers.find { it.role == "主C" }?.let { comp.carrierRates[it.unit] } ?: 0.0
    val tankRate = tank?.let { comp.carrierRates[it.unit] } ?: 0.0
    val tankStart = comp.carousel.firstOrNull()?.let { it in tank?.items.orEmpty() } == true
    val mode = when {
        carryRate > 0 && tankRate >= carryRate || tankStart && carryRate - tankRate <= .12 -> GearMode.TANK
        tankStart -> GearMode.BALANCED
        else -> GearMode.CARRY
    }
    var excluded by rememberSaveable(comp.id) { mutableStateOf(arrayListOf<String>()) }
    val selected = carriers.filterNot { it.unit in excluded }.sortedBy { mode == GearMode.TANK && it.role != "主坦" }
    val plan = remember(index, selected, state.ownedParts, state.ownedItems, mode) {
        index.gear.plan(selected.flatMap { it.items }, state.ownedParts, state.ownedItems,
            selected.flatMap { group -> group.items.map { group.role } }, comp.carousel, mode)
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("装备分配 · ${mode.label}", style = MaterialTheme.typography.titleMedium)
        Strip {
            carriers.forEach { c ->
                Chip(index.name(c.unit), c.unit !in excluded) {
                    excluded = ArrayList(if (c.unit in excluded) excluded - c.unit else excluded + c.unit)
                }
            }
        }
        if (selected.isEmpty()) Text("未选携带者")
        if (plan.credited.isNotEmpty()) Text("已有平替：" + plan.credited.joinToString { (need, held) ->
            "${index.name(held)} 替 ${index.name(need)}"
        })
        if (plan.crafts.isNotEmpty()) Text("可同时合成：${plan.crafts.labels(index)}", color = MaterialTheme.colorScheme.primary)
        if (plan.options.size > plan.crafts.distinct().size) Text("共享散件，可选其一：${plan.options.labels(index)}")
        if (plan.outstanding.isNotEmpty()) Text("还缺：${plan.outstanding.labels(index)}")
        if (plan.unknown.isNotEmpty()) Text("未知配方：${plan.unknown.labels(index)}")
        if (selected.isNotEmpty() && plan.outstanding.isEmpty() && plan.crafts.isEmpty()) Text("已备齐")
        if (plan.priority.isNotEmpty()) {
            Text("散件缺口：" + plan.priority.joinToString { "${index.name(it)} ×${plan.missing[it]}" })
        }
        val late = (state.phase.firstOrNull { it.isDigit() }?.digitToIntOrNull() ?: 0) >= 5
        val grabs = if (late) plan.outstanding.distinct() else plan.priority
        if (grabs.isNotEmpty()) {
            Text(if (late) "选秀优先 · 成装" else "选秀优先 · 散件", style = MaterialTheme.typography.titleSmall)
            grabs.take(3).forEachIndexed { i, id ->
                Strip {
                    Text("${i + 1}.")
                    GameIcon("item", id, Modifier.size(24.dp), index.name(id))
                    Text(index.name(id))
                    if (!late) plan.instant[id]?.let { Text("可合 ${index.name(it)}", color = MaterialTheme.colorScheme.primary) }
                }
            }
        }
        for (carrier in selected) {
            HorizontalDivider()
            Text("${carrier.role} · ${index.name(carrier.unit)}", style = MaterialTheme.typography.titleSmall)
            for (item in carrier.items) {
                Strip {
                    GameIcon("item", item, Modifier.size(28.dp), index.name(item))
                    Text(index.name(item))
                    val parts = index.recipes[item]
                    if (parts != null) Text(parts.joinToString(" + ", transform = index::name), style = MaterialTheme.typography.bodySmall)
                }
            }
            val alternatives = swaps(carrier.items, comp.choices[carrier.unit].orEmpty(), index.recipes)
            val ready = index.gear.alternatives(alternatives.map { it.candidate }, plan.remaining)
            for (swap in alternatives) {
                val label = if (swap.degraded) "降级次选" else "平替"
                val available = if (swap.candidate in ready && swap.target in plan.outstanding) " · 余件可合" else ""
                Text("$label · ${index.name(swap.target)} → ${index.name(swap.candidate)}$available",
                    style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
