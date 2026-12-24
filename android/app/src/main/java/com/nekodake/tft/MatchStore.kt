package com.nekodake.tft

import android.content.Context
import com.nekodake.tft.board.BoardStorage
import com.nekodake.tft.recap.Timeline
import com.nekodake.tft.recap.TimelineEvent
import java.time.Instant
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

class MatchStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("match_store", Context.MODE_PRIVATE)
    private val mutable = MutableStateFlow(restore())
    val snapshot = mutable.asStateFlow()

    @Synchronized private fun commit(next: MatchSnapshot, record: Boolean = true) {
        val old = mutable.value
        if (old == next) return
        val changed = old.phase != next.phase || old.level != next.level || old.gold != next.gold ||
            old.lockedTeamId != next.lockedTeamId || old.augments != next.augments || old.choices != next.choices ||
            old.traits != next.traits || old.emblems != next.emblems || old.board != next.board ||
            old.ownedItems != next.ownedItems || old.ownedParts != next.ownedParts
        val state = if (changed && record) {
            val event = TimelineEvent(
                observedAt = Instant.now().toString(), stage = next.phase, level = next.level, gold = next.gold,
                compId = next.lockedTeamId, augments = next.augments, choices = next.choices,
                traits = (next.traits + next.emblems).map { (name, count) -> "$count$name" },
                equipped = next.board.filterNotNull().flatMap { it.itemIds }, parts = next.ownedParts,
                topComp = next.lockedTeamId,
            )
            next.copy(events = (next.events + event).takeLast(500))
        } else next
        persist(state)
        mutable.value = state
    }

    fun update(transform: (MatchSnapshot) -> MatchSnapshot) = commit(transform(mutable.value))
    fun setManualCorrection(value: String?) = edit("manual") { it.copy(manual = if (value.isNullOrBlank()) emptySet() else setOf("manual")) }

    @Synchronized fun edit(field: String? = null, change: (MatchSnapshot) -> MatchSnapshot) {
        val old = mutable.value
        val keys = if (field == null) old.manual else old.manual + field
        commit(change(old).copy(revision = old.revision + 1, manual = keys, evidence = old.evidence - keys))
    }
    fun setPhase(v: String) = edit("phase") { it.copy(phase = v) }
    fun setGold(v: Int) = edit("gold") { it.copy(gold = v.coerceAtLeast(0)) }
    fun setLevel(v: Int) = edit("level") { it.copy(level = v.coerceIn(1, 10)) }
    fun setShop(v: List<String?>) = edit("shop") { it.copy(shop = List(5) { i -> v.getOrNull(i) }) }
    fun setBoard(v: List<BoardSlot?>) = edit("units") { it.copy(board = List(28) { i -> v.getOrNull(i) }, activeUnits = emptyList()) }
    fun setOwnedParts(v: List<String>) = edit("parts") { it.copy(ownedParts = v) }
    fun setOwnedItems(v: List<String>) = edit("items") { it.copy(ownedItems = v) }
    fun setActiveUnits(v: List<String>) = edit("units") { it.copy(activeUnits = v) }
    fun setLockedTeam(v: String?) = edit { it.copy(lockedTeamId = v) }
    fun setRecommendedPool(v: Set<String>) = edit { it.copy(recommendedPool = v) }
    fun setCustomTeams(v: List<CustomTeam>) = edit { s ->
        val removed = s.customTeams.map { it.id }.toSet() - v.map { it.id }.toSet()
        s.copy(customTeams = v, lockedTeamId = s.lockedTeamId?.takeUnless { it in removed }, recommendedPool = s.recommendedPool - removed)
    }
    fun setHighlightedGroups(v: Set<String>) = edit { it.copy(highlightedGroups = v) }
    fun setCaptureActive(v: Boolean) = commit(mutable.value.copy(captureActive = v, anvilSlots = if (v) mutable.value.anvilSlots else emptyList()), record = false)
    fun setOverlayEnabled(v: Boolean) = commit(mutable.value.copy(overlayEnabled = v), record = false)
    @Synchronized fun resumeRecognition() {
        val old = mutable.value
        commit(old.copy(manual = emptySet(), revision = old.revision + 1))
    }
    @Synchronized fun observe(expectedRevision: Long, observation: MatchObservation) {
        val s = mutable.value
        if (expectedRevision != s.revision) return
        fun <T> merge(key: String, incoming: T?, current: T): T = if (key in s.manual) current else incoming ?: current
        val shop = observation.shop?.let { slots -> List(5) { i ->
            if (i in observation.unknownSlots || i !in slots.indices) s.shop[i] else slots[i]
        } }
        commit(s.copy(
            phase = merge("phase", observation.phase, s.phase), level = merge("level", observation.level, s.level),
            gold = merge("gold", observation.gold, s.gold), shop = merge("shop", shop, s.shop),
            ownedParts = merge("parts", observation.parts, s.ownedParts), ownedItems = merge("items", observation.items, s.ownedItems),
            activeUnits = merge("units", observation.units, s.activeUnits), traits = merge("traits", observation.traits, s.traits),
            emblems = merge("emblems", observation.emblems, s.emblems), choices = merge("choices", observation.choices, s.choices),
            anvilSlots = merge("anvilSlots", observation.anvilSlots, s.anvilSlots),
            evidence = s.evidence + (observation.evidence - s.manual),
        ))
    }
    @Synchronized fun resetMatch() {
        val s = mutable.value
        val archive = if (s.events.isEmpty()) s.history else (listOf(s.events) + s.history).take(20)
        commit(MatchSnapshot(customTeams = s.customTeams, recommendedPool = s.recommendedPool,
            history = archive, revision = s.revision + 1, reminders = s.reminders,
            captureActive = s.captureActive, overlayEnabled = s.overlayEnabled), record = false)
    }

    private fun restore(): MatchSnapshot {
        val raw = prefs.getString("v2", null) ?: return MatchSnapshot()
        val j = try { JSONObject(raw) } catch (_: org.json.JSONException) { return MatchSnapshot() }
        fun slots(key: String, size: Int): List<String?> = List(size) { j.optJSONArray(key)?.opt(it) as? String }
        fun strings(key: String) = slots(key, j.optJSONArray(key)?.length() ?: 0).filterNotNull()
        fun counts(key: String): Map<String, Int> {
            val obj = j.optJSONObject(key) ?: return emptyMap()
            return obj.keys().asSequence().associateWith { obj.optInt(it) }
        }
        val evidence = j.optJSONObject("evidence") ?: JSONObject()
        return MatchSnapshot(
            phase = j.optString("phase", "未开始"), level = j.optInt("level", 1), gold = j.optInt("gold"), health = j.optInt("health", 100),
            board = BoardStorage.decodeBoard(j.optString("board")), customTeams = BoardStorage.decodeTeams(j.optString("teams")),
            shop = slots("shop", 5), bench = slots("bench", 9), activeUnits = strings("units"), ownedParts = strings("parts"),
            ownedItems = strings("items"), traits = counts("traits"), emblems = counts("emblems"), choices = strings("choices"),
            augments = strings("augments"), anvilSlots = slots("anvil", j.optJSONArray("anvil")?.length() ?: 0), peers = strings("peers").toSet(), lockedTeamId = j.opt("locked") as? String,
            recommendedPool = strings("pool").toSet(), highlightedGroups = strings("groups").toSet(), manual = strings("manual").toSet(),
            evidence = evidence.keys().asSequence().associateWith { key ->
                val item = evidence.optJSONObject(key)
                Evidence(item?.optString("source").orEmpty(), item?.optDouble("confidence", 0.0)?.toFloat() ?: 0f)
            },
            events = Timeline.restore(j.optString("events")).events(), history = strings("history").map { Timeline.restore(it).events() },
            reminders = j.optBoolean("reminders", true),
        )
    }

    private fun persist(s: MatchSnapshot) {
        val j = JSONObject().put("phase", s.phase).put("level", s.level).put("gold", s.gold).put("health", s.health)
            .put("board", BoardStorage.encodeBoard(s.board)).put("teams", BoardStorage.encodeTeams(s.customTeams))
            .put("shop", JSONArray(s.shop)).put("bench", JSONArray(s.bench)).put("units", JSONArray(s.activeUnits))
            .put("parts", JSONArray(s.ownedParts)).put("items", JSONArray(s.ownedItems)).put("anvil", JSONArray(s.anvilSlots)).put("traits", JSONObject(s.traits))
            .put("emblems", JSONObject(s.emblems)).put("choices", JSONArray(s.choices)).put("augments", JSONArray(s.augments))
            .put("peers", JSONArray(s.peers)).put("locked", s.lockedTeamId).put("pool", JSONArray(s.recommendedPool))
            .put("groups", JSONArray(s.highlightedGroups)).put("manual", JSONArray(s.manual)).put("reminders", s.reminders)
            .put("events", Timeline(s.events).encode()).put("history", JSONArray(s.history.map { Timeline(it).encode() }))
            .put("evidence", JSONObject().apply { s.evidence.forEach { (key, value) ->
                put(key, JSONObject().put("source", value.source).put("confidence", value.confidence.toDouble()))
            } })
        prefs.edit().putString("v2", j.toString()).apply()
    }
}
