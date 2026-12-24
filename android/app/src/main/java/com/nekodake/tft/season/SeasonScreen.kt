package com.nekodake.tft.season

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.nekodake.tft.assets.GameIcon
import com.nekodake.tft.board.TeamPlanner
import com.nekodake.tft.data.Catalog
import com.nekodake.tft.data.Composition
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun SeasonScreen(catalog: Catalog, boardIds: List<String>, level: Int, emblems: Map<String, Int>,
                 highlighted: Set<String>, onHighlight: (Set<String>) -> Unit, modifier: Modifier = Modifier,
                 lockedTeamId: String? = null, ownedItems: List<String> = emptyList(),
                 ownedParts: List<String> = emptyList(), armoryIds: List<String> = emptyList(),
                 ownedAugments: List<String> = emptyList()) {
    val context = LocalContext.current.applicationContext
    var retry by remember { mutableIntStateOf(0) }
    var rules by remember { mutableStateOf<SeasonTools?>(null) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(retry) {
        failed = false
        try { rules = SeasonTools.load(context) }
        catch (error: CancellationException) { throw error }
        catch (_: Exception) { failed = true }
    }
    val tools = rules
    if (tools == null) {
        if (failed) TextButton(onClick = { retry++ }) { Text("赛季资料读取失败，重试") }
        else LinearProgressIndicator()
        return
    }
    var tab by rememberSaveable { mutableIntStateOf(if (armoryIds.any { it.isNotBlank() }) 4 else 0) }
    var board by rememberSaveable { mutableStateOf<ArrayList<String>?>(null) }
    var extras by rememberSaveable { mutableStateOf<ArrayList<String>?>(null) }
    var trialLevel by rememberSaveable { mutableIntStateOf(0) }
    var synced by rememberSaveable { mutableStateOf<ArrayList<String>?>(null) }
    var selected by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    var groupId by rememberSaveable { mutableIntStateOf(0) }
    val live = boardIds.distinct().filter { it in tools.champs }
    val liveExtras = emblems.flatMap { (id, n) -> List(n.coerceIn(0, 28)) { id } }
    val comps = remember(catalog) { catalog.comps.filterNot { it.id.startsWith("academy:") } }
    Column(modifier.fillMaxSize().padding(horizontal = 8.dp)) {
        TabRow(selectedTabIndex = tab) {
            listOf("史密奇", "合奏", "解锁", "神器", "锻造").forEachIndexed { i, label ->
                Tab(tab == i, onClick = { tab = i }) { Text(label, Modifier.padding(vertical = 12.dp), style = MaterialTheme.typography.labelMedium) }
            }
        }
        when (tab) {
            0 -> SolveView(tools, board ?: live, trialLevel.takeIf { it > 0 } ?: level, extras ?: liveExtras,
                synced?.toSet() ?: highlighted, comps, catalog.championHex,
                onBoard = { board = ArrayList(it) }, onLevel = { trialLevel = it }, onExtras = { extras = ArrayList(it) },
                onReset = { board = null; trialLevel = 0; extras = null; synced = null },
                onClear = { board = arrayListOf(); extras = arrayListOf(); synced = arrayListOf() })
            1 -> CollabView(tools, selected, groupId, comps, catalog.championHex, highlighted,
                onSelect = { selected = ArrayList(it); groupId = 0 }, onGroup = { groupId = it },
                onHighlight = { synced = null; onHighlight(it) }, onSync = { synced = ArrayList(it); tab = 0 })
            2 -> UnlockView(tools, catalog)
            3, 4 -> ArtifactView(tools, catalog, lockedTeamId, ownedItems.map(::baseItem),
                tab == 4, armoryIds, ownedParts, ownedAugments)
        }
    }
}

@Composable
internal fun Strip(content: @Composable RowScope.() -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically, content = content)
}

@Composable
private fun Picker(tools: SeasonTools, selected: List<String>, collab: Boolean, onSelect: (List<String>) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val options = remember(tools, query, collab) {
        val allowed = tools.groups.flatMap { it.units }.toSet()
        tools.champs.values.filter { c -> (!collab || c.id in allowed) &&
            "${c.name} ${c.english} ${tools.traitNames(c.traits)}".contains(query.trim(), true) }
            .sortedWith(compareBy({ it.cost }, { it.name }))
    }
    OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
        placeholder = { Text("英雄、英文名或羁绊") })
    if (options.isEmpty()) Text("没有匹配的英雄")
    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        items(options, key = { it.id }) { c ->
            val picked = c.id in selected
            FilterChip(picked, { onSelect(if (picked) selected - c.id else selected + c.id) },
                label = { Text("${c.name} ${c.cost}费") },
                leadingIcon = { GameIcon("champion", c.id, Modifier.size(26.dp), c.name) },
                enabled = collab || picked || selected.size < 11)
        }
    }
    if (selected.isNotEmpty()) Strip {
        selected.forEach { id -> InputChip(true, { onSelect(selected - id) }, { Text("${tools.champs[id]?.name} ×") }) }
    }
}

