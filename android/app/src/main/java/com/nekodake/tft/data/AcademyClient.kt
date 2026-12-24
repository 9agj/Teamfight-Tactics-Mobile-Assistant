package com.nekodake.tft.data

import java.time.Instant
import java.time.OffsetDateTime
import java.time.format.DateTimeParseException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup

/** Public TFT Academy page + three companion endpoints. Never execute embedded scripts. */
class AcademyClient(
    private val base: suspend () -> Catalog,
    private val get: suspend (String) -> String = ::catalogGet,
) : CatalogSourceClient {
    override suspend fun fetch(): Catalog = withContext(Dispatchers.IO) {
        val previous = base()
        suspend fun request(path: String) = get("https://tftacademy.com/$path?set=${previous.season}")
        val page = async { request("tierlist/comps") }
        val items = async { JSONObject(request("api/tierlist/items")) }
        val augments = async { JSONObject(request("api/tierlist/augments")) }
        val assets = async { JSONObject(request("api/assets/items")) }
        val scripts = Jsoup.parse(page.await()).select("script")
        val patch = scripts.asSequence().mapNotNull { patchMarker.find(it.data())?.groupValues?.get(1) }.lastOrNull()
        require(patch != null && samePatch(patch, previous.patch)) {
            "TFT Academy 补丁 ${patch ?: "未知"} 与本地 ${previous.patch} 不匹配，保留原资料"
        }
        val embedded = scripts.lastOrNull {
            it.hasAttr("data-sveltekit-fetched") && it.attr("data-url").substringBefore('&') == "/api/tierlist/comps?set=${previous.season}"
        }
        require(embedded != null) { "TFT Academy 页面结构变化，保留原资料" }
        val response = JSONObject(embedded.data())
        require(response.optInt("status") == 200) { "TFT Academy 阵容入口未成功返回" }
        val guides = JSONObject(response.getString("body"))
        ensureActive()
        AcademyDecoder(previous).decode(guides, items.await(), augments.await(), assets.await(), patch)
    }

    companion object {
        private val patchMarker = Regex("""data:\{patch:"(\d+\.\d+[a-z]?)"\}""")
        private val version = Regex("""(\d+\.\d+)([a-z]?)""")
        internal fun samePatch(left: String, right: String): Boolean {
            val a = version.matchEntire(left)?.groupValues ?: return false
            val b = version.matchEntire(right)?.groupValues ?: return false
            return a[1] == b[1] && (a[2].isEmpty() || b[2].isEmpty() || left == right)
        }
    }
}

private fun JSONObject.rows(key: String): List<JSONObject> {
    val array = optJSONArray(key) ?: return emptyList()
    return (0 until array.length()).mapNotNull { array.optJSONObject(it) }
}

private fun JSONArray?.ids(names: Names): List<String> = if (this == null) emptyList() else
    (0 until length()).mapNotNull { (opt(it) as? String)?.let(names::resolve) }

private fun JSONObject.text(key: String): String = (opt(key) as? String)?.let {
    Jsoup.parseBodyFragment(it).body().text().take(400)
}.orEmpty()

