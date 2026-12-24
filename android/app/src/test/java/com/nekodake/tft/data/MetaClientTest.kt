package com.nekodake.tft.data

import java.io.File
import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class MetaClientTest {
    private val pack by lazy {
        val dir = File("src/main/assets/source_data")
        val path = JSONObject(dir.resolve("current.json").readText()).getString("path")
        JSONObject(dir.resolve(path).readText())
    }
    private val catalog by lazy {
        val entities = pack.getJSONObject("entities")
        fun names(type: String): Map<String, String> {
            val entries = entities.getJSONObject(type)
            return entries.keys().asSequence().associateWith { entries.getJSONObject(it).getString("name") }
        }
        Catalog("test", 19, "19.2", "", champions = names("champions").map { Champion(it.key, it.value) },
            items = names("items").map { Item(it.key, it.value) }, traits = names("traits").map { Trait(it.key, it.value) })
    }

    private fun replay(base: Catalog = catalog, change: (String, JSONObject) -> Unit = { _, _ -> }): Catalog = runBlocking {
        MetaClient({ base }) { url ->
            val key = when (url) {
                "https://api-hc.metatft.com/tft-comps-api/comps_data" -> "comps"
                "https://api-hc.metatft.com/tft-comps-api/comps_stats" -> "stats"
                "https://api-hc.metatft.com/tft-comps-api/unit_items_processed" -> "unit_items"
                else -> error(url)
            }
            val raw = JSONObject(pack.getJSONObject("raw").getJSONObject(key).toString())
            change(key, raw)
            raw.toString()
        }.fetch()
    }

    @Test fun onlineResponsesMatchUpstreamSnapshot() {
        val result = replay()
        val expected = pack.getJSONArray("comps")
        assertEquals(expected.length(), result.comps.size)
        val byId = result.comps.associateBy { it.id }
        for (i in 0 until expected.length()) {
            val row = expected.getJSONObject(i)
            val comp = byId.getValue(row.getString("id"))
            assertEquals(row.getString("name"), comp.name)
            val stats = requireNotNull(comp.meta)
            assertEquals(row.getInt("count"), stats.count)
            assertEquals(row.getDouble("win"), requireNotNull(stats.winRate), 1e-10)
            assertEquals(row.getDouble("top4"), requireNotNull(stats.top4Rate), 1e-10)
            assertEquals(row.getDouble("avg"), requireNotNull(stats.avgPlace), 1e-10)
        }
        assertEquals(List(3) { "DA_Deathblade" }, byId.getValue("431000").items["DA_Ashe19"])
        assertTrue(result.unitStats.isNotEmpty())
        assertTrue(result.comps.any { it.choices.isNotEmpty() })
    }

    @Test fun rejectMixedResponsesAndStaleStatistics() {
        for ((source, key, value) in listOf(Triple("unit_items", "tft_set", "TFTSet18"),
            Triple("comps", "cluster_id", "999"), Triple("stats", "queue_id", 12), Triple("stats", "updated", 1))) {
            assertThrows(IllegalArgumentException::class.java) {
                replay(catalog.copy(metaUpdated = 1000L)) { name, json -> if (source == name) json.put(key, value) }
            }
        }
    }

    @Test fun failedSourceOrMissingPlacesStopsRefresh() {
        assertThrows(IOException::class.java) { replay { name, _ -> if (name == "unit_items") throw IOException() } }
        assertThrows(IllegalArgumentException::class.java) {
            replay { name, json -> if (name == "stats") json.put("results", org.json.JSONArray()) }
        }
    }
}
