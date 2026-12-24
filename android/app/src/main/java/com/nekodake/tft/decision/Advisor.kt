package com.nekodake.tft.decision

/** Stable, UI-free input contract for live strategic recommendations. */
data class AdvisorInput(
    val stage: String? = null,
    val level: Int? = null,
    val gold: Int? = null,
    val health: Int? = null,
    val boardUnits: List<String> = emptyList(),
    val benchUnits: List<String?> = emptyList(),
    val ownedItems: List<String> = emptyList(),
    val equippedItems: Set<String> = emptySet(),
    val rerollableItems: List<String> = emptyList(),
    val candidates: List<CompCandidate> = emptyList(),
    val peerCompIds: Set<String> = emptySet(),
    val customTeamIds: Set<String> = emptySet(),
    val lockedTeam: FormationTarget? = null,
    val augmentChoices: List<String> = emptyList(),
    val activeTraits: Set<String> = emptySet(),
    val emblems: Set<String> = emptySet(),
    val selectedAugments: Set<String> = emptySet(),
    val pace: String = "",
    val shopUnits: List<String?> = emptyList(),
    val augmentOptions: List<AugmentOption> = emptyList(),
    val allowedCompIds: Set<String> = emptySet(),
    val stars: Map<String, Int> = emptyMap(),
    val parts: List<String> = emptyList(),
    val recipes: Map<String, List<String>> = emptyMap(),
    val costs: Map<String, Int> = emptyMap(),
    val ownedOptions: List<AugmentOption> = emptyList(),
    val equippedCopies: List<String> = equippedItems.toList(),
)

data class CompCandidate(
    val id: String,
    val name: String,
    val units: Set<String> = emptySet(),
    val score: Double = 0.0,
    val provider: String? = null,
    val traits: Set<String> = emptySet(),
    val pace: String = "",
    val builds: Map<String, List<String>> = emptyMap(),
    val early: Set<String> = emptySet(),
    val threeStar: Set<String> = emptySet(),
    val required: Set<String> = emptySet(),
    val requiredItems: Set<String> = emptySet(),
    val requirementsUnknown: Boolean = false,
    val recommended: Set<String> = emptySet(),
    val reasons: List<String> = emptyList(),
    val strength: Double = 0.0,
)

data class FormationTarget(val compId: String, val requiredUnits: Map<String, Int>)

data class DecisionSuggestion(
    val topic: String,
    val action: String,
    val rationale: List<String> = emptyList(),
    val status: String = "conditional",
    val targetId: String? = null,
    val confidence: String = "中",
)

enum class RerollPlan { HOLD, STABILIZE, REROLL }

data class LockFormation(
    val compId: String? = null,
    val missingUnits: Int = 0,
    val duplicateUnits: Int = 0,
    val highlightMissing: Boolean = false,
)

data class AugmentOption(
    val id: String,
    val baseScore: Double = 0.0,
    val linkedTraits: Set<String> = emptySet(),
    val linkedUnits: Set<String> = emptySet(),
    val linkedAugments: Set<String> = emptySet(),
    val tags: Set<String> = emptySet(),
    val name: String = id,
    val granted: Set<String> = emptySet(),
)

data class AugmentScore(
    val id: String,
    val score: Double,
    val reasons: List<String> = emptyList(),
)

data class AugmentRecord(
    val stage: String,
    val choices: List<String>,
    val selectedId: String? = null,
    val scores: Map<String, Double> = emptyMap(),
    val corrections: List<String> = emptyList(),
)

data class AdvisorState(
    val suggestions: List<DecisionSuggestion> = emptyList(),
    val augmentRecords: List<AugmentRecord> = emptyList(),
    val customTeamIds: Set<String> = emptySet(),
)

data class AdvisorResult(
    val top3: List<CompCandidate> = emptyList(),
    val openingKeep: Set<String> = emptySet(),
    val lockFormation: LockFormation = LockFormation(),
    val rerollPlan: RerollPlan = RerollPlan.HOLD,
    val rerollCandidates: List<String> = emptyList(),
    val suggestions: List<DecisionSuggestion> = emptyList(),
    val augmentScores: List<AugmentScore> = emptyList(),
    val augmentRecord: AugmentRecord? = null,
    val shopSlots: Set<Int> = emptySet(),
)