@Composable
private fun CopyTeam(codes: Map<String, String>, ids: List<String>) {
    val code = remember(codes, ids) { TeamPlanner(codes).encode(ids) }
    val clipboard = LocalClipboardManager.current
    var copied by remember(code) { mutableStateOf(false) }
    TextButton(enabled = code != null, onClick = { code?.let { clipboard.setText(AnnotatedString(it)); copied = true } }) {
        Icon(Icons.Default.ContentCopy, null, Modifier.size(16.dp))
        Text(when { code == null -> "暂无阵容码"; copied -> "已复制"; else -> "复制阵容码" })
    }
}

@Composable
private fun SolveView(tools: SeasonTools, board: List<String>, level: Int, extras: List<String>, collab: Set<String>,
                      comps: List<Composition>, codes: Map<String, String>, onBoard: (List<String>) -> Unit,
                      onLevel: (Int) -> Unit, onExtras: (List<String>) -> Unit, onReset: () -> Unit, onClear: () -> Unit) {
    val counts = extras.groupingBy { it }.eachCount()
    val presets = remember(comps) { comps.filter { SMEECH in it.champions }
        .sortedWith(compareBy({ it.meta?.avgPlace ?: 9.9 }, { -(it.meta?.count ?: 0) })).take(7) }
    var result by remember(board, level, counts, collab) { mutableStateOf<SolveResult?>(null) }
    LaunchedEffect(board, level, counts, collab) {
        result = withContext(Dispatchers.Default) { tools.solve(board, level, counts, collab) }
    }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        item { Strip {
            TextButton(onClick = onReset) { Text("同步当前盘面") }
            IconButton(onClick = onClear) { Icon(Icons.Default.DeleteOutline, "清空试算") }
            TextButton({ onLevel(level - 1) }, enabled = level > 1) { Text("−") }
            Text("${level} 级")
            TextButton({ onLevel(level + 1) }, enabled = level < 11) { Text("+") }
        } }
        item { Column { Picker(tools, board, false, onBoard) } }
        item { Strip {
            Text("纹章")
            tools.traits.values.filter { it.counted }.forEach { t ->
                val n = counts[t.id] ?: 0
                FilterChip(n > 0, { onExtras(extras + t.id) }, { Text("${t.name} +$n") }, enabled = n < 11)
            }
        } }
        if (counts.isNotEmpty()) item { Strip {
            counts.forEach { (id, n) -> InputChip(true, { onExtras(extras - id) }, { Text("${tools.traits[id]?.name} ×$n −") }) }
            TextButton({ onExtras(emptyList()) }) { Text("清除纹章") }
        } }
        if (collab.isNotEmpty()) item { Text("本局合奏：${tools.names(collab)}") }
        val solved = result
        if (solved == null) item { LinearProgressIndicator() } else {
            val base = solved.base
            item { Column {
                Text("非单人羁绊 ${base.active.size} / 9 · ${if (base.ready) "达标" else "还差 ${9 - base.active.size} 个"}",
                    style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                if (solved.hadSmeech) Text("解锁前试算已排除史密奇")
                Text(if (level < 9) "需升至 9 级，按 9 人口试算" else "达标后下一波商店必刷史密奇")
                if (base.active.isNotEmpty()) Text("已激活：" + base.active.joinToString("、") { "${it.trait.name} ${it.count}（${it.tier}档）" })
                if (base.pending.isNotEmpty()) Text("差一张：${tools.traitNames(base.pending.map { it.id })}")
                if (base.unique.isNotEmpty()) Text("专属不计：${tools.traitNames(base.unique.map { it.id })}")
                if (!base.ready && solved.solutions.isEmpty()) Text("换下至多 2 张、补入至多 3 张的候选中暂无方案")
            } }
            items(solved.solutions) { sol -> Column {
                HorizontalDivider()
                Text("${sol.gold} 金 · " + (if (sol.drop.isEmpty()) "空位" else "下 ${tools.names(sol.drop)}") + " → 上 ${tools.names(sol.add)}")
                Text("补亮 ${sol.newTraits.joinToString("、")} · 共 ${sol.total} 个")
                CopyTeam(codes, base.units - sol.drop.toSet() + sol.add)
            } }
            items(tools.tips(board)) { tip -> Text(tip, style = MaterialTheme.typography.bodySmall) }
        }
        if (presets.isNotEmpty()) item { Text("MetaTFT 史密奇阵容", style = MaterialTheme.typography.titleSmall) }
        items(presets) { c -> TextButton({ onBoard(c.champions.filter { it in tools.champs && it != SMEECH }); onLevel(9); onExtras(emptyList()) }) {
            Text("${c.name} · 均名 ${c.meta?.avgPlace ?: "暂无"} · ${c.meta?.count ?: 0} 场")
        } }
    }
}