// Upstream academy.py editorial titles. Keep the English title separately for search.
private val academyNames = mapOf(
    "jaxdd" to "赌狗贾克斯", "swiftstriker kayle" to "迅击鼓手 · 凯尔",
    "vayne graves" to "薇恩 · 格雷福斯", "backstage access" to "古典爵士 · 梅尔",
    "ahri yuumi" to "爵士 · 阿狸悠米", "renegade reroll" to "赌非主流 · 奇亚娜",
    "ashe lulu" to "赌艾希 · 璐璐", "draven kai'sa" to "德莱文 · 卡莎",
    "trickshot juggs" to "主宰花式射手", "chordekaiser" to "五杀 · 莫德凯撒",
    "goth baddie" to "哥特泽丽九五", "hyperpop reroll" to "赌高能流行",
    "jazz jinx yuumi" to "爵士 · 金克丝悠米", "heartsteel aphelios" to "心之钢 · 厄斐琉斯",
    "jazz jhin" to "爵士古典 · 烬", "beach beats" to "海之歌 · 格雷福斯",
    "k/da re/roll" to "赌 K/DA", "ionic spark" to "离子火花 · 格温金克丝",
    "malzahar prodigy" to "天才 · 玛尔扎哈", "xayah flex" to "国风灵活 · 霞",
    "sad senna" to "EMO 赌赛娜", "slayer viego" to "舞者 · 佛耶戈",
    "sona max cap" to "十人口大成琴女", "diego" to "德莱文 · 佛耶戈",
    "pentakayle" to "五杀 · 凯尔", "swiftstriker graves" to "迅击鼓手 · 格雷福斯",
    "goth vladdies" to "哥特 · 弗拉基米尔九五", "ahri alune" to "阿狸 · 拉露恩",
    "jazz vayne" to "爵士摇滚 · 薇恩", "sad sax" to "EMO 爵士 · 巴德",
    "true damage cashout" to "真实伤害收菜", "encore ezreal" to "安可赌伊泽瑞尔",
    "fire/starter" to "K/DA 阿卡丽 · 阿狸", "kaynarina" to "凯隐 · 卡特琳娜",
    "karthus juggs" to "主宰 · 卡尔萨斯", "ashe strikers" to "迅击 · 艾希",
    "renegraves" to "海之歌 · 雷克顿格雷福斯", "beast gu feng" to "国风九五 · 霞",
    "dig on this jazz" to "专属强化 · 爵士巴德", "100% chance of slay" to "专属强化 · 伊芙琳",
    "he's electric kennen" to "电耗子凯南（专属强化）", "lifeguard on duty renekton" to "救生员雷克顿（专属强化）",
    "dancin n prancin lillia" to "蹦蹦跳跳莉莉娅（专属强化）", "axe crescendo olaf" to "狂斧奥拉夫（专属强化）",
    "punch line sett" to "爆梗重拳瑟提（专属强化）", "bite marks elise" to "齿痕伊莉丝（专属强化）",
    "tibbers, i can't see the stage annie" to "提伯斯安妮（专属强化）",
)

internal fun academyTitle(title: String): String = academyNames[title.trim().lowercase()] ?: title

private class AcademyDecoder(private val base: Catalog) {
    private val heroes = Names(base.champions.associate { it.id to it.nameZh }, base.season, units = true)
    private val items = Names(base.items.associate { it.id to it.nameZh }, base.season)
    private val augments = Names(base.augments.associate { it.id to it.nameZh }, base.season)
    private val slug = Regex("set-${base.season}-[a-z0-9-]+")
    private val scores = linkedMapOf("S" to 1.0, "A" to .8, "B" to .55, "C" to .2, "X" to .55)
    private data class Guide(val comp: Composition, val tier: String, val order: Int)

    fun decode(guides: JSONObject, equipment: JSONObject, boosts: JSONObject, assets: JSONObject, patch: String): Catalog {
        val ordered = guides.rows("guides").mapNotNull(::guide).distinctBy { it.comp.id }
            .sortedWith(compareBy<Guide> { scores.keys.indexOf(it.tier) }.thenBy { it.order }.thenBy { it.comp.id })
        require(ordered.size >= 3) { "TFT Academy 当前赛季公开有效阵容不足" }
        val recipes = buildMap {
            for (row in assets.rows("items")) {
                if (row.opt("set") != base.season) continue
                val parts = row.optJSONArray("composition") ?: continue
                if (parts.length() != 2) continue
                val id = items.resolve(row.optString("apiName")) ?: continue
                val ids = parts.ids(items)
                if (ids.size == 2 && ids.all { it.contains("Component_") }) put(id, ids)
            }
        }
        require(recipes.size >= 10) { "TFT Academy 装备配方不足，保留原资料" }
        val itemTiers = ratings(equipment.rows("items_tierlists"), items, byStage = false).getValue("All")
        val augmentTiers = ratings(boosts.rows("augments_tierlists"), augments, byStage = true)
        return base.copy(
            source = CatalogSource.ACADEMY, fetchedAt = Instant.now().toString(), academyPatch = patch,
            comps = ordered.map { it.comp }, academy = ordered.map { AcademyRating(it.comp.id, scores[it.tier], it.tier) },
            recipes = recipes, itemTiers = itemTiers,
            augments = base.augments.map { augment ->
                augment.copy(tiers = augmentTiers.mapNotNull { (stage, values) -> values[augment.id]?.let { stage to it } }.toMap())
            },
        )
    }