class Advisor {
    fun evaluate(input: AdvisorInput): AdvisorResult {
        val ranked = input.candidates.asSequence()
            .filter { input.allowedCompIds.isEmpty() || it.id in input.allowedCompIds }
            .filterNot { it.id in input.peerCompIds }
            .filter { !it.requirementsUnknown }
            .filter { it.required.isEmpty() || it.required.any(input.selectedAugments::contains) }
            .filter { it.requiredItems.isEmpty() || it.requiredItems.all { item -> item in input.ownedItems || item in input.equippedItems } }
            .distinctBy { it.id }
            .map { input.rank(it, input.candidates.any { candidate -> candidate.traits.isNotEmpty() }) }
            .sortedWith(compareByDescending<CompCandidate> { it.score }.thenBy { it.id })
            .toList()
        val top3 = ranked.take(3)
        val locked = input.candidates.firstOrNull { it.id == input.lockedTeam?.compId }
        val focus = locked ?: top3.firstOrNull()
        val shopSlots = input.highlights(focus)
        val earlyTargets = top3.flatMap { it.units + it.early }.toSet()
        val openingKeep = if (input.round > 3) emptySet() else
            input.held.filter { id -> id in input.boardUnits || id in earlyTargets || input.held.count { it == id } >= 2 }.toSet() +
                shopSlots.mapNotNull { input.shopUnits[it] }
        val formation = lockProgress(input.lockedTeam, input.boardUnits + input.benchUnits.filterNotNull())
        val lowHealth = input.health != null && input.health <= 25
        val rerollPlan = when {
            lowHealth && (input.level ?: 0) >= 4 -> RerollPlan.STABILIZE
            (input.gold ?: 0) >= 50 -> RerollPlan.REROLL
            else -> RerollPlan.HOLD
        }
        val needed = focus?.builds?.values?.flatten().orEmpty().without(input.equippedCopies)
        val rerollCandidates = input.rerollableItems.without(input.equippedCopies).without(needed).distinct()
        val options = input.augmentOptions.ifEmpty { input.augmentChoices.map { AugmentOption(it) } }
        val augmentScores = if (options.size == 3 && options.map { it.id }.distinct().size == 3 && options.none { it.id.isBlank() })
            scoreAugments(input.copy(augmentOptions = options, pace = locked?.pace ?: input.pace), locked) else emptyList()
        val augmentRecord = if (augmentScores.isEmpty()) null else AugmentRecord(input.stage.orEmpty(),
            options.map { it.id }, scores = augmentScores.associate { it.id to it.score })
        val suggestions = buildList {
            focus?.let { add(DecisionSuggestion("阵容方向", if (locked == null) "参考「${it.name}」" else "锁定「${it.name}」· 缺 ${formation.missingUnits} 名", it.reasons, targetId = it.id)) }
            if (rerollPlan == RerollPlan.STABILIZE) add(DecisionSuggestion("D牌时机", "低血量先止血", status = "ready"))
            if (rerollCandidates.isNotEmpty()) add(DecisionSuggestion("重铸", "优先重铸非核心闲置装备", targetId = rerollCandidates.first()))
            augmentScores.firstOrNull()?.let { best ->
                val name = options.first { it.id == best.id }.name
                add(DecisionSuggestion("海克斯", "优先比较「$name」${best.score} 分", best.reasons, targetId = best.id))
            }
        }
        return AdvisorResult(top3, openingKeep, formation, rerollPlan, rerollCandidates, suggestions, augmentScores, augmentRecord, shopSlots)
    }

