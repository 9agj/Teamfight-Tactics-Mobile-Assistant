package com.nekodake.tft.library

import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import com.nekodake.tft.data.Catalog
import com.nekodake.tft.data.Composition
import com.nekodake.tft.season.SeasonTools
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONException

internal data class Transition(val early: List<String>, val middle: List<String>)

internal fun transition(comp: Composition, catalog: Catalog, tools: SeasonTools): Transition {
    val finalIds = comp.champions.toSet()
    val traits = finalIds.flatMap { tools.champs[it]?.traits.orEmpty() }.toSet()
    val rows = catalog.comps.flatMap { team ->
        team.positioning.mapIndexedNotNull { i, id -> if (id.isBlank()) null else id to i / 7 }
    }.groupBy({ it.first }, { it.second }).mapValues { it.value.average() }
    fun front(id: String) = (rows[id] ?: 2.0) < 1.5
    val pool = tools.champs.values.filter { it.condition == null && it.cost in 1..3 }
        .sortedWith(compareBy({ it.cost }, { it.id }))
    val early = comp.transition.distinct().take(4).toMutableList()
    val carry = comp.items.keys.firstOrNull().orEmpty()
    val desired = if (front(carry)) 3 else 2
    fun fill(chosen: MutableList<String>, limit: Int, maxCost: Int) {
        while (chosen.size < limit) {
            val candidates = pool.filter { it.cost <= maxCost && it.id !in chosen }
            val preferred = if (limit == 4) candidates.filter { front(it.id) == (chosen.size < desired) } else candidates
            val best = preferred.ifEmpty { candidates }.maxByOrNull { unit ->
                val active = tools.evaluate(chosen + unit.id).active
                val score = if (unit.id in finalIds) 10.0 else 0.0
                score + unit.traits.count { it in traits } * 2.2 - (unit.cost - 1) * .4 +
                    active.size * 6.5 + active.sumOf { it.count } * 1.6
            } ?: break
            chosen.add(best.id)
        }
    }
    fill(early, 4, 2)
    val ready = pool.map { it.id }.toSet()
    val middle = (comp.threeStar + comp.items.keys + finalIds + early).distinct()
        .filter { it in ready }.take(6).toMutableList()
    fill(middle, 6, 3)
    return Transition(early, middle)
}

@Composable
internal fun TransitionHints(comp: Composition, catalog: Catalog, index: LibraryIndex) {
    if (comp.transition.isNotEmpty()) Text("来源过渡：${comp.transition.labels(index)}")
    if (catalog.season != 19) return
    val context = LocalContext.current.applicationContext
    var result by remember(comp, catalog) { mutableStateOf<Transition?>(null) }
    var unavailable by remember(comp, catalog) { mutableStateOf(false) }
    LaunchedEffect(comp, catalog) {
        try {
            val tools = SeasonTools.load(context)
            result = withContext(Dispatchers.Default) { transition(comp, catalog, tools) }
        } catch (_: IOException) {
            unavailable = true
        } catch (_: JSONException) {
            unavailable = true
        } catch (_: IllegalArgumentException) {
            unavailable = true
        }
    }
    if (unavailable) Text("赛季资料不可用，无法推算过渡阵容")
    result?.let {
        if (comp.transition.isEmpty()) Text("4 人口推算：${it.early.labels(index)}")
        Text("6 人口推算：${it.middle.labels(index)}")
    }
}
