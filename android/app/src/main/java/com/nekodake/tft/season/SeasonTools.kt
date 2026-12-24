package com.nekodake.tft.season

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

const val SMEECH = "DA_Smeech19"
const val SONA = "DA_Sona19"
const val COLLAB = "DA_Collab19"
internal const val KDA = "DA_KDA19"

data class SeasonTrait(val id: String, val name: String, val min: Int, val thresholds: List<Int>,
                       val unique: Boolean, val counted: Boolean)
data class SeasonUnit(val id: String, val name: String, val english: String, val cost: Int,
                      val traits: List<String>, val condition: String?, val level: Int?)
data class CollabGroup(val id: Int, val units: List<String>)
data class Band(val id: String, val name: String, val note: String)
data class Progress(val trait: SeasonTrait, val count: Int) {
    val id get() = trait.id
    val tier get() = trait.thresholds.lastOrNull { it <= count } ?: 0
}
data class Evaluation(val units: List<String>, val counts: Map<String, Int>, val active: List<Progress>,
                      val pending: List<Progress>, val unique: List<Progress>) {
    val ready get() = active.size >= 9
}

class SeasonTools private constructor(
    val champs: Map<String, SeasonUnit>, val traits: Map<String, SeasonTrait>,
    val groups: List<CollabGroup>, val bands: List<Band>,
) {
    companion object {
        @Volatile private var bundled: SeasonTools? = null

        suspend fun load(context: Context): SeasonTools = bundled ?: withContext(Dispatchers.IO) {
            synchronized(this@Companion) {
                bundled ?: context.assets.open("s19_mechanics.json").bufferedReader().use {
                    parse(it.readText()).also { parsed -> bundled = parsed }
                }
            }
        }

        fun parse(json: String): SeasonTools {
            val root = JSONObject(json)
            require(root.getInt("season") == 19)
            fun JSONArray.ids() = List(length()) { getString(it) }
            fun JSONArray.rows() = List(length()) { getJSONObject(it) }
            val traits = root.getJSONObject("traits")
            val champs = root.getJSONObject("champions")
            val rules = traits.keys().asSequence().associateWith { id ->
                val t = traits.getJSONObject(id)
                val steps = t.getJSONArray("breakpoints")
                SeasonTrait(id, t.getString("name"), t.getInt("min_units"), List(steps.length()) { steps.getInt(it) },
                    t.getBoolean("is_unique"), t.getBoolean("counts_for_smeech"))
            }
            val units = champs.keys().asSequence().associateWith { id ->
                val c = champs.getJSONObject(id)
                val unlock = c.optJSONObject("unlock")
                SeasonUnit(id, c.getString("name"), c.optString("en_name", id), c.getInt("cost"),
                    c.getJSONArray("traits").ids(), unlock?.optString("condition"),
                    unlock?.optInt("level_required")?.takeIf { it > 0 })
            }
            val groups = root.getJSONArray("collab_groups").rows().map {
                CollabGroup(it.getInt("id"), it.getJSONArray("units").ids())
            }
            val bands = root.getJSONArray("sona_bands").rows().map {
                Band(it.getString("id"), it.getString("name"), it.getString("note"))
            }
            require(units.isNotEmpty() && rules.isNotEmpty() && groups.isNotEmpty() && bands.isNotEmpty())
            return SeasonTools(units, rules, groups, bands)
        }
    }

    fun names(ids: Iterable<String>) = ids.joinToString("、") { champs[it]?.name ?: it }
    fun traitNames(ids: Iterable<String>) = ids.mapNotNull { traits[it]?.name }.joinToString("、")

    fun match(selected: List<String>): List<CollabGroup> {
        val wanted = selected.toSet() - SONA
        return groups.filter { it.units.containsAll(wanted) }
    }

    fun unlocks(query: String = "", cost: Int? = null, averages: Map<String, Double> = emptyMap()) =
        champs.values.filter { c ->
            c.condition != null && (cost == null || cost == c.cost) &&
                "${c.name} ${c.english} ${traitNames(c.traits)} ${c.condition}".contains(query.trim(), true)
        }.sortedWith(compareByDescending<SeasonUnit> { it.cost }.thenBy { averages[it.id] ?: 9.9 }.thenBy { it.name })

    internal fun resolved(c: SeasonUnit, collab: Set<String>) =
        if ((c.id == SONA || c.id in collab) && COLLAB !in c.traits) c.traits + COLLAB else c.traits

    fun evaluate(board: List<String>, emblems: Map<String, Int> = emptyMap(), collab: Set<String> = emptySet()): Evaluation {
        val units = board.distinct().filter { it in champs }
        val counts = units.flatMap { resolved(champs.getValue(it), collab) }.filter { it in traits }
            .groupingBy { it }.eachCount().toMutableMap()
        for ((id, n) in emblems) if (id in traits && n > 0) counts[id] = (counts[id] ?: 0) + n
        val all = counts.map { (id, n) -> Progress(traits.getValue(id), n) }
        val eligible = all.filter { !it.trait.unique && it.trait.counted }
        val byMin = compareBy<Progress>({ it.trait.min }, { it.trait.name })
        return Evaluation(units, counts,
            eligible.filter { it.count >= it.trait.min }.sortedWith(compareByDescending<Progress> { it.count }.then(byMin)),
            eligible.filter { it.count == it.trait.min - 1 }.sortedWith(byMin),
            all.filter { it.trait.unique }.sortedBy { it.trait.name })
    }
}

// Lexicographic index order matches itertools.combinations, including tie-breaking.
internal fun <T> List<T>.combinations(k: Int): Sequence<List<T>> = sequence {
    if (k !in 1..size) return@sequence
    val index = IntArray(k) { it }
    while (true) {
        yield(index.map { get(it) })
        var i = k - 1
        while (i >= 0 && index[i] == size - k + i) i--
        if (i < 0) break
        index[i]++
        for (j in i + 1 until k) index[j] = index[j - 1] + 1
    }
}
