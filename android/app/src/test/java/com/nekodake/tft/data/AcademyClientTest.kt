package com.nekodake.tft.data

import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class AcademyClientTest {
    private val base = Catalog("v1", 19, "19.1", "", champions = listOf(Champion("DA_Ahri19", "阿狸")),
        items = (1..10).map { Item("item$it", "装备$it") } + Item("Component_A", "散件"),
        augments = listOf(Augment("DA_Economy", "经济")))
    private fun responses(patch: String = "19.1b"): MutableMap<String, String> {
        val rows = (0..3).joinToString(",") { i ->
            """{"set":19,"isPublic":${i != 0},"tier":"A","compSlug":"set-19-test-$i","title":"Guide $i","displayIndex":${4-i},
                "tips":[{"stage":2,"tip":"<b>Roll</b> &amp; hold"}],"mainChampion":{"apiName":"DA_Ahri19"},
                "finalComp":[{"apiName":"DA_19_Ahri","items":["item1","item1"],"stars":3,"boardIndex":27}]}"""
        }
        val body = JSONObject().put("status", 200).put("body", "{\"guides\":[$rows]}")
        val html = """<script data-url="/api/tierlist/comps?set=19" data-sveltekit-fetched>$body</script><script>data:{patch:"$patch"}</script>"""
        val recipes = (1..10).joinToString(",") { """{"set":19,"apiName":"item$it","composition":["Component_A","Component_A"]}""" }
        return mutableMapOf(
            "tierlist/comps" to html,
            "api/assets/items" to """{"items":[$recipes]}""",
            "api/tierlist/items" to """{"items_tierlists":[
                {"set":19,"type":"items","updated":"2026-12-07 00:00:00Z","tier":{"A":["item1"]}},
                {"set":19,"type":"items","updated":"2026-12-01 00:00:00Z","tier":{"C":["item1"]}}]}""",
            "api/tierlist/augments" to """{"augments_tierlists":[
                {"set":19,"stage":"2-1","augmenttier":2,"updated":"2026-12-07 00:00:00Z","tier":{"B":["DA_Economy"]}},
                {"set":19,"stage":"All","augmenttier":2,"updated":"2026-12-07 00:00:00Z","tier":{"S":["DA_Economy"]}}]}""",
        )
    }
    private fun load(inputs: Map<String, String>) = runBlocking {
        AcademyClient({ base }) { url ->
            require(url.startsWith("https://tftacademy.com/") && url.endsWith("?set=19"))
            inputs.getValue(url.removePrefix("https://tftacademy.com/").substringBefore('?'))
        }.fetch()
    }

    @Test fun editorialIsNotWinRate() {
        val result = load(responses())
        assertEquals(3, result.comps.size)
        val comp = result.comps.first()
        assertEquals("academy:set-19-test-3", comp.id)
        assertNull(comp.meta)
        assertEquals("A", result.academy.first().tier)
        assertEquals("DA_Ahri19", comp.positioning[27])
        assertEquals(listOf("item1", "item1"), comp.items["DA_Ahri19"])
        assertTrue(comp.guide.contains("Roll & hold"))
        assertEquals(mapOf("2-1" to "B", "All" to "S"), result.augments.single().tiers)
        assertEquals("A", result.itemTiers["item1"])
        assertEquals(10, result.recipes.size)
    }
    @Test fun mismatchOrPartialResponseFails() {
        assertThrows(IllegalArgumentException::class.java) { load(responses("19.2")) }
        assertThrows(IllegalArgumentException::class.java) { load(responses().apply { put("api/assets/items", "{}") }) }
        assertThrows(IllegalArgumentException::class.java) { load(responses().apply { put("tierlist/comps", "<script>ignored()</script>") }) }
    }
    @Test fun conflictingRatingsAreNotMerged() {
        val input = responses()
        val path = "api/tierlist/augments"
        val payload = JSONObject(input.getValue(path))
        payload.getJSONArray("augments_tierlists").getJSONObject(1).put("stage", "2-1").put("augmenttier", 3)
        input[path] = payload.toString()
        assertThrows(IllegalArgumentException::class.java) { load(input) }
    }
    @Test fun hotfixCannotCrossAnotherHotfix() {
        assertTrue(AcademyClient.samePatch("19.1b", "19.1"))
        assertFalse(AcademyClient.samePatch("19.1b", "19.1a"))
        assertFalse(AcademyClient.samePatch("19.1foo", "19.1foo"))
    }
}
