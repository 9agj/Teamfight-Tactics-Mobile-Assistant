package com.nekodake.tft.season

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.nekodake.tft.assets.GameIcon
import com.nekodake.tft.data.Catalog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun ArtifactView(tools: SeasonTools, catalog: Catalog, locked: String?, held: List<String>,
                          armory: Boolean, observed: List<String>, parts: List<String>, augments: List<String>) {
    val context = LocalContext.current.applicationContext
    var retry by remember { mutableIntStateOf(0) }
    var rows by remember(catalog, locked, held, retry) { mutableStateOf<List<Artifact>?>(null) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(catalog, locked, held, retry) {
        failed = false
        try {
            val profiles = withContext(Dispatchers.IO) {
                context.assets.open("season_artifacts.json").bufferedReader().use { parseProfiles(it.readText()) }
            }
            rows = withContext(Dispatchers.Default) { artifacts(catalog, profiles, locked, held) }
        } catch (error: CancellationException) { throw error }
        catch (_: Exception) { failed = true }
    }
    val all = rows
    if (all == null) {
        if (failed) TextButton({ retry++ }) { Text("神器数据读取失败，重试") } else LinearProgressIndicator()
        return
    }
    if (armory) {
        ArmoryView(catalog, all, observed, locked, held, parts, augments)
        return
    }
    var query by rememberSaveable { mutableStateOf("") }
    var role by rememberSaveable { mutableStateOf("") }
    var selected by rememberSaveable { mutableStateOf("") }
    val names = remember(catalog) { catalog.items.associate { it.id to it.nameZh } }
    fun Fit.label() = tools.names(listOf(holder)) + (replacement?.let { " · 替 ${names[it] ?: it}" } ?: "")
    val visible = all.filter { row ->
        val profile = row.profile
        (role.isEmpty() || profile.role == role || role == "carry_ad" && profile.role == "carry_as") &&
            "${row.item.nameZh} ${row.item.nameEn} ${profile.tag} ${profile.tip} ${tools.names(profile.champions)}".contains(query.trim(), true)
    }
    val best = bestArtifacts(all)
    val detail = visible.find { it.item.id == selected } ?: visible.firstOrNull()
    LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (best.isNotEmpty()) item { Column {
            Text("当前锁阵 · 神器优先级", style = MaterialTheme.typography.titleMedium)
            Strip { best.forEach { row ->
                SuggestionChip({ role = ""; query = ""; selected = row.item.id },
                    { Text("${row.item.nameZh} · ${row.locked?.label()}") })
            } }
        } }
        item { OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
            placeholder = { Text("神器名、效果、适配英雄") }) }
        item { Strip {
            mapOf("" to "全部", "carry_ap" to "法系", "carry_ad" to "物理 / 攻速", "carry_melee" to "近战",
                "tank" to "主坦", "flex" to "通用").forEach { (id, label) ->
                FilterChip(role == id, { role = id }, { Text(label) })
            }
        } }
        if (visible.isEmpty()) item { Text(if (all.isEmpty()) "暂无神器，请更新赛季数据" else "没有匹配的神器") }
        items(visible, key = { it.item.id }) { row -> Column {
            val p = row.placement
            Card(onClick = { selected = row.item.id }, Modifier.fillMaxWidth()) {
                Row(Modifier.padding(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    GameIcon("item", row.item.id, Modifier.size(36.dp), row.item.nameZh)
                    Column {
                        Text("${row.item.nameZh} · ${row.profile.tag}", color = MaterialTheme.colorScheme.primary)
                        Text(if (p.count == 0L) "暂无对局样本" else "${p.tier} 级 · 均名 %.2f · 前四 %.1f%% · 吃鸡 %.1f%% · %d 场".format(p.avg, p.top4 * 100, p.win * 100, p.count),
                            style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            if (detail == row) {
                Text(row.profile.tip)
                if (row.item.description.isNotBlank()) Text(row.item.description.replace(Regex("<[^>]+>"), " "), style = MaterialTheme.typography.bodySmall)
                Text("适配：${tools.names(row.profile.champions)}")
                Text("可替：${row.profile.replaces.joinToString("、") { names[it] ?: it }}")
                row.notes.forEach { Text(it, color = MaterialTheme.colorScheme.primary) }
                row.locked?.let { Text(if (it.score >= .45) "当前阵容：${it.label()}" else "与当前阵容契合度较低") }
                row.teams.forEach { Text("${it.comp.name} · ${it.label()}", style = MaterialTheme.typography.bodySmall) }
            }
        } }
    }
}
