package com.nekodake.tft.library

import org.junit.Assert.assertEquals
import org.junit.Test

class GearTest {
    private val gear = Gear(mapOf(
        "A" to listOf("x", "y"), "B" to listOf("x", "z"),
        "C" to listOf("y", "w"), "D" to listOf("x", "x")
    ))

    @Test fun sharedPart() {
        val result = gear.plan(listOf("A", "B"), listOf("x", "y", "z"))
        assertEquals(1, result.craftableCount)
        assertEquals(listOf("A", "B"), result.options)
        assertEquals(mapOf("x" to 1), result.missing)
        assertEquals("x", result.priority.first())
    }

    @Test fun preferTwoCraftsOverOne() {
        val result = gear.plan(listOf("A", "B", "C"), listOf("x", "y", "w", "z"))
        assertEquals(listOf("B", "C"), result.crafts)
        assertEquals(emptyList<String>(), result.remaining)
    }

    @Test fun duplicatesAndOwned() {
        val result = gear.plan(listOf("D", "D", "D"), listOf("x", "x", "x"), listOf("D"))
        assertEquals(listOf("D"), result.crafts)
        assertEquals(listOf("x"), result.remaining)
        assertEquals(mapOf("x" to 1), result.missing)
        assertEquals(0, gear.plan(listOf("D"), listOf("x")).craftableCount)
    }

    @Test fun unknownNotFree() {
        val result = gear.plan(listOf("?", "?"), emptyList(), listOf("?"))
        assertEquals(listOf("?"), result.unknown)
        assertEquals(0, result.craftableCount)
    }

    @Test fun substituteUsesSparePartsOnly() {
        val result = gear.plan(listOf("A", "D"), listOf("x", "y", "w", "y"))
        assertEquals(listOf("C"), gear.alternatives(listOf("B", "C"), result.remaining))
    }

    @Test fun exactBeforeUtilityAndNeverTwice() {
        val wanted = listOf("DA_LastWhisper", "DA_Evenshroud")
        val held = listOf("DA_Evenshroud")
        assertEquals(listOf("DA_LastWhisper"), gear.plan(wanted, emptyList(), held).outstanding)
        assertEquals(listOf("DA_LastWhisper" to "DA_Evenshroud"),
            gear.plan(wanted.take(1), emptyList(), held).credited)
    }

    @Test fun protectedCoreHasNoUnrelatedSwaps() {
        val recipes = listOf("DA_InfinityEdge", "DA_WarmogsArmor", "DA_HandOfJustice").associateWith { listOf("x", "y") }
        val swaps = swaps(listOf("DA_InfinityEdge"), recipes.keys.toList(), recipes)
        assertEquals(listOf(Swap("DA_InfinityEdge", "DA_HandOfJustice", true)), swaps)
    }

    @Test fun instantSlamAndRolePriority() {
        val result = gear.plan(listOf("A", "C"), listOf("x"), roles = listOf("主C", "主坦"))
        assertEquals("y", result.priority.first())
        assertEquals("A", result.instant["y"])
        assertEquals(2, result.missing["y"])
    }
}
