package com.nekodake.tft.season

import java.io.File
import org.junit.Assert.*
import org.junit.Test

class SeasonTest {
    private val rules = SeasonTools.parse(File("src/main/assets/s19_mechanics.json").readText())

    @Test fun artifactData() {
        val profiles = parseProfiles(File("src/main/assets/season_artifacts.json").readText())
        assertEquals(32, profiles.size)
        assertEquals("tank", profiles.getValue("DA_Artifact_VoidGauntlet").role)
        assertEquals("carry_ap", profiles.getValue("DA_Artifact_EternalPact").role)
        val row = artifactPlacement(listOf(100, 0, 0, 0, 0, 0, 0, 0))
        assertEquals(2.75, row.avg, 0.001)
        assertEquals("S", row.tier)
    }

    @Test fun realPack() {
        assertEquals(40, rules.groups.size)
        assertEquals(32, rules.unlocks().size)
        rules.groups.forEach { group ->
            assertTrue(group in rules.match(group.units + SONA))
            assertEquals(3, rules.report(group.units).opener.size)
        }
        assertTrue(rules.match(listOf("unknown")).isEmpty())
        assertEquals(SMEECH, rules.unlocks("sMeEcH", 7).single().id)
        assertTrue(rules.unlocks("非单人").any { it.id == SMEECH })
        assertTrue(rules.unlocks("史密奇", 1).isEmpty())
    }

    @Test fun traitsAndEmblems() {
        val board = listOf("DA_Taric19", "DA_Taric19", "DA_DrMundo19", SONA)
        val base = rules.evaluate(board, collab = board.toSet())
        assertEquals(1, base.counts["DA_Juggernaut19"])
        assertEquals(3, base.counts[COLLAB])
        assertTrue(base.unique.any { it.id == "DA_DrMundo19_UniqueTrait" })
        assertTrue(base.active.none { it.trait.unique })
        val extra = rules.evaluate(board, mapOf("DA_Juggernaut19" to 1, "invalid" to 4))
        assertEquals(2, extra.counts["DA_Juggernaut19"])
        assertFalse("invalid" in extra.counts)
    }

    @Test fun solveBeforeBuyingSmeech() {
        val eight = rules.traits.values.filter { it.counted && it.id != "DA_Heartsteel19" }
            .take(8).associate { it.id to it.min }
        val solve = rules.solve(listOf(SMEECH), 8, eight)
        assertEquals(8, solve.base.active.size)
        assertTrue(solve.hadSmeech)
        assertEquals(1, solve.solutions.first().gold)
        assertTrue(solve.solutions.first().drop.isEmpty())
        assertTrue(solve.solutions.all { sol -> sol.add.none { rules.champs.getValue(it).condition != null } })
        assertTrue(rules.solve(emptyList(), 9, eight + ("DA_Heartsteel19" to 1)).base.ready)
        assertTrue(rules.solve(emptyList(), 9).solutions.isEmpty())
    }

    @Test fun upstream431004() {
        val board = listOf("Galio", "Jhin", "KSante", "Lucian", "Mel", "Nasus", "Smeech", "Thresh", "Vladimir").map { "DA_${it}19" }
        val result = rules.solve(board).solutions.take(3)
        assertEquals(listOf(3, 4, 3), result.map { it.gold })
        assertEquals(listOf(listOf("DA_Senna19"), listOf("DA_Xayah19"), listOf("DA_Jax19", "DA_Ziggs19")), result.map { it.add })
        assertEquals(listOf("DA_Nasus19"), result.last().drop)
    }

    @Test fun groupOneWithoutStats() {
        val report = rules.report(rules.groups.first { it.id == 1 }.units)
        assertEquals(67, report.score)
        assertEquals("A", report.grade)
        assertEquals(setOf("DA_Taric19", "DA_Camille19", "DA_Ezreal19"), report.opener.toSet())
    }

    @Test fun greyAndOverflowFromUpstreamAudit() {
        val grey = rules.infer(mapOf(
            "DA_Bodyguard19" to 2, "DA_TrueDamage19" to 1, "DA_Juggernaut19" to 1,
            "DA_Prodigy19" to 1, "DA_EDM19" to 1, "DA_Swiftstriker19" to 1,
        ), level = 3, inactive = setOf("DA_TrueDamage19"))
        assertEquals("inactive_2of3", grey.mode)
        assertEquals(setOf("DA_Ekko19", "DA_Kennen19", "DA_Jax19"), grey.certain)

        val overflow = rules.infer(mapOf(
            "DA_Juggernaut19" to 4, "DA_IonicSpark19" to 4, "DA_Frontman19" to 2,
            "DA_Arcanist19" to 2, "DA_Illbeats19" to 1, "DA_Swiftstriker19" to 1,
            "DA_Hitmaker19" to 1, COLLAB to 1,
        ), level = 7)
        assertEquals("overflow", overflow.mode)
        assertTrue(overflow.certain.containsAll(setOf("DA_Jinx19", "DA_Annie19", "DA_Braum19")))
    }

    @Test fun kdaStarsAndSeraphine() {
        val kda = rules.infer(mapOf("DA_KDA19" to 3, "DA_Trickshot19" to 1))
        assertEquals("kda_star", kda.mode)
        assertEquals(setOf("DA_Kaisa19"), kda.certain)
        val singer = rules.infer(mapOf("DA_Seraphine19_RisingStarTrait" to 1))
        assertEquals(setOf("DA_Seraphine19_Indie"), singer.certain)
    }
}
