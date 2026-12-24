package com.nekodake.tft.vision

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import com.nekodake.tft.assets.GameIcons
import com.nekodake.tft.data.Catalog
import java.io.Closeable
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** The caller owns the frame. OCR receives a separate atlas, including on timeout/cancellation. */
class Scanner(context: Context, private val catalog: () -> Catalog?) : Closeable {
    private val app = context.applicationContext
    private val icons = IconTemplates(app)
    private val lock = Mutex()
    private val recognizer = lazy { TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build()) }
    @Volatile private var closed = false

    override fun close() {
        closed = true
        if (recognizer.isInitialized()) recognizer.value.close()
    }

    suspend fun scan(bitmap: Bitmap, excluded: List<Region> = emptyList()): ScanResult = withContext(Dispatchers.Default) {
        lock.withLock {
            check(!closed)
            val pixels = Pixels(bitmap.width, bitmap.height, bitmap::getPixel)
            val layout = pixels.layout(Calibration(pixels.content(), loadAdjustments(app)))
            if (bitmap.width <= bitmap.height || bitmap.height < 240) {
                return@withLock ScanResult(MobileLayout(false), warning = "请横屏显示游戏，或切换手动录入")
            }
            try {
                val words = withContext(Dispatchers.IO) { recognize(bitmap, layout, excluded) }
                currentCoroutineContext().ensureActive()
                analyze(layout, pixels, words, excluded)
            } catch (_: ExecutionException) {
                ScanResult(layout, warning = "端侧识别失败，可手动录入或重试")
            } catch (_: TimeoutException) {
                ScanResult(layout, warning = "端侧识别超时，已跳过此帧")
            } catch (_: IllegalStateException) {
                currentCoroutineContext().ensureActive()
                ScanResult(layout, warning = "端侧识别未就绪，可切换手动录入")
            } catch (_: LinkageError) {
                ScanResult(layout, warning = "设备不支持本地识别，请手动录入")
            }
        }
    }

    private suspend fun analyze(layout: MobileLayout, pixels: Pixels, words: Map<Region, List<Word>>, excluded: List<Region>): ScanResult {
        val snapshot = catalog()
        fun entries(kind: String) = GameIcons.entries(app, kind)
        val champions = Names(entries("champion") + snapshot?.champions.orEmpty().associate { it.id to it.nameZh })
        val traits = Names(entries("trait") + snapshot?.traits.orEmpty().associate { it.id to it.nameZh })
        val augments = Names(entries("augment"))
        fun Region.hidden() = excluded.any { it.left < right && it.right > left && it.top < bottom && it.bottom > top }
        fun Region.lines() = words[this].orEmpty()
        fun Region.readNumber(range: IntRange) = lines().firstNotNullOfOrNull { word ->
            word.text.trim().toIntOrNull()?.takeIf { it in range && word.confidence >= .72f }?.let { Reading(it, word.confidence, "ocr") }
        }
        val phase = layout.stage.lines().firstNotNullOfOrNull { word ->
            val match = Regex("([1-9])[-—–－.]([1-9])").find(word.text.replace(" ", ""))
            match?.takeIf { word.confidence >= .70f }?.let { Reading("${it.groupValues[1]}-${it.groupValues[2]}", word.confidence, "ocr") }
        }
        val shop = layout.shopSlots.mapIndexed { i, slot ->
            val name = layout.shopNames[i].lines().firstNotNullOfOrNull { champions.resolve(it) }
            shopReading(name, pixels.emptySlot(slot), slot.hidden())
        }
        val rail = layout.traits.lines().mapNotNull { line ->
            val (id, count) = traits.trait(line) ?: return@mapNotNull null
            id to Reading(count, line.confidence, "ocr")
        }.toMap()
        val slots = if (layout.shopOpen) emptyList() else layout.choices.map { card ->
            if (card.hidden()) null else card.lines().firstNotNullOfOrNull { augments.resolve(it, .88f) }
        }
        // A single match on another player's board is never evidence of a selection.
        val choices = if (slots.filterNotNull().size >= 2) slots else emptyList()
        val stats = layout.statistics.lines()
        val panel = stats.any { line -> listOf("伤害", "承伤", "治疗", "统计", "Damage").any { it in line.text } }
        val units = if (!panel || layout.shopOpen) emptyList() else {
            val names = stats.mapNotNull { champions.resolve(it, .8f) }
            val portraits = layout.statistics.grid(1, 10).mapNotNull { row ->
                val box = row.sub(.02f, .04f, .18f, .96f)
                if (box.hidden()) null else icons.match("champion", pixels, box)
            }
            (names + portraits).distinctBy { it.value }
        }
        val level = layout.level.readNumber(1..10)
        val gold = layout.gold.readNumber(0..999)
        val anvil = if (layout.shopOpen || choices.isNotEmpty() || panel) emptyList() else {
            val row = layout.calibration[Zone.ANVIL]
            val candidates = (3..5).map { count ->
                row.grid(count, 1).map { cell ->
                    val radius = minOf(.5f, cell.height * pixels.height / (2f * pixels.width * cell.width))
                    val icon = cell.sub(.5f - radius, 0f, .5f + radius, 1f)
                    if (icon.hidden()) null else icons.match("item", pixels, icon)
                }
            }
            candidates.filter(::consistentAnvil).maxByOrNull { slots -> slots.sumOf { it?.confidence?.toDouble() ?: 0.0 } }.orEmpty()
        }
        if (anvil.isNotEmpty()) return ScanResult(layout, phase, level, gold, anvilSlots = anvil)
        if (phase == null && shop.none { it.value != null } && choices.isEmpty() && !panel && rail.isEmpty()) {
            return ScanResult(MobileLayout(false, layout.calibration), warning = "未确认游戏界面，请检查校准或手动录入")
        }
        val equipment = layout.inventory.mapNotNull { slot ->
            if (slot.hidden()) null else icons.match("item", pixels, slot)
        }.filterNot { it.value.contains("Consumable") || it.value.endsWith("UniqueItem") || it.value.endsWith("ScissorSalvager") }
        val (parts, finished) = equipment.partition { it.value.contains("_Component_") }
        val (emblems, items) = finished.partition { it.value.contains("Emblem") || entries("item")[it.value]?.contains("纹章") == true }
        return ScanResult(layout, phase, level, gold, shop, parts, items, emblems, units, rail, choices,
            warning = if (entries("item").isEmpty()) "本地图标缺失，装备请手动录入" else null)
    }

    private fun recognize(frame: Bitmap, layout: MobileLayout, excluded: List<Region>): Map<Region, List<Word>> {
        val crops = mutableMapOf<Region, Rect>()
        fun put(region: Region, x: Int, y: Int, w: Int, h: Int) { crops[region] = Rect(x, y, x + w, y + h) }
        put(layout.stage, 12, 12, 147, 82)
        put(layout.level, 198, 12, 69, 82)
        put(layout.gold, 305, 12, 98, 82)
        put(layout.traits, 12, 132, 306, 766)
        if (layout.shopOpen) layout.shopNames.forEachIndexed { i, slot -> put(slot, 367, 132 + i * 145, 373, 99) }
        else {
            put(layout.statistics, 337, 128, 433, 750)
            layout.choices.forEachIndexed { i, card -> put(card, 790, 8 + i * 304, 264, 287) }
        }
        val atlas = Bitmap.createBitmap(if (layout.shopOpen) 764 else 1070, 926, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(atlas)
        canvas.drawColor(android.graphics.Color.BLACK)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        val mask = Paint().apply { color = android.graphics.Color.BLACK }
        for ((source, target) in crops) {
            val rect = Rect((source.left * frame.width).toInt(), (source.top * frame.height).toInt(),
                (source.right * frame.width).roundToInt(), (source.bottom * frame.height).roundToInt())
            canvas.drawBitmap(frame, rect, target, paint)
            canvas.save()
            canvas.clipRect(target)
            for (area in excluded) {
                fun x(v: Float) = target.left + target.width() * (v - source.left) / source.width
                fun y(v: Float) = target.top + target.height() * (v - source.top) / source.height
                canvas.drawRect(x(area.left), y(area.top), x(area.right), y(area.bottom), mask)
            }
            canvas.restore()
        }
        val engine = recognizer.value
        if (closed) { engine.close(); error("closed") }
        val task = engine.process(InputImage.fromBitmap(atlas, 0))
        task.addOnCompleteListener { atlas.recycle() }
        val result = Tasks.await(task, 5, TimeUnit.SECONDS)
        val lines = result.textBlocks.flatMap { it.lines }
        return crops.mapValues { (source, target) ->
            lines.mapNotNull { line ->
                val b = line.boundingBox ?: return@mapNotNull null
                if (!target.contains(b.centerX(), b.centerY())) return@mapNotNull null
                Word(line.text, source.left + (b.centerX() - target.left) * source.width / target.width(),
                    source.top + (b.centerY() - target.top) * source.height / target.height(), line.confidence)
            }.sortedByDescending { it.confidence }
        }
    }
}
