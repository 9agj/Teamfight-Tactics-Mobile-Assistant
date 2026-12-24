package com.nekodake.tft.board

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.nekodake.tft.BoardSlot
import com.nekodake.tft.assets.GameIcon
import com.nekodake.tft.data.Catalog

private val hexagon = GenericShape { size, _ ->
    val w = size.width
    val h = size.height
    moveTo(w / 2, 0f)
    lineTo(w, h / 4)
    lineTo(w, h * .75f)
    lineTo(w / 2, h)
    lineTo(0f, h * .75f)
    lineTo(0f, h / 4)
    close()
}

@Composable
fun BoardPreview(catalog: Catalog, cells: List<BoardSlot?>, modifier: Modifier = Modifier) {
    BoardGrid(catalog, cells, modifier)
}

@Composable
fun BoardEditor(
    catalog: Catalog,
    cells: List<BoardSlot?>,
    onChange: (List<BoardSlot?>) -> Unit,
    modifier: Modifier = Modifier,
) {
    val board = List(28) { cells.getOrNull(it) }
    var selected by rememberSaveable { mutableIntStateOf(-1) }
    BoardGrid(catalog, board, modifier, { selected = it }, onChange)
    if (selected in board.indices) {
        SlotDialog(catalog, selected, board[selected], { selected = -1 }) { slot ->
            onChange(board.toMutableList().apply { this[selected] = slot })
            selected = -1
        }
    }
}

@Composable
private fun BoardGrid(
    catalog: Catalog,
    cells: List<BoardSlot?>,
    modifier: Modifier,
    onSelect: ((Int) -> Unit)? = null,
    onChange: ((List<BoardSlot?>) -> Unit)? = null,
) {
    val names = remember(catalog.champions) { catalog.champions.associate { it.id to it.nameZh } }
    val update by rememberUpdatedState(onChange)
    val select by rememberUpdatedState(onSelect)
    var target by remember(cells) { mutableStateOf<Int?>(null) }
    var source by remember(cells) { mutableStateOf<Int?>(null) }
    val input = if (onSelect == null) Modifier else Modifier
        .pointerInput(Unit) {
            detectTapGestures { p ->
                HexGrid.hit(p.x * HexGrid.WIDTH / size.width, p.y * HexGrid.HEIGHT / size.height)?.let { select?.invoke(it) }
            }
        }
        .pointerInput(cells) {
            fun hit(p: Offset) = HexGrid.hit(p.x * HexGrid.WIDTH / size.width, p.y * HexGrid.HEIGHT / size.height)
            fun reset() { source = null; target = null }
            detectDragGesturesAfterLongPress(
                onDragStart = { p -> source = hit(p)?.takeIf { cells[it]?.unitId != null } },
                onDrag = { change, _ ->
                    change.consume()
                    if (source != null) target = hit(change.position)
                },
                onDragEnd = {
                    val from = source
                    val to = target
                    if (from != null && to != null && from != to) update?.invoke(swapCells(cells, from, to))
                    reset()
                },
                onDragCancel = { reset() },
            )
        }
    BoxWithConstraints(modifier.fillMaxWidth().aspectRatio(2f).testTag("board-grid").then(input)) {
        val w = maxWidth / HexGrid.WIDTH
        val h = maxHeight / HexGrid.HEIGHT
        repeat(28) { index ->
            val slot = cells.getOrNull(index)
            val id = slot?.unitId
            val label = if (id == null) "空位" else names[id] ?: id
            val active = target == index || source == index
            val colors = MaterialTheme.colorScheme
            Box(Modifier.absoluteOffset(w * HexGrid.left(index), h * HexGrid.top(index))
                .size(w, h).padding(1.dp).clip(hexagon)
                .background(if (active) colors.primaryContainer else colors.surfaceVariant)
                .border(if (active) 2.dp else 1.dp, if (active) colors.primary else colors.outlineVariant, hexagon)
                .testTag("board-cell-$index").semantics(mergeDescendants = true) {
                    contentDescription = "第${index / 7 + 1}排第${index % 7 + 1}格 · $label"
                    if (onSelect != null) onClick("编辑") { onSelect(index); true }
                }, contentAlignment = Alignment.Center) {
                if (slot != null && id != null) {
                    GameIcon("champion", id, Modifier.size(w * .68f), label)
                    if (slot.stars > 1) Text("★".repeat(slot.stars.coerceAtMost(3)),
                        Modifier.align(Alignment.TopCenter).padding(top = h * .08f).background(colors.surface),
                        style = MaterialTheme.typography.labelSmall, color = colors.primary)
                    Row(Modifier.align(Alignment.BottomCenter).padding(bottom = h * .10f)) {
                        slot.itemIds.take(3).forEach { item -> GameIcon("item", item, Modifier.size(w * .21f)) }
                    }
                } else if (onSelect != null) Icon(Icons.Default.Add, null, Modifier.size(16.dp), tint = colors.outline)
            }
        }
    }
}

