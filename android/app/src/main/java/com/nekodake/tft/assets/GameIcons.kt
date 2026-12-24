package com.nekodake.tft.assets

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException

object GameIcons {
    private class Group {
        val names = linkedMapOf<String, String>()
        val paths = mutableMapOf<String, String>()
    }

    @Volatile private var groups: Map<String, Group>? = null
    private val previews = object : LruCache<String, Bitmap>(8 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount
    }

    private fun group(context: Context, kind: String): Group? {
        val index = groups ?: synchronized(this) {
            groups ?: readIndex(context).also { groups = it }
        }
        return index[kind]
    }

    private fun readIndex(context: Context): Map<String, Group> = try {
        val entries = context.assets.open("icons/index.json").bufferedReader().use {
            JSONObject(it.readText()).getJSONArray("entries")
        }
        val result = mutableMapOf<String, Group>()
        repeat(entries.length()) { i ->
            val row = entries.getJSONObject(i)
            val group = result.getOrPut(row.getString("kind")) { Group() }
            val id = row.getString("id")
            val name = row.getString("name")
            val path = row.getString("path")
            group.names[id] = name
            group.paths[id.lowercase()] = path
            // Several skins can share a translated name. Explicit IDs take priority.
            if (name.isNotBlank()) group.paths.putIfAbsent(name.lowercase(), path)
        }
        result
    } catch (_: IOException) {
        emptyMap()
    } catch (_: JSONException) {
        emptyMap()
    }

    fun entries(context: Context, kind: String): Map<String, String> =
        group(context, kind)?.names.orEmpty()

    private fun path(context: Context, kind: String, id: String) =
        group(context, kind)?.paths?.get(id.trim().lowercase())

    private fun load(context: Context, path: String) = try {
        context.assets.open(path).use { BitmapFactory.decodeStream(it) }
    } catch (_: IOException) {
        null
    }

    /** Caller owns the returned bitmap. Run on a worker, not in composition. */
    fun decode(context: Context, kind: String, id: String): Bitmap? =
        path(context, kind, id)?.let { load(context, it) }

    internal fun preview(context: Context, kind: String, id: String): Bitmap? {
        val path = path(context, kind, id) ?: return null
        return previews.get(path) ?: load(context, path)?.also { previews.put(path, it) }
    }
}

@Composable
fun GameIcon(kind: String, id: String, modifier: Modifier = Modifier, label: String = id) {
    val context = LocalContext.current.applicationContext
    key(kind, id) {
        val bitmap = produceState<Bitmap?>(null) {
            value = withContext(Dispatchers.IO) { GameIcons.preview(context, kind, id) }
        }.value
        val bounds = modifier.size(32.dp)
        if (bitmap != null) {
            Image(bitmap.asImageBitmap(), contentDescription = label, modifier = bounds)
        } else {
            Box(bounds, contentAlignment = Alignment.Center) { Text(label.take(1), maxLines = 1) }
        }
    }
}
