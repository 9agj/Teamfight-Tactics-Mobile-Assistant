package com.nekodake.tft.vision

data class Reading<out T>(val value: T, val confidence: Float, val source: String)

data class ScanResult(
    val layout: MobileLayout,
    val phase: Reading<String>? = null,
    val level: Reading<Int>? = null,
    val gold: Reading<Int>? = null,
    val shop: List<Reading<String?>> = emptyList(),
    val parts: List<Reading<String>> = emptyList(),
    val items: List<Reading<String>> = emptyList(),
    val emblems: List<Reading<String>> = emptyList(),
    val units: List<Reading<String>> = emptyList(),
    val traits: Map<String, Reading<Int>> = emptyMap(),
    val augmentSlots: List<Reading<String>?> = emptyList(),
    val warning: String? = null,
    val anvilSlots: List<Reading<String>?> = emptyList(),
) {
    val augments = completeChoices(augmentSlots)
}

internal fun consistentAnvil(slots: List<Reading<String>?>): Boolean {
    val ids = slots.mapNotNull { it?.value }
    return ids.distinct().size >= 3 && ids.size == ids.distinct().size && ids.map { id ->
        when {
            "_Component_" in id -> "component"
            "_Artifact_" in id -> "artifact"
            "Radiant" in id -> "radiant"
            else -> "completed"
        }
    }.distinct().size == 1
}

internal fun completeChoices(slots: List<Reading<String>?>) = slots.filterNotNull().takeIf { choices ->
    choices.size == 3 && choices.distinctBy { it.value }.size == 3 && choices.all { it.confidence >= .88f }
}.orEmpty()

internal fun shopReading(name: Reading<String>?, empty: Boolean, excluded: Boolean): Reading<String?> = when {
    excluded -> Reading(null, 0f, "occluded")
    empty && name == null -> Reading(null, .95f, "empty-template")
    !empty && name != null -> name
    else -> Reading(null, 0f, "unknown")
}

internal class Names(entries: Map<String, String>) {
    private fun normalize(raw: String) = raw.filter { it.isLetterOrDigit() || it == '+' }.lowercase()
    private val ids = entries.entries.groupBy({ normalize(it.value) }, { it.key })
        .mapNotNull { (name, values) -> values.singleOrNull()?.takeIf { name.isNotBlank() }?.let { name to it } }.toMap()

    fun resolve(word: Word, min: Float = .70f): Reading<String>? {
        if (word.confidence < min) return null
        return ids[normalize(word.text)]?.let { Reading(it, word.confidence, "ocr") }
    }

    fun trait(word: Word): Pair<String, Int>? {
        if (word.confidence < .65f) return null
        val raw = normalize(word.text).removeSuffix("1")
        ids[raw]?.let { return it to 1 } // e.g. 8比特音乐
        val prefix = raw.takeWhile(Char::isDigit)
        val count = if (prefix.length == 2 && prefix[0] == '1' && prefix[1] in '2'..'9') prefix[1].digitToInt()
            else prefix.toIntOrNull()?.takeIf { it in 1..10 } ?: 1
        val name = raw.drop(prefix.length)
        ids[name]?.let { return it to count }
        if (word.confidence < .70f || name.length < 3) return null
        val match = ids.keys.singleOrNull { candidate ->
            candidate.length >= 3 && when (candidate.length - name.length) {
                0 -> candidate.indices.count { candidate[it] != name[it] } == 1
                1 -> candidate.indices.any { candidate.removeRange(it, it + 1) == name }
                -1 -> name.indices.any { name.removeRange(it, it + 1) == candidate }
                else -> false
            }
        } ?: return null
        return ids.getValue(match) to count
    }
}
