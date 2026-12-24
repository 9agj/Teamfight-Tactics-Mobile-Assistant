package com.nekodake.tft.decision

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdvisorTest {
    private val advisor = Advisor()

    @Test
    fun top3_excludesPeerAndKeepsCustomPool() {
        val input = AdvisorInput(
            stage = "2-1",
            level = 4,
            gold = 12,
            boardUnits = listOf("sett", "taric"),
            benchUnits = listOf("sett", "gnar", null),
            ownedItems = listOf("sword"),
            candidates = listOf(
                CompCandidate("a", "A", setOf("sett"), score = 92.0),
                CompCandidate("b", "B", setOf("taric"), score = 89.0),
                CompCandidate("c", "C", setOf("gnar"), score = 87.0),
                CompCandidate("d", "D", setOf("zed"), score = 86.0),
            ),
            peerCompIds = setOf("a"),
            customTeamIds = setOf("custom-1"),
        )

        val result = advisor.evaluate(input)

        assertEquals(listOf("b", "c", "d"), result.top3.map { it.id })
        assertTrue(result.openingKeep.contains("sett"))
        assertTrue(result.openingKeep.contains("gnar"))
    }

    @Test
    fun duplicateUnitsAreCountedOnceForFormationAndStopHighlightAtTarget() {
        val input = AdvisorInput(
            stage = "3-2",
            level = 6,
            gold = 30,
            boardUnits = listOf("sett", "sett", "taric"),
            benchUnits = emptyList(),
            lockedTeam = FormationTarget("comp", mapOf("sett" to 2, "taric" to 1)),
        )

        val result = advisor.evaluate(input)

        assertEquals(0, result.lockFormation.missingUnits)
        assertFalse(result.lockFormation.highlightMissing)
    }

    @Test
    fun lowHealthPrefersStabilizeAndRerollDoesNotSuggestEquippedItem() {
        val input = AdvisorInput(
            stage = "4-2",
            level = 7,
            gold = 24,
            health = 18,
            boardUnits = listOf("sett", "taric"),
            ownedItems = listOf("sword", "bow"),
            equippedItems = setOf("sword"),
            rerollableItems = listOf("sword", "bow", "rod"),
        )

        val result = advisor.evaluate(input)

        assertEquals(RerollPlan.STABILIZE, result.rerollPlan)
        assertEquals(listOf("bow", "rod"), result.rerollCandidates)
    }

    @Test
    fun augmentScoresUseTraitsEmblemsSelectedAugmentsAndShop() {
        val input = AdvisorInput(
            stage = "3-2",
            level = 6,
            gold = 30,
            boardUnits = listOf("sett"),
            activeTraits = setOf("bruiser"),
            emblems = setOf("bruiser"),
            selectedAugments = setOf("econ-core"),
            shopUnits = listOf("taric", null, "sett"),
            augmentOptions = listOf(
                AugmentOption("combat", baseScore = 5.0, linkedTraits = setOf("bruiser")),
                AugmentOption("econ", baseScore = 7.0, linkedAugments = setOf("econ-core")),
                AugmentOption("shop", baseScore = 4.0, linkedUnits = setOf("taric")),
            ),
        )

        val result = advisor.evaluate(input)

        assertEquals("econ", result.augmentScores.maxBy { it.score }.id)
        assertTrue(result.augmentScores.first { it.id == "combat" }.reasons.isNotEmpty())
        assertEquals(null, result.augmentRecord?.selectedId)
        assertEquals(3, result.augmentRecord!!.scores.size)
    }

    @Test fun liveBoardChangesRankingAndPreservesShopIndices() {
        val a = CompCandidate("custom:a", "A", setOf("a"), traits = setOf("rock"))
        val b = CompCandidate("b", "B", setOf("b"), traits = setOf("soul"))
        val base = AdvisorInput(stage = "3-2", candidates = listOf(a,b), boardUnits = listOf("a"),
            shopUnits = listOf(null,"a",null,"b"))
        assertEquals("custom:a", advisor.evaluate(base).top3.first().id)
        val changed = base.copy(boardUnits = listOf("b"), emblems = setOf("soul"), stars = mapOf("b" to 2))
        assertEquals("b", advisor.evaluate(changed).top3.first().id)
        assertFalse(3 in advisor.evaluate(changed).shopSlots)
        assertTrue(advisor.evaluate(base.copy(allowedCompIds = setOf("custom:a"), peerCompIds = setOf("custom:a"))).top3.isEmpty())
    }

    @Test fun duplicatorRiskAndInstantPower() {
        fun score(pace: String, hp: Int, vararg ids: String) = advisor.evaluate(AdvisorInput(stage = "4-2", health = hp,
            lockedTeam = FormationTarget("q",emptyMap()), candidates = listOf(CompCandidate("q","Q", pace = pace)),
            augmentOptions = ids.map { AugmentOption(it,3.0) })).augmentScores.associateBy { it.id }
        val deal = "DA_DuplicatorDeal"
        val grab = "DA_HeroicGrabBagPlusPlus"
        val rr = score("low_reroll",62,deal,grab,"DA_Staffsmith")
        assertTrue(rr.getValue(grab).score > rr.getValue("DA_Staffsmith").score + 0.5)
        assertTrue(score("fast9",62,deal,grab,"x").getValue(deal).score > rr.getValue(deal).score + 1.5)
        val low = score("low_reroll",22,"DA_CursedCrown","DA_CommerceCore","DA_PlotArmor")
        assertTrue(low.getValue("DA_CommerceCore").score > low.getValue("DA_CursedCrown").score + 1.5)
    }

    @Test
    fun augmentScoreRecordCanBeCorrectedAndRetainsChoices() {
        val first = advisor.recordAugment(
            AugmentRecord("4-2", listOf("econ", "combat", "utility"), selectedId = "econ", scores = mapOf("econ" to 8.0))
        )
        val corrected = advisor.correctAugment(first, selectedId = "combat", reason = "OCR chose wrong card")

        assertEquals(listOf("econ", "combat", "utility"), corrected.choices)
        assertEquals("combat", corrected.selectedId)
        assertTrue(corrected.corrections.single().contains("OCR chose wrong card"))
    }

    @Test
    fun resetClearsSuggestionsAndAugmentsButPreservesCustomTeams() {
        val state = AdvisorState(
            suggestions = listOf(DecisionSuggestion("阵容方向", "A")),
            augmentRecords = listOf(AugmentRecord("2-1", listOf("a"), "a")),
            customTeamIds = setOf("mine"),
        )

        val reset = advisor.resetMatch(state)

        assertTrue(reset.suggestions.isEmpty())
        assertTrue(reset.augmentRecords.isEmpty())
        assertEquals(setOf("mine"), reset.customTeamIds)
    }
}
