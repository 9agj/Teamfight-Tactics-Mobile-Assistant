package com.nekodake.tft.library

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.nekodake.tft.MatchSnapshot
import com.nekodake.tft.MatchStore
import com.nekodake.tft.assets.GameIcon
import com.nekodake.tft.board.CustomTeamEditor
import com.nekodake.tft.board.BoardPreview
import com.nekodake.tft.board.TeamPlanner
import com.nekodake.tft.board.boardCells
import com.nekodake.tft.board.toComposition
import com.nekodake.tft.data.Catalog
import java.util.Locale

@Composable
fun LibraryScreen(
    catalog: Catalog, state: MatchSnapshot, store: MatchStore, modifier: Modifier = Modifier,
    compact: Boolean = false, onEdit: ((String?) -> Unit)? = null,
) {
    val index = remember(catalog, state.customTeams) { LibraryIndex(catalog, state.customTeams.map { it.toComposition() }) }
    var sourceName by rememberSaveable { mutableStateOf((index.entries.firstOrNull()?.source ?: Source.META).name) }
    var goalName by rememberSaveable { mutableStateOf(Goal.WIN.name) }
    var query by rememberSaveable { mutableStateOf("") }
    var all by rememberSaveable { mutableStateOf(false) }
    var poolOnly by rememberSaveable { mutableStateOf(false) }
    var matchBoard by rememberSaveable { mutableStateOf(false) }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var editing by rememberSaveable { mutableStateOf(false) }
    var editSource by rememberSaveable { mutableStateOf<String?>(null) }
    fun requestEdit(sourceId: String?) {
        if (compact && onEdit != null) onEdit(sourceId) else {
            editSource = sourceId
            editing = true
        }
    }
    if (editing && !compact) {
        CustomTeamEditor(
            catalog = catalog,
            sourceId = editSource,
            teams = state.customTeams,
            onChange = store::setCustomTeams,
            onClose = { editing = false },
            modifier = modifier,
        )
        return
    }
    val source = Source.valueOf(sourceName)
    val board = (state.activeUnits + state.board.mapNotNull { it?.unitId }).toSet()
    val rows = remember(index, source, goalName, query, all, poolOnly, state.recommendedPool,
        state.ownedParts, state.ownedItems, matchBoard, board) {
        index.search(source, Goal.valueOf(goalName), query, all, state.recommendedPool.takeIf { poolOnly },
            state.ownedParts, state.ownedItems, if (matchBoard) board else emptySet())
    }
    val detail = index.entries.find { it.comp.id == selected }
    val listScroll = rememberLazyListState()
    val padding = if (compact) 6.dp else 14.dp
    LazyColumn(modifier.fillMaxSize(), state = if (detail == null) listScroll else rememberLazyListState(),
        contentPadding = PaddingValues(padding), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (detail == null) {
            item("search") {
                OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().testTag("library-search"),
                    singleLine = true, label = { Text("搜阵容、英雄、羁绊、装备 · 中 / EN") },
                    trailingIcon = { if (query.isNotEmpty()) TextButton({ query = "" }) { Text("清空") } })
                Strip {
                    Source.entries.forEach { option ->
                        Chip(option.label, source == option) { sourceName = option.name }
                    }
                    if (!compact || onEdit != null) TextButton({ requestEdit(null) }) { Text("新建阵容") }
                }
                Strip {
                    if (source == Source.META) Goal.entries.forEach { goal ->
                        Chip(goal.label, goal.name == goalName) { goalName = goal.name }
                    }
                    Chip(if (all) "全部" else "前 15", all) { all = !all }
                    Chip("推荐池 ${state.recommendedPool.size}", poolOnly) { poolOnly = !poolOnly }
                    if (board.isNotEmpty()) Chip("上场数优先", matchBoard) { matchBoard = !matchBoard }
                }
                val locked = index.entries.find { it.comp.id == state.lockedTeamId }
                if (locked != null) TextButton({ selected = locked.comp.id }) { Text("已锁阵 · ${locked.comp.name} ›") }
            }
        } else {
            item("header") {
                TextButton({ selected = null }) { Text("‹ 返回阵容库") }
                Text(detail.comp.name, style = MaterialTheme.typography.titleLarge)
                Text(detail.summary(), style = MaterialTheme.typography.bodySmall)
                Strip {
                    Actions(detail, state, store)
                    if (!compact || onEdit != null) TextButton({ requestEdit(detail.comp.id) }) {
                        Text(if (detail.source == Source.CUSTOM) "编辑" else "克隆编辑")
                    }
                    TeamCode(catalog, detail)
                }
            }
        }
        item("inventory") { Inventory(catalog, index, state, store) }
        if (detail == null) {
            item("scope") {
                val scope = when (source) {
                    Source.ACADEMY -> "专家评级 · 非实战胜率"
                    Source.META -> "平滑排序 · 展示原始统计"
                    Source.CUSTOM -> "本机保存"
                }
                Text("$scope · ${rows.size} 阵容 · ${catalog.patch} ${catalog.fetchedAt}", style = MaterialTheme.typography.bodySmall)
                if (rows.isEmpty()) Text(when {
                    poolOnly -> "推荐池暂无匹配，关闭筛选后可加入阵容。"
                    source == Source.CUSTOM -> "未找到自建阵容，可新建或从其他榜单克隆。"
                    index.entries.none { it.source == source } -> "该来源暂无快照，请在设置中更新数据。"
                    else -> "暂无匹配，试试切换全部或清空关键词。"
                })
            }
            items(rows, key = { "team:${it.comp.id}" }) { row ->
                Card(onClick = { selected = row.comp.id }, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(10.dp)) {
                        Text(row.comp.name, style = MaterialTheme.typography.titleMedium)
                        Text(row.summary(), style = MaterialTheme.typography.bodySmall)
                        Strip { row.comp.champions.forEach { IconName("champion", it, index) } }
                        if (state.ownedParts.isNotEmpty() || state.ownedItems.isNotEmpty()) {
                            Text("命中 ${row.hits} 散件当量 · 可选合成 ${row.options.size} 种", color = MaterialTheme.colorScheme.primary)
                        }
                        Strip {
                            Actions(row, state, store)
                            TextButton({ selected = row.comp.id }) { Text("详情 ›") }
                        }
                    }
                }
            }
        } else {
            item("gear:${detail.comp.id}") { GearDetails(detail, index, state) }
            item("board:${detail.comp.id}") {
                val comp = detail.comp
                val custom = state.customTeams.find { it.id == comp.id }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("成型站位", style = MaterialTheme.typography.titleMedium)
                    if (comp.positioning.none { it.isNotEmpty() }) Text("来源未标站位，仅按名单排列")
                    BoardPreview(catalog, custom?.board?.takeIf { it.isNotEmpty() } ?: boardCells(comp), Modifier.fillMaxWidth())
                    val missing = comp.champions.distinct() - board
                    Text(if (missing.isEmpty()) "已全部上场" else "上场缺口：${missing.labels(index)}")
                    if (comp.conditions.isNotEmpty()) Text("前置：${comp.conditions.joinToString("、")}")
                    if (comp.pace.isNotBlank()) Text("节奏：${comp.pace}")
                    if (comp.threeStar.isNotEmpty()) Text("追三：${comp.threeStar.labels(index)}")
                    Text("前期过渡", style = MaterialTheme.typography.titleMedium)
                    if (custom != null && custom.earlyBoard.any { it?.unitId != null }) BoardPreview(catalog, custom.earlyBoard)
                    TransitionHints(comp, catalog, index)
                    if (comp.flex.isNotEmpty()) Text("升人口补强：${comp.flex.labels(index)}")
                    if (comp.guide.isNotBlank()) Text(comp.guide)
                }
            }
        }
    }
}

