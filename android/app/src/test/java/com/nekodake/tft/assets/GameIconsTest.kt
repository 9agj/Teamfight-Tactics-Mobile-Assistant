package com.nekodake.tft.assets

import android.content.Context
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.security.MessageDigest

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class GameIconsTest {
    @Test fun completeAndDecodable() {
        val context: Context = RuntimeEnvironment.getApplication()
        val index = context.assets.open("icons/index.json").bufferedReader().use { JSONObject(it.readText()) }
        val rows = index.getJSONArray("entries")
        val paths = mutableMapOf<String, String>()
        val ids = mutableMapOf<String, MutableSet<String>>()
        repeat(rows.length()) { position ->
            val row = rows.getJSONObject(position)
            val path = row.getString("path")
            val hash = row.getString("sha256")
            val kind = row.getString("kind")
            val id = row.getString("id")
            assertTrue(ids.getOrPut(kind) { mutableSetOf() }.add(id))
            if (hash !in paths) {
                val data = context.assets.open(path).use { it.readBytes() }
                val actual = MessageDigest.getInstance("SHA-256").digest(data)
                assertEquals(hash, actual.joinToString("") { "%02x".format(it) })
                paths[hash] = path
            }
            assertEquals(paths[hash], path)
            val bitmap = requireNotNull(GameIcons.decode(context, kind, id)) { "$kind:$id" }
            assertEquals(row.getInt("width"), bitmap.width)
            assertEquals(row.getInt("height"), bitmap.height)
            bitmap.recycle()
        }
        for (kind in listOf("champion", "item", "trait", "augment")) {
            val entries = GameIcons.entries(context, kind)
            assertTrue(entries.isNotEmpty())
            assertEquals(ids[kind], entries.keys)
        }
        assertTrue(ids.getValue("item").containsAll(listOf("DA_Manager19_Emblem", "DA_GlitterBomb19_Emblem")))
        assertNotNull(GameIcons.decode(context, "champion", "阿狸"))
        assertNull(GameIcons.decode(context, "champion", "../missing"))
    }
}
