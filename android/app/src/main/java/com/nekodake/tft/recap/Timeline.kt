package com.nekodake.tft.recap

import java.nio.charset.StandardCharsets
import java.util.Base64

/** Immutable-friendly local match history; no network or UI dependencies. */
data class TimelineEvent(
    val observedAt: String,
    val stage: String,
    val level: Int? = null,
    val gold: Int? = null,
    val compId: String? = null,
    val augments: List<String> = emptyList(),
    val choices: List<String> = emptyList(),
    val traits: List<String> = emptyList(),
    val equipped: List<String> = emptyList(),
    val parts: List<String> = emptyList(),
    val topComp: String? = null,
)

class Timeline(initial: List<TimelineEvent> = emptyList()) {
    private val entries = mutableListOf<TimelineEvent>()

    init { initial.forEach(::append) }

    fun append(event: TimelineEvent) {
        if (event.stage.isBlank() && event.level == null && event.gold == null) return
        val last = entries.lastOrNull()
        if (last?.copy(observedAt = event.observedAt) == event || event in entries) return
        entries.add(event)
    }

    fun events(): List<TimelineEvent> = entries.sortedBy { it.observedAt }

    fun pivots(): List<TimelineEvent> {
        var previous: String? = null
        return events().filter { event ->
            val focus = event.compId ?: event.topComp
            val changed = focus != null && focus != previous
            if (changed) previous = focus
            changed
        }
    }

    /** Compact, delimiter-safe format suitable for SharedPreferences or a file snapshot. */
    fun encode(): String = events().joinToString("\n") { event ->
        listOf(event.observedAt, event.stage, event.level?.toString().orEmpty(), event.gold?.toString().orEmpty(),
            event.compId.orEmpty(), event.augments.joinToString(","), event.choices.joinToString(","),
            event.traits.joinToString(","), event.equipped.joinToString(","), event.parts.joinToString(","), event.topComp.orEmpty()
        ).joinToString("|") { encodePart(it) }
    }

    companion object {
        fun restore(encoded: String): Timeline {
            if (encoded.isBlank()) return Timeline()
            val events = encoded.lineSequence().mapNotNull { line ->
                val parts = line.split('|').map(::decodePart)
                if (parts.size < 6 || parts[0].isBlank()) return@mapNotNull null
                fun values(index: Int) = parts.getOrNull(index).orEmpty().split(',').filter(String::isNotBlank)
                TimelineEvent(parts[0], parts[1], parts[2].toIntOrNull(), parts[3].toIntOrNull(),
                    parts[4].ifBlank { null }, values(5), values(6), values(7), values(8), values(9),
                    parts.getOrNull(10)?.takeIf(String::isNotBlank))
            }
            return Timeline(events.toList())
        }

        private fun encodePart(value: String): String =
            Base64.getUrlEncoder().withoutPadding().encodeToString(value.toByteArray(StandardCharsets.UTF_8))

        private fun decodePart(value: String): String = try {
            val padded = value + "=".repeat((4 - value.length % 4) % 4)
            String(Base64.getUrlDecoder().decode(padded), StandardCharsets.UTF_8)
        } catch (_: IllegalArgumentException) { "" }
    }
}