private fun Entry.summary(): String {
    if (source == Source.ACADEMY) return "TFT Academy · ${tier.ifEmpty { "未评级" }}"
    if (source == Source.CUSTOM) return "我的阵容"
    val meta = comp.meta ?: return "MetaTFT · 无统计"
    fun percent(rate: Double?) = rate?.let { String.format(Locale.ROOT, "%.1f%%", it * 100) } ?: "—"
    return "吃鸡 ${percent(meta.winRate)} · 前四 ${percent(meta.top4Rate)} · 均名 ${meta.avgPlace?.let { String.format(Locale.ROOT, "%.2f", it) } ?: "—"} · ${meta.count} 局"
}

@Composable
private fun Actions(row: Entry, state: MatchSnapshot, store: MatchStore) {
    val id = row.comp.id
    val locked = state.lockedTeamId == id
    val pool = state.recommendedPool
    Chip(if (locked) "解除锁阵" else "锁阵", locked) { store.setLockedTeam(if (locked) null else id) }
    Chip(if (id in pool) "移出推荐池" else "加入推荐池", id in pool) {
        store.setRecommendedPool(if (id in pool) pool - id else pool + id)
    }
}

@Composable
private fun TeamCode(catalog: Catalog, entry: Entry) {
    val clipboard = LocalClipboardManager.current
    val code = remember(catalog, entry) { TeamPlanner(catalog.championHex, catalog.season).encode(entry.comp.champions) }
    TextButton({ code?.let { clipboard.setText(AnnotatedString(it)) } }, enabled = code != null) {
        Text(if (code == null) "暂无阵容码" else "复制阵容码")
    }
}

