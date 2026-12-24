package com.nekodake.tft.board

import com.nekodake.tft.BoardSlot
import com.nekodake.tft.CustomTeam
import com.nekodake.tft.data.Composition
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.util.UUID

/** Serialization only. MatchStore owns both persistence and the live snapshot. */
object BoardStorage {
    private fun encodeCells(cells: List<BoardSlot?>) = JSONArray().apply {
        cells.take(28).forEach { slot ->
            if (slot?.unitId.isNullOrBlank()) put(JSONObject.NULL)
            else if (slot != null) put(JSONObject().put("id", slot.unitId).put("items", JSONArray(slot.itemIds.take(3)))
                .put("stars", slot.stars).put("note", slot.note))
        }
    }

    private fun JSONArray?.strings(): List<String> = (0 until (this?.length() ?: 0)).mapNotNull { index ->
        (this?.opt(index) as? String)?.takeIf(String::isNotBlank)
    }

    private fun readCells(rows: JSONArray?) = List(28) { i ->
        val row = rows?.optJSONObject(i)
        val id = row?.opt("id") as? String
        if (row == null || id.isNullOrBlank()) null else BoardSlot(
            unitId = id, itemIds = row.optJSONArray("items").strings().take(3),
            note = row.opt("note") as? String, stars = row.optInt("stars", 1).coerceIn(1, 3),
        )
    }

    fun encodeBoard(cells: List<BoardSlot?>) = encodeCells(cells).toString()

    fun decodeBoard(json: String?): List<BoardSlot?> {
        if (json.isNullOrBlank()) return readCells(null)
        if ('\u001f' in json) {
            val old = json.split('\u001f')
            return List(28) { i -> old.getOrNull(i)?.takeUnless { it.isBlank() || it == "\u0000" }?.let { BoardSlot(it) } }
        }
        return try { readCells(JSONArray(json)) } catch (_: JSONException) { readCells(null) }
    }

    fun encodeTeams(teams: List<CustomTeam>): String {
        val rows = JSONArray()
        teams.forEach { team ->
            rows.put(JSONObject().put("id", team.id).put("name", team.name).put("season", team.season)
                .put("units", JSONArray(team.unitIds)).put("board", encodeCells(team.board))
                .put("early", encodeCells(team.earlyBoard)).put("notes", team.notes)
                .put("pace", team.pace).put("tempo", team.tempoNote))
        }
        return JSONObject().put("schema", 1).put("teams", rows).toString()
    }

    fun decodeTeams(json: String?): List<CustomTeam> {
        if (json.isNullOrBlank()) return emptyList()
        val payload = try { JSONObject(json) } catch (_: JSONException) { return emptyList() }
        if (payload.optInt("schema") != 1) return emptyList()
        val rows = payload.optJSONArray("teams") ?: return emptyList()
        return (0 until rows.length()).mapNotNull { i ->
            val row = rows.optJSONObject(i) ?: return@mapNotNull null
            val id = row.opt("id") as? String ?: return@mapNotNull null
            if (id.isBlank()) return@mapNotNull null
            val units = row.optJSONArray("units").strings().distinct()
            val board = readCells(row.optJSONArray("board"))
            CustomTeam(id = id, name = row.optString("name", "未命名自建阵容"), season = row.optInt("season", 19),
                board = if (board.all { it == null }) fromUnits(units) else board,
                unitIds = board.ids().ifEmpty { units }, earlyBoard = readCells(row.optJSONArray("early")),
                notes = row.optString("notes", ""), pace = row.optString("pace", "灵活运营"), tempoNote = row.optString("tempo", ""))
        }.distinctBy { it.id }
    }
}

internal fun List<BoardSlot?>.ids() = mapNotNull { it?.unitId }.distinct()
internal fun fromUnits(ids: List<String>) = List(28) { i -> ids.getOrNull(i)?.takeIf(String::isNotBlank)?.let { BoardSlot(it) } }
internal fun customId() = "custom:${UUID.randomUUID()}"
internal fun CustomTeam.duplicate() = copy(id = customId(), name = "$name (副本)")

fun boardCells(comp: Composition): List<BoardSlot?> {
    val result = fromUnits(comp.positioning).toMutableList()
    for (id in comp.champions.distinct()) {
        if (id.isBlank() || result.any { it?.unitId == id }) continue
        val empty = result.indexOf(null)
        if (empty == -1) break
        result[empty] = BoardSlot(id)
    }
    return result.map { slot ->
        val id = slot?.unitId ?: return@map null
        slot.copy(itemIds = comp.items[id].orEmpty().take(3), stars = if (id in comp.threeStar) 3 else 1)
    }
}

fun CustomTeam.toComposition(): Composition {
    val builds = board.withIndex().filter { !it.value?.itemIds.isNullOrEmpty() }
        .sortedWith(compareByDescending<IndexedValue<BoardSlot?>> { it.value?.itemIds?.size }
            .thenByDescending { it.value?.stars == 3 }.thenByDescending { it.index >= 14 })
        .mapNotNull { it.value }.distinctBy { it.unitId }
    return Composition(id = id, name = name, champions = board.ids().ifEmpty { unitIds.distinct() },
        positioning = board.map { it?.unitId.orEmpty() }, transition = earlyBoard.ids(),
        items = builds.associate { it.unitId.orEmpty() to it.itemIds },
        threeStar = board.filter { it?.stars == 3 }.ids(),
        guide = listOf(pace, tempoNote, notes).filter { it.isNotBlank() }.joinToString("\n"))
}
