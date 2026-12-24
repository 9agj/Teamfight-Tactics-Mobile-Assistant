package com.nekodake.tft.library

import com.nekodake.tft.data.Catalog
import com.nekodake.tft.data.CatalogSource
import com.nekodake.tft.data.Composition
import com.nekodake.tft.data.MetaStats

enum class Source(val label: String) { META("MetaTFT"), ACADEMY("TFT Academy"), CUSTOM("我的阵容") }
enum class Goal(val label: String) { WIN("吃鸡"), TOP4("前四"), BALANCED("均衡") }

data class Entry(
    val comp: Composition, val source: Source, val tier: String, val terms: String,
    val options: List<String> = emptyList(), val hits: Int = 0,
)

private data class Adjusted(val avg: Double, val top4: Double, val win: Double)

private fun MetaStats.adjusted(): Adjusted? {
    val avg = avgPlace ?: return null
    val top = top4Rate ?: return null
    val win = winRate ?: return null
    if (count < 1000 || avg !in 1.0..8.0 || top !in 0.0..1.0 || win !in 0.0..top) return null
    val weight = count / (count + 1000.0)
    return Adjusted(weight * avg + (1 - weight) * 4.5, weight * top + (1 - weight) * .5,
        weight * win + (1 - weight) * .125)
}

private fun String.normalized() = lowercase().filter(Char::isLetterOrDigit)

class LibraryIndex(catalog: Catalog, custom: List<Composition> = emptyList()) {
    private val champions = catalog.champions.associateBy { it.id }
    private val traits = catalog.traits.associateBy { it.id }
    private val items = catalog.items.associateBy { it.id }
    val recipes = (items.mapValues { it.value.components } + catalog.recipes)
        .filterValues { it.size == 2 && it.none(String::isBlank) }
    val parts = recipes.values.flatten().distinct()
    val gear = Gear(recipes)
    private val academy = catalog.academy.associateBy { it.compositionId }
    private val tiers = mapOf("S" to 1.0, "A" to .8, "B" to .55, "X" to .55, "C" to .2)

    fun name(id: String): String = champions[id]?.nameZh ?: items[id]?.nameZh ?: traits[id]?.nameZh ?: id

    private fun entry(comp: Composition, source: Source): Entry {
        val terms = buildList {
            addAll(listOf(comp.name, comp.nameEn, comp.guide, comp.pace))
            addAll(comp.conditions)
            for (id in comp.champions) {
                add(id); add(name(id)); add(champions[id]?.nameEn.orEmpty())
                for (trait in champions[id]?.traits.orEmpty()) {
                    add(trait); add(name(trait)); add(traits[trait]?.nameEn.orEmpty())
                }
            }
            for (item in (comp.items.values + comp.choices.values).flatten().distinct()) {
                for (id in recipes[item].orEmpty() + item) {
                    add(id); add(name(id)); add(items[id]?.nameEn.orEmpty())
                }
            }
        }.joinToString(" ") { it.normalized() }
        return Entry(comp, source, academy[comp.id]?.tier.orEmpty(), terms)
    }

    val entries = catalog.comps.filter { it.champions.isNotEmpty() }.map {
        entry(it, if (it.source == CatalogSource.ACADEMY || it.id in academy) Source.ACADEMY else Source.META)
    } + custom.filter { it.champions.isNotEmpty() }.map { entry(it, Source.CUSTOM) }
    private val adjusted = entries.filter { it.source == Source.META }.mapNotNull { row ->
        row.comp.meta?.adjusted()?.let { row.comp.id to it }
    }.toMap()

    // Percentiles count strictly better rows. Ties have identical strength.
    private val strengths = adjusted.mapValues { (_, value) ->
        fun rank(better: (Adjusted) -> Boolean) =
            1.0 - adjusted.values.count(better).toDouble() / maxOf(1, adjusted.size - 1)
        val placement = rank { it.avg < value.avg }
        val top = rank { it.top4 > value.top4 }
        val win = rank { it.win > value.win }
        mapOf(Goal.WIN to win, Goal.TOP4 to top, Goal.BALANCED to .60 * placement + .25 * top + .15 * win)
    }

    fun search(
        source: Source = Source.META, goal: Goal = Goal.WIN, query: String = "", all: Boolean = false,
        pool: Set<String>? = null, held: List<String> = emptyList(), owned: List<String> = emptyList(),
        board: Set<String> = emptySet(),
    ): List<Entry> {
        val tokens = query.split(Regex("\\s+")).map { it.normalized() }.filter { it.isNotEmpty() }
        val matches = entries.filter { row ->
            val id = row.comp.id
            row.source == source && (pool == null || id in pool) && tokens.all { it in row.terms } &&
                (all || when (source) {
                    Source.META -> (adjusted[id]?.avg ?: 9.0) < 4.5
                    Source.ACADEMY -> tokens.isNotEmpty() || row.tier in listOf("S", "A", "B", "X")
                    Source.CUSTOM -> true
                })
        }
        var ranked = when (source) {
            Source.CUSTOM -> matches
            Source.ACADEMY -> matches.sortedByDescending { tiers[it.tier] ?: 0.0 }
            Source.META -> matches.sortedWith(compareByDescending<Entry> { strengths[it.comp.id]?.get(goal) }
                .thenByDescending { if (it.comp.id in adjusted) it.comp.meta?.count else 0 }
                .thenBy { if (it.comp.id in adjusted) it.comp.id else "" })
        }
        if (held.isNotEmpty() || owned.isNotEmpty()) {
            ranked = ranked.map { row ->
                val targets = row.comp.items.values.flatMap { it.take(3) }.toMutableList()
                val finished = owned.count { targets.remove(it) }
                val options = targets.distinct().filterNot { it.contains("emblem", true) }
                val required = options.flatMap { recipes[it].orEmpty() }.toMutableList()
                row.copy(options = gear.alternatives(options, held),
                    hits = held.count { required.remove(it) } + finished * 2)
            }.sortedWith(compareByDescending<Entry> { it.options.size }.thenByDescending { it.hits })
        }
        if (board.isNotEmpty()) ranked = ranked.sortedByDescending { it.comp.champions.intersect(board).size }
        return if (all) ranked else ranked.take(15)
    }
}
