package com.nekodake.tft

import com.nekodake.tft.recap.TimelineEvent

data class BoardSlot(val unitId: String?, val itemIds: List<String> = emptyList(), val note: String? = null, val stars: Int = 1)

data class CustomTeam(
    val id: String, val name: String, val unitIds: List<String> = emptyList(),
    val board: List<BoardSlot?> = emptyList(), val earlyBoard: List<BoardSlot?> = emptyList(),
    val notes: String = "", val pace: String = "灵活运营", val tempoNote: String = "", val season: Int = 19,
)

data class Evidence(val source: String, val confidence: Float)

/** Null means unseen. A known empty shop slot is null *inside* the positional shop list. */
data class MatchObservation(
    val phase: String? = null, val level: Int? = null, val gold: Int? = null,
    val shop: List<String?>? = null, val unknownSlots: Set<Int> = emptySet(),
    val parts: List<String>? = null, val items: List<String>? = null, val units: List<String>? = null,
    val traits: Map<String, Int>? = null, val emblems: Map<String, Int>? = null,
    val choices: List<String>? = null, val anvilSlots: List<String?>? = null,
    val evidence: Map<String, Evidence> = emptyMap(),
)

data class MatchSnapshot(
    val phase: String = "未开始", val level: Int = 1, val gold: Int = 0, val health: Int = 100,
    val board: List<BoardSlot?> = List(28) { null }, val shop: List<String?> = List(5) { null },
    val bench: List<String?> = List(9) { null }, val activeUnits: List<String> = emptyList(),
    val ownedParts: List<String> = emptyList(), val ownedItems: List<String> = emptyList(),
    val traits: Map<String, Int> = emptyMap(), val emblems: Map<String, Int> = emptyMap(),
    val choices: List<String> = emptyList(), val augments: List<String> = emptyList(),
    val anvilSlots: List<String?> = emptyList(),
    val peers: Set<String> = emptySet(), val lockedTeamId: String? = null,
    val recommendedPool: Set<String> = emptySet(), val highlightedGroups: Set<String> = emptySet(),
    val customTeams: List<CustomTeam> = emptyList(), val manual: Set<String> = emptySet(),
    val evidence: Map<String, Evidence> = emptyMap(), val revision: Long = 0,
    val events: List<TimelineEvent> = emptyList(), val history: List<List<TimelineEvent>> = emptyList(),
    val reminders: Boolean = true,
    val captureActive: Boolean = false,
    val overlayEnabled: Boolean = false,
) {
    val boardIds get() = (board.mapNotNull { it?.unitId } + activeUnits).distinct()
    val manualCorrection: String? get() = manual.firstOrNull()
}
