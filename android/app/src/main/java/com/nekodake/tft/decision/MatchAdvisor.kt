package com.nekodake.tft.decision

import com.nekodake.tft.MatchSnapshot
import com.nekodake.tft.data.Catalog
import com.nekodake.tft.data.Composition

/** Cache the catalog-dependent indexes, never the previous match's observed state. */
class MatchAdvisor(private val catalog: Catalog? = null) {
    private val advisor = Advisor()
    private val champions = catalog?.champions.orEmpty().associateBy { it.id }
    private val items = catalog?.items.orEmpty().associateBy { it.id }
    private val augments = catalog?.augments.orEmpty().associateBy { it.id }
    private val traits = catalog?.traits.orEmpty().associate { it.id to it.nameZh }
    private val recipes = if (catalog?.recipes.orEmpty().isNotEmpty()) catalog!!.recipes else items.mapValues { it.value.components }
    private val costs = champions.mapValues { it.value.cost }
    private fun trait(id: String) = traits[id] ?: items[id]?.nameZh?.removeSuffix("纹章") ?: id.removeSuffix("纹章")
    private fun candidate(comp: Composition, goal: String): CompCandidate {
        val units = comp.champions.filter(String::isNotBlank).toSet()
        val unitTraits = units.flatMap { champions[it]?.traits.orEmpty() }.map(::trait)
        val linked = unitTraits.groupingBy { it }.eachCount().filter { (name, n) -> n >= 2 || name in comp.name }.keys
        val pace = when (comp.pace.lowercase().replace(" ", "")) {
            "lvl5", "lvl6", "5级赌狗", "6级赌狗", "low_reroll" -> "low_reroll"
            "lvl7", "7级赌狗", "mid_reroll" -> "mid_reroll"
            "fast9", "速9" -> "fast9"
            "fast8", "速8" -> "fast8"
            else -> when (comp.threeStar.mapNotNull(costs::get).minOrNull()) {
                1,2 -> "low_reroll"
                3 -> "mid_reroll"
                else -> comp.pace
            }
        }
        val placement = comp.meta?.avgPlace?.let { ((8 - it) / 5).coerceIn(0.0,1.0) }
        val metric = when (goal) {
            "placement" -> placement
            "top4" -> comp.meta?.top4Rate
            else -> comp.meta?.winRate
        }
        return CompCandidate(comp.id, comp.name, units, metric ?: placement ?: 0.0, comp.source.name,
            linked, pace, builds = comp.items, early = comp.transition.toSet(), threeStar = comp.threeStar.toSet(),
            required = comp.requiredAugments.toSet(), recommended = comp.recommendedAugments.toSet(),
            requiredItems = comp.requiredItems.toSet(), requirementsUnknown = comp.requirementsUnknown,
            strength = placement ?: 0.0)
    }

    private val defaultPool = catalog?.comps.orEmpty().map { candidate(it, "win") }

    private fun option(id: String, stage: String): AugmentOption {
        val a = augments[id]
        val tier = a?.tiers?.get(stage) ?: a?.tiers?.get("All")
        val text = a?.let { it.nameZh + it.description }.orEmpty()
        val tags = a?.tags.orEmpty().map { it.lowercase() }.toMutableSet()
        if ("复制器" in text) tags += "duplicator"
        if ("2个" in text || "2 个" in text) tags += "double"
        if ("无法升至3星" in text || "无法升至三星" in text) tags += "no3"
        if ("随机" in text) tags += "random"
        if ("人口" in text || "队伍规模" in text) tags += "size"
        if ("刷新" in text || "掷骰" in text) tags += "reroll"
        if ("立即" in text && "刷新" in text) tags += "instant"
        if ("金币" in text && tags.isEmpty()) tags += "econ"
        if ("双倍" in text && "伤害" in text && "弈手" in text) tags += "risk"
        val linked = traits.values.filter { it.isNotBlank() && it in text }.toMutableSet()
        if (id == "DA_Classical19_CombatAugment") linked += "古典乐"
        val score = when (tier?.uppercase()) { "S" -> 4.0; "A" -> 3.0; "B" -> 2.0; "C" -> 1.0; else -> 0.0 }
        return AugmentOption(id, score, linked,
            champions.filterValues { it.nameZh.isNotBlank() && it.nameZh in text }.keys,
            tags = tags, name = a?.nameZh ?: id,
            granted = items.filterValues { it.nameZh.isNotBlank() && it.nameZh in text }.keys)
    }

    fun evaluate(snapshot: MatchSnapshot, catalog: Catalog): AdvisorResult = MatchAdvisor(catalog).evaluate(snapshot)

    fun evaluate(snapshot: MatchSnapshot, goal: String = "win"): AdvisorResult {
        val custom = snapshot.customTeams.map { team ->
            val board = team.board.filterNotNull()
            candidate(Composition(id = team.id, name = team.name, pace = team.pace,
                champions = (team.unitIds + board.mapNotNull { it.unitId }).distinct(),
                transition = team.earlyBoard.mapNotNull { it?.unitId },
                items = board.mapNotNull { slot -> slot.unitId?.let { it to slot.itemIds } }.toMap(),
                threeStar = board.filter { it.stars >= 3 }.mapNotNull { it.unitId }), goal)
        }
        val pool = if (goal == "win") defaultPool else catalog?.comps.orEmpty().map { candidate(it,goal) }
        val candidates = pool + custom.filter { it.id in snapshot.recommendedPool || it.id == snapshot.lockedTeamId }
        val target = candidates.firstOrNull { it.id == snapshot.lockedTeamId }
        val board = snapshot.board.filterNotNull()
        val equipped = board.flatMap { it.itemIds }
        val owned = snapshot.ownedItems
        val emblems = snapshot.emblems.filterValues { it > 0 }.keys.map(::trait).toMutableSet()
        (owned + equipped).filter { items[it]?.nameZh?.endsWith("纹章") == true }.mapTo(emblems, ::trait)
        val stars = board.groupBy { it.unitId.orEmpty() }.mapValues { (_, slots) -> slots.maxOf { it.stars } }
        return advisor.evaluate(AdvisorInput(stage = snapshot.phase, level = snapshot.level, gold = snapshot.gold,
            health = snapshot.health, boardUnits = snapshot.boardIds, benchUnits = snapshot.bench,
            ownedItems = owned, equippedItems = equipped.toSet(), equippedCopies = equipped,
            rerollableItems = (owned + equipped).filter { recipes[it]?.size == 2 },
            candidates = candidates, peerCompIds = snapshot.peers, allowedCompIds = snapshot.recommendedPool,
            customTeamIds = custom.map { it.id }.toSet(),
            lockedTeam = target?.let { FormationTarget(it.id,it.units.associateWith { 1 }) },
            augmentChoices = snapshot.choices, augmentOptions = snapshot.choices.map { option(it,snapshot.phase) },
            activeTraits = snapshot.traits.filterValues { it > 0 }.keys.map(::trait).toSet(), emblems = emblems,
            selectedAugments = snapshot.augments.toSet(), ownedOptions = snapshot.augments.map { option(it,snapshot.phase) },
            shopUnits = snapshot.shop, stars = stars, parts = snapshot.ownedParts, recipes = recipes, costs = costs))
    }
}