@Composable
private fun SlotDialog(catalog: Catalog, index: Int, current: BoardSlot?, dismiss: () -> Unit, save: (BoardSlot?) -> Unit) {
    var id by rememberSaveable(index, current) { mutableStateOf(current?.unitId) }
    var gear by rememberSaveable(index, current) { mutableStateOf(current?.itemIds.orEmpty()) }
    var stars by rememberSaveable(index, current) { mutableIntStateOf(current?.stars ?: 1) }
    var note by rememberSaveable(index, current) { mutableStateOf(current?.note.orEmpty()) }
    var picking by rememberSaveable { mutableStateOf(if (current?.unitId == null) "champion" else "") }
    if (picking.isNotEmpty()) {
        val champion = picking == "champion"
        EntityPicker(catalog, champion, { if (id == null) dismiss() else picking = "" }) { chosen ->
            if (champion) id = chosen else gear = (gear + chosen).take(3)
            picking = ""
        }
        return
    }
    AlertDialog(onDismissRequest = dismiss, properties = DialogProperties(usePlatformDefaultWidth = false),
        title = { Text("第${index / 7 + 1}排 · 第${index % 7 + 1}格") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val uid = id.orEmpty()
                    GameIcon("champion", uid)
                    TextButton(onClick = { picking = "champion" }) {
                        Text(catalog.champions.firstOrNull { it.id == uid }?.nameZh ?: uid)
                        Icon(Icons.Default.SwapHoriz, "替换英雄")
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (n in 1..3) FilterChip(selected = stars == n, onClick = { stars = n }, label = { Text("$n 星") })
                }
                gear.forEachIndexed { i, item ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        GameIcon("item", item)
                        Text(catalog.items.firstOrNull { it.id == item }?.nameZh ?: item, Modifier.weight(1f))
                        IconButton(onClick = { gear = gear.filterIndexed { j, _ -> j != i } }) { Icon(Icons.Default.Close, "卸下装备") }
                    }
                }
                if (gear.size < 3) TextButton(onClick = { picking = "item" }) { Icon(Icons.Default.Add, null); Text("装备") }
                OutlinedTextField(note, { note = it.take(500) }, label = { Text("站位备注") }, maxLines = 3)
            }
        },
        dismissButton = {
            Row {
                if (current?.unitId != null) IconButton(onClick = { save(null) }) { Icon(Icons.Default.Delete, "移除英雄") }
                TextButton(onClick = dismiss) { Text("取消") }
            }
        },
        confirmButton = { Button(onClick = { save(BoardSlot(id, gear, note.takeIf(String::isNotBlank), stars)) }) { Text("确定") } },
    )
}

@Composable
private fun EntityPicker(catalog: Catalog, champion: Boolean, dismiss: () -> Unit, choose: (String) -> Unit) {
    var query by rememberSaveable(champion) { mutableStateOf("") }
    val options = remember(catalog, champion) {
        if (champion) catalog.champions.sortedBy { it.cost }.map { Triple(it.id, "${it.cost}费 · ${it.nameZh}", it.nameEn) }
        else catalog.items.map { Triple(it.id, it.nameZh, it.nameEn) }
    }
    val matches = options.filter { (id, zh, en) -> listOf(id, zh, en).any { it.contains(query.trim(), ignoreCase = true) } }
    Dialog(onDismissRequest = dismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(modifier = Modifier.padding(16.dp).widthIn(max = 480.dp), shape = MaterialTheme.shapes.medium) {
            Column(Modifier.fillMaxWidth().padding(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(query, { query = it }, Modifier.weight(1f), singleLine = true,
                        label = { Text(if (champion) "搜索英雄" else "搜索装备") })
                    IconButton(onClick = dismiss) { Icon(Icons.Default.Close, "取消") }
                }
                if (matches.isEmpty()) Text(if (options.isEmpty()) "赛季数据不可用" else "无匹配结果")
                LazyColumn(Modifier.weight(1f, fill = false)) {
                    items(matches) { (id, name, en) ->
                        Row(Modifier.fillMaxWidth().clickable { choose(id) }.padding(vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            GameIcon(if (champion) "champion" else "item", id, label = name)
                            Column {
                                Text(name)
                                if (en.isNotBlank() && en != name) Text(en, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }
        }
    }
}
