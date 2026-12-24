package com.nekodake.tft.data

import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

private const val META_API = "https://api-hc.metatft.com/tft-comps-api/"

/** Incremental refresh: keep static assets; never publish an incomplete set of responses. */
class MetaClient(
    private val base: suspend () -> Catalog,
    private val get: suspend (String) -> String = ::catalogGet,
) : CatalogSourceClient {
    override suspend fun fetch(): Catalog = withContext(Dispatchers.IO) {
        val previous = base()
        val details = async { JSONObject(get(META_API + "comps_data")) }
        val stats = async { JSONObject(get(META_API + "comps_stats")) }
        val equipment = async { JSONObject(get(META_API + "unit_items_processed")) }
        val responses = listOf(details.await(), stats.await(), equipment.await())
        ensureActive()
        decodeMeta(previous, responses[0], responses[1], responses[2])
    }
}

private fun JSONArray?.objects(): List<JSONObject> = if (this == null) emptyList() else
    (0 until length()).mapNotNull { optJSONObject(it) }

private fun JSONArray?.strings(): List<String> = if (this == null) emptyList() else
    (0 until length()).mapNotNull { opt(it) as? String }

// Resolve current-season aliases only when they identify a single catalog entity.
internal class Names(private val names: Map<String, String>, private val season: Int, val units: Boolean = false) {
    private val prefix = Regex("^(?:DA_|TFT[0-9]+_)")
    private val suffix = Regex("$season(?=_|$)")
    private val otherSet = Regex("^TFT([0-9]+)_")
    private val aliases = mutableMapOf<String, MutableSet<String>>()
    private fun key(value: String) = value.lowercase().filter(Char::isLetterOrDigit)
    private fun alias(value: String) = key(value.replaceFirst(prefix, "").replace(suffix, ""))

    init {
        for ((id, label) in names) {
            for (value in listOf(key(id), key(label), alias(id))) {
                if (value.isNotEmpty()) aliases.getOrPut(value) { mutableSetOf() }.add(id)
            }
        }
    }

    fun resolve(text: String): String? {
        val raw = text.trim()
        if (raw in names) return raw
        val legacy = otherSet.find(raw)?.groupValues?.get(1)?.toIntOrNull()
        if (units && legacy != null && legacy != season) return null
        val value = if (units && raw == "卡密尔") "卡蜜尔" else raw
        return (aliases[key(value)] ?: aliases[alias(value)])?.singleOrNull()
    }

    fun label(text: String) = resolve(text)?.let { names[it] }
}

private fun JSONArray.metrics(): MetaStats? {
    // MetaTFT may append the sum at position nine. Only placements 1..8 are observations.
    if (length() < 8) return null
    val places = LongArray(8) { i ->
        val n = opt(i)
        if (n !is Int && n !is Long) return null
        (n as Number).toLong().takeIf { it in 0..Int.MAX_VALUE.toLong() } ?: return null
    }
    val count = places.sum()
    if (count !in 1..Int.MAX_VALUE.toLong()) return null
    return MetaStats(count = count.toInt(),
        avgPlace = places.indices.sumOf { (it + 1) * places[it] }.toDouble() / count,
        top4Rate = places.take(4).sum().toDouble() / count, winRate = places[0].toDouble() / count)
}