@Composable
private fun CollabView(tools: SeasonTools, selected: List<String>, groupId: Int, comps: List<Composition>,
                       codes: Map<String, String>, highlighted: Set<String>, onSelect: (List<String>) -> Unit,
                       onGroup: (Int) -> Unit, onHighlight: (Set<String>) -> Unit, onSync: (List<String>) -> Unit) {
    val groups = tools.match(selected)
    val group = groups.find { it.id == groupId } ?: groups.find { it.units.toSet() == highlighted } ?: groups.firstOrNull()
    val report = remember(group, comps) { group?.let { tools.report(it.units, comps) } }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        item { Strip {
            Text("匹配 ${groups.size} / ${tools.groups.size} 组")
            TextButton({ onSelect(emptyList()) }) { Text("重选") }
            if (highlighted.isNotEmpty()) TextButton({ onHighlight(emptySet()) }) { Text("关闭商店高亮") }
        } }
        item { Column { Picker(tools, selected, true, onSelect) } }
        if (group == null || report == null) item { Text("没有同时包含这些英雄的组合") } else {
            item { LazyRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                items(groups, key = { it.id }) { g -> FilterChip(group.id == g.id, { onGroup(g.id) }, { Text("第 ${g.id} 组") }) }
            } }
            item { Column {
                Text("${report.grade} 级 · ${report.score} 分 · ${report.verdict}", color = MaterialTheme.colorScheme.primary)
                Text(tools.names(report.units))
                Strip {
                    val active = highlighted == report.units.toSet()
                    FilterChip(active, { onHighlight(if (active) emptySet() else report.units.toSet()) }, { Text(if (active) "商店已高亮" else "商店高亮") })
                    TextButton({ onSync(report.units) }) { Text("同步试算") }
                    CopyTeam(codes, report.units + SONA)
                }
                Text("开局：${tools.names(report.opener)}")
                Text("10 级客串：${report.band.name} · ${report.band.note}")
                if (report.pending.isNotEmpty()) Text("差一张：${tools.traitNames(report.pending.map { it.id })}")
                report.reasons.forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
                Text("转阵建议", style = MaterialTheme.typography.titleMedium)
                if (report.pivots.isEmpty()) Text("暂无重叠两张以上的 MetaTFT 阵容")
            } }
            items(report.pivots) { pivot -> Text("${pivot.comp.name} · 均名 ${pivot.comp.meta?.avgPlace ?: "暂无"} · 留 ${tools.names(pivot.overlap)}") }
        }
    }
}

@Composable
private fun UnlockView(tools: SeasonTools, catalog: Catalog) {
    var query by rememberSaveable { mutableStateOf("") }
    var cost by rememberSaveable { mutableIntStateOf(0) }
    val stats = remember(catalog) { catalog.unitStats.associateBy { it.unitId } }
    val rows = tools.unlocks(query, cost.takeIf { it != 0 }, stats.mapValues { it.value.avg ?: 9.9 })
    LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        item { OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
            placeholder = { Text("英雄、英文名、羁绊或解锁条件") }) }
        item { Strip {
            Text("${rows.size} 位")
            (listOf(0) + tools.unlocks().map { it.cost }.distinct()).forEach { n ->
                FilterChip(cost == n, { cost = n }, { Text(if (n == 0) "全部" else "$n 费") })
            }
        } }
        if (rows.isEmpty()) item { Text("未找到英雄，请更换关键词或费用") }
        items(rows, key = { it.id }) { c -> Column {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GameIcon("champion", c.id, Modifier.size(36.dp), c.name)
                Text("${c.name} ${c.english} · ${c.cost} 费 · ${tools.traitNames(c.traits)}", style = MaterialTheme.typography.titleSmall)
            }
            Text((c.level?.let { "${it} 级 · " } ?: "") + c.condition.orEmpty())
            stats[c.id]?.let { s -> Text("均名 ${s.avg ?: "暂无"} · 登场 ${s.pick?.let { "%.1f%%".format(it * 100) } ?: "暂无"}", style = MaterialTheme.typography.bodySmall) }
            HorizontalDivider()
        } }
    }
}
