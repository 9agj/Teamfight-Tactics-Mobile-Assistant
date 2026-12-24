package com.nekodake.tft.data

import android.content.Context
import com.google.gson.Gson
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.NetworkType
import com.nekodake.tft.TftApplication
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.TimeUnit

suspend fun catalogGet(url: String): String {
    val connection = URL(url).openConnection() as HttpURLConnection
    try {
        connection.connectTimeout = 15_000
        connection.readTimeout = 30_000
        connection.requestMethod = "GET"
        connection.setRequestProperty("Accept", if (url.contains("/tierlist/comps")) "text/html" else "application/json")
        check(connection.responseCode in 200..299) { "Catalog HTTP ${connection.responseCode}" }
        val bytes = connection.inputStream.use { input ->
            val buffer = ByteArray(8192); val output = java.io.ByteArrayOutputStream()
            while (true) { val count = input.read(buffer); if (count <= 0) break; check(output.size() + count <= 8 * 1024 * 1024) { "Catalog response too large" }; output.write(buffer, 0, count) }
            output.toByteArray()
        }
        return bytes.toString(Charsets.UTF_8)
    } finally { connection.disconnect() }
}

class AssetCatalogClient(private val context: Context) : CatalogSourceClient {
    override suspend fun fetch(): Catalog = CatalogAssetDecoder(context).readBundled()
}

class HttpCatalogClient(
    private val endpoint: String,
    private val source: CatalogSource,
    private val decoder: CatalogJsonDecoder = CatalogJsonDecoder(),
) : CatalogSourceClient {
    override suspend fun fetch(): Catalog {
        val connection = URL(endpoint).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 15_000
            connection.readTimeout = 30_000
            connection.requestMethod = "GET"
            connection.setRequestProperty("Accept", "application/json")
            check(connection.responseCode in 200..299) { "Catalog HTTP ${connection.responseCode}" }
            return decoder.decode(connection.inputStream.bufferedReader().use { it.readText() }, source)
        } finally { connection.disconnect() }
    }
}

class SharedPrefsCatalogSnapshotStore(context: Context) : CatalogSnapshotStore {
    private val prefs = context.getSharedPreferences("catalog_snapshot", Context.MODE_PRIVATE)
    private val gson = Gson()
    private data class Envelope(val schema: Int = 2, val snapshot: CatalogSnapshot? = null)

    override suspend fun read(): CatalogSnapshot? {
        val json = prefs.getString("catalog_v2", null)
        if (json != null) {
            return runCatching {
                val envelope = gson.fromJson(json, Envelope::class.java)
                envelope.takeIf { it.schema == 2 }?.snapshot
            }.getOrNull()
        }
        // One-time compatibility with the previous entity-only snapshot format.
        val legacy = prefs.getString("catalog", null) ?: return null
        val saved = prefs.getLong("saved_at", 0L)
        return runCatching { CatalogSnapshot(CatalogJsonDecoder().decode(legacy, CatalogSource.OFFLINE), saved) }.getOrNull()
    }

    override suspend fun write(snapshot: CatalogSnapshot) {
        val payload = gson.toJson(Envelope(snapshot = snapshot))
        prefs.edit().putString("catalog_v2", payload).remove("catalog").putLong("saved_at", snapshot.savedAtMillis).apply()
    }
}

class CatalogAssetDecoder(private val context: Context) {
    fun readBundled(): Catalog {
        val pointer = context.assets.open("source_data/current.json").bufferedReader().use { it.readText() }
        val pointerJson = JSONObject(pointer)
        val path = pointerJson.getString("path")
        val payload = context.assets.open("source_data/data/$path").bufferedReader().use { it.readText() }
        val catalog = CatalogJsonDecoder().decode(payload, CatalogSource.OFFLINE)
        val planner = context.assets.open("team_planner_s19.json").bufferedReader().use { it.readText() }
        val codes = JSONObject(planner).optJSONObject("codes")
        return catalog.copy(championHex = if (codes == null) catalog.championHex else {
            val mapped = mutableMapOf<String, String>(); for (key in codes.keys()) mapped[key] = codes.optString(key); mapped
        })
    }
}