    private fun scoreAugments(input: AdvisorInput, target: CompCandidate?): List<AugmentScore> {
        val low = (input.health ?: 100) in 1..35 && input.stage in setOf("3-2", "4-2")
        val reroll = input.pace.endsWith("reroll")
        val fast = input.pace.startsWith("fast")
        val hasEcon = input.ownedOptions.any { "econ" in it.tags && "combat" !in it.tags } || "DA_HedgeFund" in input.selectedAugments
        val missing = target?.builds?.values?.flatten().orEmpty().without(input.finished)
        val missingParts = missing.flatMap { input.recipes[it].orEmpty() }.without(input.parts)
        val poolTraits = input.candidates.filter { it.id in input.allowedCompIds }.flatMap { it.traits }.toSet()
        return input.augmentOptions.map { option ->
            var delta = 0.0
            val reasons = mutableListOf("阶段基础分 ${option.baseScore}")
            fun adjust(value: Double, reason: String) { delta += value; reasons += reason }
            val id = option.id
            val tags = option.tags
            val forbids = id == "DA_DuplicatorDeal" || "no3" in tags
            val dup = !forbids && ("duplicator" in tags || id.startsWith("DA_HeroicGrabBag"))
            val instant = id == "DA_CommerceCore" || "instant" in tags
            val risk = id == "DA_CursedCrown" || "risk" in tags
            val burst = id == "DA_MoneyMonsoon" || id.startsWith("SYNTH_GOLD_") || "burst" in tags
            val combat = "combat" in tags || "size" in tags || id == "DA_RadiantRascal"
            val econ = !combat && ("econ" in tags || burst || instant || dup || forbids)
            when {
                id in target?.required.orEmpty() -> adjust(1.6, "锁阵必需")
                id in target?.recommended.orEmpty() -> adjust(.85, "阵容推荐")
                option.linkedTraits.isNotEmpty() -> when {
                    option.linkedTraits.any((target?.traits ?: (input.activeTraits + input.emblems))::contains) -> adjust(.85,"契合羁绊或纹章")
                    target != null -> adjust(-1.6,"与锁定阵容羁绊不符")
                    input.allowedCompIds.isNotEmpty() && option.linkedTraits.none(poolTraits::contains) -> adjust(-1.5,"不在推荐池")
                }
            }
            if (option.linkedUnits.any((target?.units ?: (input.held + input.shopUnits.filterNotNull()).toSet())::contains)) adjust(.20,"关联英雄")
            if (option.linkedAugments.any(input.selectedAugments::contains)) adjust(.85,"与已选强化联动")
            if (option.granted.any(missing::contains)) adjust(.50,"补核心装")
            else if (option.granted.any(missingParts::contains)) adjust(if ("random" in tags) .15 else .25,"补装备缺口")
            when {
                reroll && forbids -> adjust(-1.45,"禁止3星，追三阵容慎选")
                reroll && dup -> adjust(if (id.endsWith("PlusPlus") || "double" in tags) .80 else .55,"复制器追三")
                reroll && (instant || "reroll" in tags) -> adjust(.55,"可立即追星")
                fast && forbids -> adjust(.85,"大复制器追高费二星")
                fast && econ && !low && input.stage != "4-2" -> adjust(if (input.pace == "fast9") .95 else .65,"速人口启动金")
            }
            if (low) when {
                risk -> adjust(-.85,"残血慎拿，额外伤害风险")
                combat || "items" in tags -> adjust(.55,"残血优先即战力")
                instant || dup || forbids -> adjust(.25,"当回合追星锁血")
                econ && !burst -> adjust(-.75,"残血慎拿慢经济")
            }
            if (input.stage == "2-1" && target == null && econ) adjust(.35,"经济开局")
            if (input.stage == "4-2") when {
                combat && !(low && risk) -> adjust(.30,"4-2 战力补强")
                econ && !low && ((dup && reroll) || (forbids && fast)) -> adjust(.25,"复制器即时收益")
                econ && !low && instant -> adjust(.15,"立刻搜牌")
                econ && !low && !hasEcon && burst -> adjust(if (input.pace == "fast9") .65 else if (fast || (input.level ?: 10) <= 7) .45 else .15,"补启动金")
                econ && !low && !dup && !forbids -> adjust(-.45,"纯经济偏晚")
            }
            if (hasEcon && econ && !instant && !dup && !forbids) adjust(-.55,"已有经济强化")
            if (hasEcon && combat && !(low && risk)) adjust(.30,"补足战力")
            AugmentScore(id, kotlin.math.round((option.baseScore + delta.coerceIn(-2.2,2.2)) * 100) / 100, reasons)
        }.sortedByDescending { it.score }
    }

    fun recordAugment(record: AugmentRecord): AugmentRecord =
        record.copy(choices = record.choices.distinct())

    fun correctAugment(record: AugmentRecord, selectedId: String?, reason: String): AugmentRecord =
        record.copy(selectedId = selectedId, corrections = record.corrections + reason)

    fun resetMatch(state: AdvisorState): AdvisorState =
        state.copy(suggestions = emptyList(), augmentRecords = emptyList())

    private fun lockProgress(target: FormationTarget?, observed: List<String>): LockFormation {
        if (target == null) return LockFormation()
        val counts = observed.groupingBy { it }.eachCount()
        val missing = target.requiredUnits.entries.sumOf { (unit, count) ->
            (count - (counts[unit] ?: 0)).coerceAtLeast(0)
        }
        val duplicates = counts.entries.sumOf { (unit, count) ->
            (count - (target.requiredUnits[unit] ?: 0)).coerceAtLeast(0)
        }
        return LockFormation(target.compId, missing, duplicates, missing > 0)
    }
}
