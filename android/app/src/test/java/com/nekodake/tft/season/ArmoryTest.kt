package com.nekodake.tft.season

import com.nekodake.tft.data.Catalog
import com.nekodake.tft.data.Composition
import com.nekodake.tft.data.Item
import java.io.File
import org.junit.Assert.*
import org.junit.Test

class ArmoryTest {
    private val radiant = parseRadiants(File("src/main/assets/season_radiant.json").readText())
    private val bow = "DA_Component_RecurveBow"
    private val rod = "DA_Component_NeedlesslyLargeRod"
    private val catalog = Catalog("v", 19, "19.2", "", items = listOf(Item(bow, "弓"), Item(rod, "棒"),
        Item("DA_GuinsoosRageblade", "羊刀", components = listOf(rod, bow))))

    @Test fun lotusAndSlotPreservation() {
        val options = listOf("DA_JeweledGauntletRadiant", "", "DA_SpearOfShojinRadiant", "", "DA_GargoyleStoneplate_Radiant")
        val rows = rankArmory(catalog, options, radiant, emptyList(), augments = listOf("DA_JeweledLotus_II"))
        assertEquals(listOf(4, 2, 0), rows.map { it.slot })
        assertTrue(rows.last().summary.contains("珠光莲花"))
    }

    @Test fun lockedRolesAndArtifactSynergy() {
        val profiles = parseProfiles(File("src/main/assets/season_artifacts.json").readText())
        val pact = "DA_Artifact_EternalPact"
        val glove = "DA_Artifact_VoidGauntlet"
        val mel = "DA_Mel19"
        val mundo = "DA_DrMundo19"
        val comp = Composition("locked", "锁阵", champions = listOf(mundo, mel),
            roles = mapOf(mundo to "主坦", mel to "主C"),
            items = mapOf(mundo to listOf("DA_WarmogsArmor"), mel to listOf("DA_SpearOfShojin")))
        val data = catalog.copy(items = catalog.items + listOf(Item(pact, "契约"), Item(glove, "护手")), comps = listOf(comp))
        val rows = artifacts(data, profiles, comp.id, listOf("DA_RabadonsDeathcap"))
        assertEquals(mel, rows.first { it.item.id == pact }.locked?.holder)
        assertEquals(mundo, rows.first { it.item.id == glove }.locked?.holder)
        val ranked = rankArmory(data, listOf(glove, pact), radiant, rows, locked = comp.id)
        assertEquals(pact, ranked.first().id)
        assertTrue(ranked.first().summary.contains("联动"))
    }

    @Test fun componentPairsWithBench() {
        val rows = rankArmory(catalog, listOf(bow, rod), radiant, emptyList(), parts = listOf(bow))
        assertEquals(rod, rows.first().id)
        assertEquals(1.57, rows.first().score, .001)
        assertTrue(rows.first().summary.contains("羊刀"))
    }
}