class CatalogJsonDecoder {
    fun decode(payload: String, source: CatalogSource): Catalog {
        val root = JSONObject(payload)
        val entities = root.optJSONObject("entities") ?: JSONObject()
        val recipes = readRecipes(root.optJSONObject("recipes") ?: root.optJSONObject("academy")?.optJSONObject("recipes"))
        val codes = readStringMap(root.optJSONObject("codes"))
        val rawStats = root.optJSONObject("raw")?.optJSONObject("stats")
        val updatedAt = rawStats?.optLong("updated", 0L)?.takeIf { it > 0L }
            ?: parseTimestamp(root.optJSONObject("statistics_metadata")?.optString("updated_at"))
        val parsed = Catalog(
            version = root.optString("version", "bundled"), season = root.optInt("season", 0),
            patch = root.optString("patch"), fetchedAt = root.optString("fetched_at"),
            champions = readEntities(entities.optJSONObject("champions")) { o -> Champion(o.optString("id"), o.optString("name"), nameEn = o.optString("nameEn", o.optString("apiName")), cost = o.optInt("cost"), icon = o.optJSONObject("image")?.optString("icon", "") ?: "", traits = o.optJSONArray("traits")?.toStringList() ?: emptyList()) },
            items = readEntities(entities.optJSONObject("items")) { o -> Item(o.optString("id"), o.optString("name"), nameEn = o.optString("nameEn", o.optString("apiName")), description = o.optString("description"), icon = o.optJSONObject("image")?.optString("icon", "") ?: "", components = recipes[o.optString("id")] ?: emptyList()) },
            traits = readEntities(entities.optJSONObject("traits")) { o -> Trait(o.optString("id"), o.optString("name"), o.optString("nameEn", o.optString("apiName"))) },
            augments = readEntities(entities.optJSONObject("augments")) { o -> Augment(o.optString("id"), o.optString("name"), o.optString("desc", o.optString("description"))) },
            comps = readComps(root.optJSONArray("comps"), source) + readComps(root.optJSONObject("academy")?.optJSONArray("comps"), CatalogSource.ACADEMY),
            recipes = recipes,
            championHex = codes,
            itemTiers = readStringMap(root.optJSONObject("academy")?.optJSONObject("item_tiers") ?: root.optJSONObject("item_tiers")),
            academyPatch = root.optJSONObject("academy")?.optString("source_patch", "") ?: "",
            metaUpdated = updatedAt,
            metaQueue = rawStats?.optInt("queue_id", 1100) ?: 1100,
            source = source,
        )
        return parsed
    }
    private fun parseTimestamp(value: String?): Long = runCatching { java.time.Instant.parse(value ?: "").toEpochMilli() }.getOrDefault(0L)
    private fun readComps(value: JSONArray?, source: CatalogSource): List<Composition> {
        if (value == null) return emptyList()
        val result = ArrayList<Composition>()
        for (i in 0 until value.length()) {
            val o = value.optJSONObject(i) ?: continue
            val units = o.optJSONArray("units")?.toStringList() ?: emptyList()
            val items = mutableMapOf<String, List<String>>()
            val builds = o.optJSONArray("builds")
            if (builds != null) for (j in 0 until builds.length()) {
                val b = builds.optJSONObject(j) ?: continue
                items[b.optString("unit")] = b.optJSONArray("items")?.toStringList() ?: emptyList()
            }
            val stats = if (o.has("avg") || o.has("count")) MetaStats(o.optDoubleOrNull("avg"), null, o.optDoubleOrNull("top4"), o.optInt("count"), o.optDoubleOrNull("win")) else null
            val early = o.optJSONArray("early_units")
            val transition = early?.let { (0 until it.length()).mapNotNull { i -> it.optJSONObject(i)?.optString("id")?.takeIf(String::isNotBlank) } } ?: emptyList()
            val threeStar = early?.let { (0 until it.length()).mapNotNull { i -> it.optJSONObject(i)?.takeIf { u -> u.optInt("stars", 0) >= 3 }?.optString("id") } } ?: emptyList()
            val conditions = o.optJSONArray("tips")?.let { (0 until it.length()).mapNotNull { i -> it.optJSONObject(i)?.optString("tip") } } ?: emptyList()
            val rawName = o.optString("name")
            result += Composition(o.optString("id"), if (source == CatalogSource.ACADEMY) academyTitle(rawName) else rawName, nameEn = if (source == CatalogSource.ACADEMY) rawName else "", source = source, champions = units, items = items, transition = transition, threeStar = threeStar, conditions = conditions, meta = stats)
        }
        return result
    }
    private fun readStringMap(value: JSONObject?): Map<String, String> {
        if (value == null) return emptyMap()
        val out = mutableMapOf<String, String>(); for (key in value.keys()) out[key] = value.optString(key); return out
    }
    private fun readRecipes(value: JSONObject?): Map<String, List<String>> {
        if (value == null) return emptyMap()
        val out = mutableMapOf<String, List<String>>(); for (key in value.keys()) out[key] = value.optJSONArray(key)?.toStringList() ?: emptyList(); return out
    }
    private fun JSONArray.toStringList(): List<String> { val out = ArrayList<String>(); for (i in 0 until length()) optString(i).takeIf { it.isNotBlank() }?.let(out::add); return out }
    private fun JSONObject.optDoubleOrNull(key: String): Double? = if (isNull(key) || !has(key)) null else optDouble(key)

    private fun <T> readEntities(value: JSONObject?, convert: (JSONObject) -> T): List<T> {
        if (value == null) return emptyList()
        val out = ArrayList<T>()
        for (key in value.keys()) value.optJSONObject(key)?.let { out += convert(it) }
        return out
    }
}

class CatalogUpdateWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val result = (applicationContext as TftApplication).refreshCatalog()
        return if (result.isSuccess) Result.success() else Result.retry()
    }
}

object CatalogUpdates {
    fun schedule(context: Context, enabled: Boolean) {
        val manager = WorkManager.getInstance(context)
        if (!enabled) { manager.cancelUniqueWork("catalog-daily-update"); return }
        val request = PeriodicWorkRequestBuilder<CatalogUpdateWorker>(24, TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        manager.enqueueUniquePeriodicWork("catalog-daily-update", androidx.work.ExistingPeriodicWorkPolicy.UPDATE, request)
    }
}