    private fun guide(row: JSONObject): Guide? {
        val tier = row.optString("tier")
        val key = row.optString("compSlug")
        if (row.opt("isPublic") != true || row.opt("set") != base.season || tier !in scores || !slug.matches(key)) return null
        val primary = heroes.resolve(row.optJSONObject("mainChampion")?.optString("apiName").orEmpty()) ?: return null
        val final = row.rows("finalComp").mapNotNull { unit -> heroes.resolve(unit.optString("apiName"))?.let { it to unit } }
        val team = final.map { it.first }.distinct()
        if (primary !in team) return null
        val builds = linkedMapOf<String, List<String>>()
        val board = MutableList(28) { "" }
        for ((id, unit) in final.sortedBy { it.first != primary }) {
            val index = unit.opt("boardIndex") as? Int
            if (index != null && index in board.indices && board[index].isEmpty()) board[index] = id
            val gear = unit.optJSONArray("items").ids(items)
            if (gear.isNotEmpty() || id == primary) builds.putIfAbsent(id, gear)
        }
        val mainAugment = row.optJSONObject("mainAugment")
        val augmentName = mainAugment?.optString("apiName").orEmpty()
        val needAugment = if (mainAugment?.opt("disabled") == true) null else augments.resolve(augmentName)
        val itemName = row.optJSONObject("mainItem")?.optString("apiName").orEmpty()
        val featured = items.resolve(itemName)
        val mandatory = tier == "X" || (featured ?: itemName).contains("emblem", ignoreCase = true)
        val needItem = featured?.takeIf { mandatory }
        val unknown = (augmentName.isNotBlank() && needAugment == null) ||
            (itemName.isNotBlank() && mandatory && needItem == null) || (tier == "X" && needItem == null && needAugment == null)
        val conditions = listOfNotNull(needAugment?.let(augments::label), needItem?.let(items::label),
            if (unknown) "前置条件待确认" else null)
        val tips = row.rows("tips").mapNotNull { tip ->
            val content = tip.text("tip").ifBlank { return@mapNotNull null }
            val stage = (tip.opt("stage") as? Int)?.toString() ?: tip.text("stage")
            listOf(stage, content).filter(String::isNotBlank).joinToString(" · ")
        }.take(8)
        val title = row.text("title").ifBlank { heroes.label(primary) ?: primary }
        val id = "academy:$key"
        val localName = base.comps.firstOrNull { it.id == id && it.name.any { c -> c in '\u4e00'..'\u9fff' } }?.name
        val comp = Composition(
            id = id, name = localName ?: academyTitle(title), nameEn = title, source = CatalogSource.ACADEMY,
            guide = (tips + row.text("augmentsTip")).filter(String::isNotBlank).joinToString("\n"),
            champions = team, positioning = board, items = builds, conditions = conditions,
            threeStar = final.filter { it.second.opt("stars") == 3 }.map { it.first },
            transition = row.rows("earlyComp").mapNotNull { heroes.resolve(it.optString("apiName")) },
            flex = row.rows("levelUpUnits").mapNotNull { heroes.resolve(it.optString("apiName")) },
            carousel = row.rows("carousel").mapNotNull { items.resolve(it.optString("apiName")) },
            recommendedAugments = row.rows("augments").filterNot { it.opt("disabled") == true }
                .mapNotNull { augments.resolve(it.optString("apiName")) },
            requiredAugments = listOfNotNull(needAugment), requiredItems = listOfNotNull(needItem),
            requirementsUnknown = unknown, pace = row.text("style"),
        )
        return Guide(comp, tier, row.optInt("displayIndex", 9999))
    }

    // Discard older revisions per equipment category or (stage, augment tier) before checking conflicts.
    private fun ratings(rows: List<JSONObject>, names: Names, byStage: Boolean): Map<String, Map<String, String>> {
        val latest = mutableMapOf<Pair<String, String>, Pair<Instant, JSONObject>>()
        for (row in rows) {
            if (row.opt("set") != base.season) continue
            val updated = try {
                OffsetDateTime.parse(row.optString("updated").replace(' ', 'T')).toInstant()
            } catch (_: DateTimeParseException) { continue }
            val group = if (byStage) row.optString("stage") to row.optString("augmenttier") else "All" to row.optString("type")
            if (updated > (latest[group]?.first ?: Instant.MIN)) latest[group] = updated to row
        }
        val output = mutableMapOf<String, MutableMap<String, String>>()
        for ((group, entry) in latest) {
            val tiers = entry.second.optJSONObject("tier") ?: continue
            for (tier in listOf("S", "A", "B", "C", "D")) {
                for (id in tiers.optJSONArray(tier).ids(names)) {
                    val ratings = output.getOrPut(group.first) { mutableMapOf() }
                    val old = ratings.put(id, tier)
                    require(old == null || old == tier) { "TFT Academy 评级重复且不一致" }
                }
            }
        }
        require(output.isNotEmpty()) { "TFT Academy 评级为空或赛季不匹配" }
        return output
    }
}
