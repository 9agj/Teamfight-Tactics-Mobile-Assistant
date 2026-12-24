package com.nekodake.tft.board

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.nekodake.tft.BoardSlot
import com.nekodake.tft.CustomTeam
import com.nekodake.tft.data.Catalog

private val draftSaver = Saver<CustomTeam, String>(
    save = { BoardStorage.encodeTeams(listOf(it)) },
    restore = { BoardStorage.decodeTeams(it).firstOrNull() },
)

private fun initialDraft(catalog: Catalog, sourceId: String?, saved: CustomTeam?): CustomTeam {
    if (saved != null) return saved.copy(board = saved.board.ifEmpty { fromUnits(saved.unitIds) })
    val template = catalog.comps.firstOrNull { it.id == sourceId }
    val board = template?.let(::boardCells) ?: fromUnits(emptyList())
    val early = fromUnits(template?.transition.orEmpty()).map { slot ->
        val id = slot?.unitId ?: return@map null
        slot.copy(itemIds = template?.items?.get(id).orEmpty().take(3))
    }
    return CustomTeam(id = customId(), name = template?.let { "${it.name} (副本)" }.orEmpty(),
        unitIds = board.ids(), board = board, earlyBoard = early, notes = template?.guide.orEmpty(), season = catalog.season)
}

@Composable
fun CustomTeamEditor(
    catalog: Catalog,
    sourceId: String?,
    teams: List<CustomTeam>,
    onChange: (List<CustomTeam>) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val existing = teams.firstOrNull { it.id == sourceId }
    var draft by rememberSaveable(sourceId, stateSaver = draftSaver) { mutableStateOf(initialDraft(catalog, sourceId, existing)) }
    var early by rememberSaveable(sourceId) { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    val cells = if (early) draft.earlyBoard else draft.board
    val edit: (List<BoardSlot?>) -> Unit = { next ->
        draft = if (early) draft.copy(earlyBoard = next) else draft.copy(board = next, unitIds = next.ids())
    }
    fun save(team: CustomTeam) {
        val normalized = team.copy(name = team.name.trim().ifBlank { "未命名自建阵容" }, unitIds = team.board.ids())
        onChange(listOf(normalized) + teams.filterNot { it.id == normalized.id })
        onClose()
    }
    Column(modifier.fillMaxSize().imePadding().padding(12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose) { Icon(Icons.Default.Close, "取消编辑") }
            Text(if (existing != null) "编辑阵容" else "新建阵容", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            if (existing != null) {
                IconButton(onClick = { deleting = true }) { Icon(Icons.Default.Delete, "删除阵容") }
                IconButton(enabled = draft.unitIds.isNotEmpty(), onClick = { save(draft.duplicate()) }) {
                    Icon(Icons.Default.ContentCopy, "另存为副本")
                }
            }
            Button(onClick = { save(draft) }, enabled = draft.unitIds.isNotEmpty()) { Text("保存") }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(draft.name, { draft = draft.copy(name = it.take(80)) }, Modifier.fillMaxWidth(),
                singleLine = true, label = { Text("阵容名称") })
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                FilterChip(!early, { early = false }, { Text("成型 ${draft.board.ids().size}") })
                FilterChip(early, { early = true }, { Text("过渡 ${draft.earlyBoard.ids().size}") })
            }
            BoardEditor(catalog, cells, edit, Modifier.widthIn(max = 620.dp).align(Alignment.CenterHorizontally))
            if (draft.unitIds.isEmpty()) Text("成型阵容尚无英雄", style = MaterialTheme.typography.bodySmall)
            key(early) { PlannerControls(catalog, cells, edit) }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (pace in listOf("5级赌狗", "6级赌狗", "7级赌狗", "速8", "速9", "灵活运营")) {
                    FilterChip(draft.pace == pace, { draft = draft.copy(pace = pace) }, { Text(pace) })
                }
            }
            OutlinedTextField(draft.tempoNote, { draft = draft.copy(tempoNote = it.take(500)) }, Modifier.fillMaxWidth(),
                label = { Text("节奏提示") })
            OutlinedTextField(draft.notes, { draft = draft.copy(notes = it.take(4000)) }, Modifier.fillMaxWidth(),
                minLines = 2, label = { Text("运营备注") })
        }
    }
    if (deleting) AlertDialog(onDismissRequest = { deleting = false }, title = { Text("删除「${existing?.name.orEmpty()}」？") },
        dismissButton = { TextButton(onClick = { deleting = false }) { Text("取消") } },
        confirmButton = { TextButton(onClick = { onChange(teams.filterNot { it.id == sourceId }); onClose() }) { Text("删除") } })
}

@Composable
private fun PlannerControls(catalog: Catalog, cells: List<BoardSlot?>, edit: (List<BoardSlot?>) -> Unit) {
    val context = LocalContext.current
    val codec = remember(catalog.championHex, catalog.season) { TeamPlanner(catalog.championHex, catalog.season) }
    val encoded = codec.encode(cells.ids())
    var input by rememberSaveable { mutableStateOf("") }
    val names = remember(catalog.champions) { catalog.champions.associate { it.id to it.nameZh } }
    val decoded = codec.decode(input)?.takeIf { ids -> ids.all { it in names } }
    var notice by remember(cells) { mutableStateOf("") }
    if (catalog.championHex.isEmpty()) {
        Text("本赛季暂无阵容码映射，请更新数据。")
        return
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(input, { input = it.take(100) }, Modifier.weight(1f), singleLine = true,
            label = { Text("小队规划器阵容码") }, isError = input.isNotBlank() && decoded == null)
        IconButton(enabled = encoded != null, onClick = {
            val clipboard = context.getSystemService(ClipboardManager::class.java)
            if (clipboard != null && encoded != null) {
                clipboard.setPrimaryClip(ClipData.newPlainText("阵容码", encoded))
                notice = "已复制当前阵容码"
            } else notice = "剪贴板不可用"
        }) { Icon(Icons.Default.ContentCopy, "复制当前阵容码") }
    }
    val exported = encoded?.let(codec::decode).orEmpty()
    val missing = cells.ids() - exported.toSet()
    if (missing.isNotEmpty()) Text("未编码 ${missing.size} 名：" + missing.joinToString("、") { names[it] ?: it },
        color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
    if (notice.isNotBlank()) Text(notice)
    if (decoded != null) {
        Text(decoded.joinToString("、") { names[it] ?: it })
        OutlinedButton(onClick = { edit(fromUnits(decoded)); input = "" }) { Text("导入并替换当前棋盘和装备") }
    } else if (input.isNotBlank()) Text("阵容码无效，或含未知的 S${catalog.season} 英雄。", color = MaterialTheme.colorScheme.error)
}
