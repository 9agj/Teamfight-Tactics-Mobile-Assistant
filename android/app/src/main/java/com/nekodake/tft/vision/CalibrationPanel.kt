package com.nekodake.tft.vision

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val PREFS = "mobile_layout_v1"

internal fun loadAdjustments(context: Context): Map<Zone, Region> {
    val saved = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).all
    return Zone.entries.mapNotNull { zone ->
        val coords = (saved[zone.name] as? String)?.split(',')?.mapNotNull { it.toFloatOrNull() } ?: return@mapNotNull null
        if (coords.size != 4) return@mapNotNull null
        val (l, t, r, b) = coords
        if (l in 0f..1f && t in 0f..1f && r in 0f..1f && b in 0f..1f && l < r && t < b) zone to Region(l, t, r, b) else null
    }.toMap()
}

private fun preview(context: Context, uri: Uri): Pair<Bitmap, Region>? {
    val resolver = context.contentResolver
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
    if (options.outWidth <= options.outHeight || options.outHeight <= 0) return null
    options.inJustDecodeBounds = false
    options.inSampleSize = 1
    while (options.outWidth / options.inSampleSize > 2688) options.inSampleSize *= 2
    val image = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) } ?: return null
    return image to Pixels(image.width, image.height, image::getPixel).content()
}

@Composable
fun CalibrationPanel(modifier: Modifier = Modifier) {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    var selection by remember { mutableStateOf(Zone.SHOP) }
    var adjustments by remember { mutableStateOf(loadAdjustments(context)) }
    var sample by remember { mutableStateOf<Pair<Bitmap, Region>?>(null) }
    var status by remember { mutableStateOf("") }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) scope.launch {
            val decoded = withContext(Dispatchers.IO) {
                try { preview(context, uri) } catch (_: IOException) { null } catch (_: SecurityException) { null }
            }
            sample = decoded
            status = if (decoded == null) "无法读取，请选择横屏截图" else ""
        }
    }
    val content = sample?.second ?: Region.FULL
    val calibration = Calibration(content, adjustments)
    val box = adjustments[selection] ?: selection.bounds
    val open = selection == Zone.SHOP || selection == Zone.SHOP_STAGE
    val layout = MobileLayout(open, calibration)
    val boxes = when (selection) {
        Zone.SHOP -> layout.shopSlots
        Zone.ITEMS -> layout.inventory
        Zone.AUGMENTS -> layout.choices
        else -> listOf(calibration[selection])
    }
    Column(modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("识别校准", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.weight(1f))
            Text(status, style = MaterialTheme.typography.labelSmall, modifier = Modifier.widthIn(max = 140.dp))
            IconButton(onClick = { picker.launch("image/*") }) { Icon(Icons.Default.AddPhotoAlternate, "选择横屏截图") }
            IconButton(onClick = { adjustments = adjustments - selection; status = "当前区域已重置，待保存" }) {
                Icon(Icons.Default.RestartAlt, "重置当前区域")
            }
            IconButton(onClick = {
                val editor = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear()
                adjustments.forEach { (zone, r) -> editor.putString(zone.name, listOf(r.left, r.top, r.right, r.bottom).joinToString(",")) }
                editor.apply()
                status = "已保存"
            }) { Icon(Icons.Default.Save, "保存校准") }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Zone.entries.forEach { zone -> FilterChip(selection == zone, { selection = zone }, { Text(zone.label) }) }
        }
        val image = sample?.first
        val aspect = if (image != null) image.width.toFloat() / image.height else 2608f / 1200f
        Box(Modifier.widthIn(max = 760.dp).fillMaxWidth().aspectRatio(aspect).background(Color(0xFF142224))) {
            if (image != null) Image(image.asImageBitmap(), "校准预览", Modifier.matchParentSize())
            Canvas(Modifier.matchParentSize()) {
                fun outline(r: Region, color: Color, width: Float) = drawRect(color,
                    Offset(r.left * size.width, r.top * size.height), Size(r.width * size.width, r.height * size.height), style = Stroke(width))
                layout.avoid.forEach { outline(it, Color.White.copy(alpha = .4f), 1.dp.toPx()) }
                boxes.forEach { outline(it, Color(0xFF49FADC), 2.dp.toPx()) }
            }
        }
        fun change(r: Region) { adjustments = adjustments + (selection to r); status = "待保存" }
        EdgeSlider("左", box.left, 0f..(box.right - .005f)) { change(box.copy(left = it)) }
        EdgeSlider("右", box.right, (box.left + .005f)..1f) { change(box.copy(right = it)) }
        EdgeSlider("上", box.top, 0f..(box.bottom - .005f)) { change(box.copy(top = it)) }
        EdgeSlider("下", box.bottom, (box.top + .005f)..1f) { change(box.copy(bottom = it)) }
    }
}

@Composable
private fun EdgeSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, onValue: (Float) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label)
        Slider(value, onValue, Modifier.weight(1f), valueRange = range)
        Text("%.1f%%".format(value * 100), Modifier.width(68.dp), style = MaterialTheme.typography.labelMedium)
    }
}