internal fun decodeMeta(base: Catalog, comps: JSONObject, stats: JSONObject, equipment: JSONObject): Catalog {
    for (response in listOf(comps, stats, equipment)) {
        require(response.optString("tft_set") == "TFTSet${base.season}") { "MetaTFT 赛季不匹配" }
        require(response.opt("queue_id") == base.metaQueue) { "MetaTFT 对局模式不匹配" }
    }
    require(!stats.isNull("cluster_id") && !comps.isNull("cluster_id") &&
        stats.getStringOrNumber("cluster_id") == comps.getStringOrNumber("cluster_id")) { "MetaTFT 分组不一致" }
    val timestamp = stats.opt("updated") as? Number
    require(timestamp != null && timestamp.toDouble().isFinite() && timestamp.toLong() > 0L &&
        timestamp.toLong() >= base.metaUpdated) { "MetaTFT 统计时间缺失或倒退" }
    val units = Names(base.champions.associate { it.id to it.nameZh }, base.season, true)
    val traits = Names(base.traits.associate { it.id to it.nameZh }, base.season)
    val items = Names(base.items.associate { it.id to it.nameZh }, base.season)
    val metrics = stats.getJSONArray("results").objects().mapNotNull { row ->
        val id = row.optString("cluster").takeIf { it.isNotBlank() } ?: return@mapNotNull null
        row.optJSONArray("places")?.metrics()?.let { id to it }
    }.toMap()
    val byUnit = equipment.getJSONObject("units")
    val choices = mutableMapOf<String, List<String>>()
    val unitStats = mutableListOf<UnitStats>()
    for (name in byUnit.keys()) {
        val unit = units.resolve(name) ?: continue
        val row = byUnit.optJSONObject(name) ?: continue
        val ranked = row.optJSONArray("items").objects().mapNotNull { items.resolve(it.optString("itemName")) }.distinct()
        if (ranked.isNotEmpty()) choices[unit] = ranked
        unitStats += UnitStats(unit, row.optDouble("avg").takeIf { it in 1.0..8.0 },
            row.optDouble("pick").takeIf { it.isFinite() && it >= 0 })
    }
    require(unitStats.isNotEmpty()) { "MetaTFT 英雄装备列表为空" }
    val details = comps.getJSONObject("results").getJSONObject("data").getJSONObject("cluster_details")
    val result = mutableListOf<Composition>()
    for (id in details.keys()) {
        val meta = metrics[id] ?: continue
        val detail = details.optJSONObject(id) ?: continue
        val champions = detail.optString("units_string").split(',').mapNotNull(units::resolve)
        if (champions.isEmpty()) continue
        val labels = detail.optJSONArray("name").objects().mapNotNull { row ->
            (if (row.optString("type") == "trait") traits else units).label(row.optString("name"))
        }
        val title = labels.joinToString(" · ").ifEmpty { champions.take(2).mapNotNull(units::label).joinToString(" / ") }
        val builds = mutableMapOf<String, List<String>>()
        val rates = mutableMapOf<String, Double>()
        val total = detail.optJSONObject("overall")?.optDouble("count") ?: 0.0
        for (build in detail.optJSONArray("builds").objects()) {
            val unit = units.resolve(build.optString("unit")) ?: continue
            if (unit !in champions || unit in builds) continue
            val ids = build.optJSONArray("buildName").strings().mapNotNull(items::resolve)
            if (ids.isNotEmpty()) builds[unit] = ids
            if (total > 0.0) {
                val rate = build.optDouble("unit_numitems_count") / total
                if (rate in 0.0..1.0) rates[unit] = rate
            }
        }
        val stars = detail.optJSONArray("stars").strings().mapNotNull(units::resolve).distinct().filter { it in builds }
        result += Composition(id = id, name = title, source = CatalogSource.METATFT, champions = champions,
            items = builds, choices = choices.filterKeys { it in builds }, carrierRates = rates,
            threeStar = stars.take(3), pace = detail.optString("levelling"), meta = meta)
    }
    require(result.size >= 3) { "MetaTFT 有效阵容不足 3 个" }
    return base.copy(comps = result, academy = emptyList(), unitStats = unitStats, source = CatalogSource.METATFT,
        metaUpdated = timestamp.toLong(), fetchedAt = Instant.now().toString())
}

private fun JSONObject.getStringOrNumber(key: String): String {
    val value = get(key)
    require(value is Number || value is String && value.isNotBlank()) { "MetaTFT 缺少分组" }
    return value.toString()
}
