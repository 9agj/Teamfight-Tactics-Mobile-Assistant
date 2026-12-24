package com.nekodake.tft.overlay

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val accent = Color(0xFFE7B75A)
private val navy = Color(0xFF101A27)

@Composable
internal fun AssistantPanel(
    state: PanelState,
    targets: OverlayTargets,
    opacity: Float,
    onChange: (PanelState) -> Unit,
    onOpacity: (Float) -> Unit,
    onMove: (Offset) -> Unit,
    onFocus: (Boolean) -> Unit,
    onStop: () -> Unit,
    scouting: Boolean,
    onScout: () -> Unit,
    content: @Composable (OverlayPage) -> Unit,
) {
    val pages = rememberSaveableStateHolder()
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val move by rememberUpdatedState(onMove)
    val grip = Modifier.pointerInput(Unit) {
        detectDragGestures(onDragStart = { move(Offset.Zero) }) { change, delta -> change.consume(); move(delta) }
    }
    if (!state.expanded) {
        Box(Modifier.fillMaxSize().background(navy, CircleShape).border(1.dp, accent, CircleShape)
            .then(grip).clickable(onClickLabel = "展开助手") { onChange(state.toggle()) },
            contentAlignment = Alignment.Center) {
            Text(if (scouting) "同行" else if (targets.lockedName == null) "TFT" else "已锁", color = accent, fontSize = 13.sp, maxLines = 1)
        }
        return
    }
    val ime = WindowInsets.ime.getBottom(androidx.compose.ui.platform.LocalDensity.current) > 0
    var hadIme by remember { mutableStateOf(false) }
    LaunchedEffect(ime) {
        if (hadIme && !ime) focus.clearFocus(force = true)
        hadIme = ime
    }
    fun release() {
        keyboard?.hide()
        focus.clearFocus(force = true)
        onFocus(false)
    }
    MaterialTheme(colorScheme = darkColorScheme(primary = accent, onPrimary = navy, surface = navy)) {
        Column(Modifier.fillMaxSize().background(navy).border(1.dp, accent.copy(alpha = .5f), RoundedCornerShape(8.dp))) {
            Row(Modifier.fillMaxWidth().height(44.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f).fillMaxHeight().then(grip), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.DragIndicator, "拖动助手", tint = accent)
                    Text(targets.lockedName?.let { "已锁 · $it" } ?: "未锁阵", color = Color.White,
                        fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                IconButton({ onChange(state.pin()) }, Modifier.size(40.dp)) {
                    val pinned = state.page == state.pinned
                    Icon(Icons.Default.PushPin, if (pinned) "取消固定" else "固定详情", tint = if (pinned) accent else Color.White)
                }
                IconButton({ onOpacity(if (opacity <= .6f) 1f else opacity - .15f) }, Modifier.size(40.dp)) {
                    Icon(Icons.Default.Opacity, "透明度 ${(opacity * 100).toInt()}%", tint = Color.White)
                }
                IconButton({ release(); onChange(state.toggle()) }, Modifier.size(40.dp)) {
                    Icon(Icons.Default.KeyboardArrowDown, "收起", tint = Color.White)
                }
                IconButton(onStop, Modifier.size(40.dp)) { Icon(Icons.Default.Close, "关闭助手", tint = Color.White) }
            }
            Row(Modifier.fillMaxWidth().background(Color(0xFF1D2B3E)).horizontalScroll(rememberScrollState())) {
                OverlayPage.entries.forEach { page ->
                    val selected = state.page == page
                    Box(Modifier.selectable(selected, role = Role.Tab) { release(); onChange(state.navigate(page)) }
                        .height(38.dp).widthIn(min = 68.dp).padding(horizontal = 10.dp), contentAlignment = Alignment.Center) {
                        Text(page.title, fontSize = 14.sp, color = if (selected) accent else Color.White)
                    }
                }
                Box(Modifier.clickable { release(); onScout() }.height(38.dp).padding(horizontal = 10.dp), contentAlignment = Alignment.Center) {
                    Text(if (scouting) "回自己" else "看同行", fontSize = 14.sp, color = accent)
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth().onFocusChanged { onFocus(it.hasFocus) }.focusGroup()) {
                CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
                    pages.SaveableStateProvider(state.page.name) { content(state.page) }
                }
            }
        }
    }
}
