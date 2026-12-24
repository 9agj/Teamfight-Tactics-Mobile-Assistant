package com.nekodake.tft.season

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.nekodake.tft.assets.GameIcon
import com.nekodake.tft.data.Catalog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private fun family(id: String) = when {
    "Component_" in id -> "散件"
    "Artifact" in id -> "神器"
    "Radiant" in id -> "光明"
    else -> "成装"
}

@Composable
internal fun ArmoryView(catalog: Catalog, all: List<Artifact>, observed: List<String>, locked: String?,
                        held: List<String>, parts: List<String>, augments: List<String>) {
    val context = LocalContext.current.applicationContext
    var retry by remember { mutableIntStateOf(0) }
    var radiant by remember { mutableStateOf<Map<String, Radiant>?>(null) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(retry) {
        failed = false
        try {
            radiant = withContext(Dispatchers.IO) {
                context.assets.open("season_radiant.json").bufferedReader().use { parseRadiants(it.readText()) }
            }
        } catch (error: CancellationException) { throw error }
        catch (_: Exception) { failed = true }
    }
    val tiers = radiant
    if (tiers == null) {
        if (failed) TextButton({ retry++ }) { Text("光明装备资料读取失败，重试") } else LinearProgressIndicator()
        return
    }
    val names = remember(catalog) { catalog.items.associate { it.id to it.nameZh } }
    var manual by rememberSaveable { mutableStateOf<ArrayList<String>?>(null) }
    var kind by rememberSaveable { mutableStateOf("") }
    var cursor by rememberSaveable { mutableIntStateOf(0) }
    var query by rememberSaveable { mutableStateOf("") }
    val category = kind.ifBlank { observed.firstOrNull { it.isNotBlank() }?.let(::family) ?: "神器" }
    val count = if (category == "光明") 5 else 4
    val selected = List(count) { i -> (manual ?: observed).getOrNull(i)?.takeIf { family(it) == category }.orEmpty() }
    val options = remember(catalog, category, query) {
        catalog.items.filter { item -> family(item.id) == category && "Chest" !in item.id &&
            (category != "成装" || item.components.size == 2 && "Emblem" !in item.id && "Tactician" !in item.id) &&
            "${item.nameZh} ${item.nameEn} ${item.id}".contains(query.trim(), true) }
    }
    val target = cursor.coerceIn(selected.indices)
    val ranking = remember(catalog, selected, tiers, all, locked, held, parts, augments) {
        rankArmory(catalog, selected, tiers, all, locked, held, parts, augments)
    }
    fun change(id: String) {
        val next = ArrayList(selected)
        next[target] = id
        manual = next
        kind = category
        if (id.isNotBlank()) {
            cursor = next.indexOfFirst { it.isEmpty() }.takeIf { it >= 0 } ?: target
            query = ""
        }
    }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        item { Strip {
            listOf("神器", "光明", "成装", "散件").forEach { label ->
                FilterChip(category == label, { kind = label; manual = arrayListOf(); cursor = 0; query = "" }, { Text(label) })
            }
            TextButton({ manual = null; kind = ""; cursor = 0; query = "" }) { Text("同步识别") }
        } }
        item { Text(ranking.firstOrNull()?.let { "优先第 ${it.slot + 1} 格 · ${names[it.id] ?: it.id} · ${it.summary}" }
            ?: "暂无选项", color = MaterialTheme.colorScheme.primary) }
        item { Strip {
            selected.forEachIndexed { index, id ->
                FilterChip(index == target, { cursor = index }, { Text("${index + 1} ${names[id] ?: "空"}") })
            }
            TextButton({ change("") }) { Text("清空此格") }
        } }
        item { OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
            placeholder = { Text("搜索${category} · 第 ${target + 1} 格") }) }
        if (options.isEmpty()) item { Text("暂无匹配装备") }
        item { LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(options, key = { it.id }) { item ->
                FilterChip(selected[target] == item.id, { change(item.id) }, { Text(item.nameZh) },
                    leadingIcon = { GameIcon("item", item.id, Modifier.size(24.dp), item.nameZh) })
            }
        } }
        items(ranking, key = { it.slot }) { row -> Column {
            HorizontalDivider()
            Text("第 ${row.slot + 1} 格 · ${names[row.id] ?: row.id} · ${row.tier} 级 · %.2f 分".format(row.score))
            Text(row.summary, style = MaterialTheme.typography.bodySmall)
        } }
    }
}
