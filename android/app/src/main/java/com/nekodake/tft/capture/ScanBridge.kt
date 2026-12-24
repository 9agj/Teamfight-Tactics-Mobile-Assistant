package com.nekodake.tft.capture

import android.content.Context
import com.nekodake.tft.Evidence
import com.nekodake.tft.MatchObservation
import com.nekodake.tft.MatchStore
import com.nekodake.tft.data.Catalog
import com.nekodake.tft.overlay.AssistantWindow
import com.nekodake.tft.season.SeasonTools
import com.nekodake.tft.season.emblemCounts
import com.nekodake.tft.vision.Reading
import com.nekodake.tft.vision.ScanResult
import com.nekodake.tft.vision.Scanner

object ScanBridge {
    fun install(context: Context, store: MatchStore, catalog: () -> Catalog? = { null }) {
        val app = context.applicationContext
        CaptureController.onActive = store::setCaptureActive
        CaptureController.newPipeline = { session(app, store, catalog) }
    }

    private fun session(app: Context, store: MatchStore, catalog: () -> Catalog?): Pipeline {
        var scanner: Scanner? = null
        return Pipeline(
            stage = { store.snapshot.value.phase },
            revision = { store.snapshot.value.revision },
            onClose = {
                scanner?.close()
                scanner = null
            },
        ) { bitmap ->
            val revision = store.snapshot.value.revision
            val engine = scanner ?: Scanner(app, catalog).also { scanner = it }
            val result = engine.scan(bitmap, AssistantWindow.excluded.value)
            val season = if (result.emblems.isNotEmpty()) SeasonTools.load(app) else null
            val observation = result.toObservation(season)
            // ProjectionService invokes this on main only for the original session and edit revision.
            val commit: () -> Unit = {
                if (store.snapshot.value.revision == revision && CaptureController.accept(result)) {
                    store.observe(revision, observation)
                }
            }
            commit
        }
    }
}

internal fun ScanResult.toObservation(season: SeasonTools? = null): MatchObservation {
    val evidence = mutableMapOf<String, Evidence>()
    fun record(key: String, readings: Collection<Reading<*>>) {
        if (readings.isEmpty()) return
        val sources = readings.map { it.source }.distinct().joinToString("+")
        evidence[key] = Evidence(sources, readings.minOf { it.confidence })
    }
    fun <T> single(key: String, reading: Reading<T>?): T? {
        record(key, listOfNotNull(reading))
        return reading?.value
    }
    fun ids(key: String, readings: List<Reading<String>>): List<String>? {
        record(key, readings)
        return readings.takeIf { it.isNotEmpty() }?.map { it.value }
    }
    val slots = List(5) { i -> shop.getOrNull(i)?.takeIf { it.confidence > 0f } }
    record("shop", slots.filterNotNull())
    record("traits", traits.values)
    record("anvilSlots", anvilSlots.filterNotNull())
    val emblemIds = ids("emblems", emblems)
    return MatchObservation(
        phase = single("phase", phase), level = single("level", level), gold = single("gold", gold),
        shop = slots.takeIf { shop.isNotEmpty() }?.map { it?.value },
        unknownSlots = slots.indices.filterTo(mutableSetOf()) { slots[it] == null },
        parts = ids("parts", parts), items = ids("items", items), units = ids("units", units),
        traits = traits.takeIf { it.isNotEmpty() }?.mapValues { it.value.value },
        emblems = emblemIds?.let { season?.emblemCounts(it) ?: it.groupingBy { id -> id }.eachCount() },
        choices = ids("choices", augments), anvilSlots = anvilSlots.map { it?.value },
        evidence = evidence,
    )
}