@Composable
private fun Inventory(catalog: Catalog, index: LibraryIndex, state: MatchSnapshot, store: MatchStore) {
    var mode by rememberSaveable { mutableIntStateOf(0) }
    var filter by rememberSaveable { mutableStateOf("") }
    Strip {
        Chip("散件 ${state.ownedParts.size}", mode == 1) { mode = if (mode == 1) 0 else 1 }
        Chip("已有装备 ${state.ownedItems.size}", mode == 2) { mode = if (mode == 2) 0 else 2 }
    }
    if (mode == 0) return
    val parts = mode == 1
    val held = if (parts) state.ownedParts else state.ownedItems
    fun update(ids: List<String>) = if (parts) store.setOwnedParts(ids) else store.setOwnedItems(ids)
    if (!parts) OutlinedTextField(filter, { filter = it }, Modifier.fillMaxWidth(), singleLine = true,
        label = { Text("搜索已有成装") })
    val ids = if (parts) index.parts else catalog.items.filter {
        it.id !in index.parts && (it.nameZh.contains(filter, true) || it.nameEn.contains(filter, true) || it.id.contains(filter, true))
    }.map { it.id }
    if (ids.isEmpty()) Text(if (parts) "当前快照无散件配方" else "无匹配装备")
    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        items(ids, key = { it }) { id ->
            OutlinedButton({ update(held + id) }, enabled = held.count { it == id } < 99,
                contentPadding = PaddingValues(5.dp)) { IconName("item", id, index) }
        }
    }
    if (held.isNotEmpty()) Strip {
        held.groupingBy { it }.eachCount().forEach { (id, count) ->
            TextButton({ update(held - id) }) { Text("− ${index.name(id)} ×$count") }
        }
        TextButton({ update(emptyList()) }) { Text("清空${if (parts) "散件" else "成装"}") }
    }
}

@Composable
internal fun Strip(content: @Composable RowScope.() -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically, content = content)
}

@Composable
internal fun Chip(text: String, active: Boolean, click: () -> Unit) {
    FilterChip(selected = active, onClick = click, label = { Text(text) })
}

@Composable
internal fun IconName(kind: String, id: String, index: LibraryIndex) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        GameIcon(kind, id, Modifier.size(34.dp), index.name(id))
        Text(index.name(id), style = MaterialTheme.typography.labelSmall)
    }
}

internal fun List<String>.labels(index: LibraryIndex) = joinToString("、", transform = index::name)
