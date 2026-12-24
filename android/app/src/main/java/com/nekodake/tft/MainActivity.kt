package com.nekodake.tft

import android.os.Bundle
import android.provider.Settings
import android.content.Intent
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.nekodake.tft.board.BoardEditor
import com.nekodake.tft.capture.CaptureController
import com.nekodake.tft.capture.rememberCaptureLauncher
import com.nekodake.tft.overlay.AssistantWindow
import com.nekodake.tft.overlay.OverlayPage
import com.nekodake.tft.data.CatalogRepository
import com.nekodake.tft.data.CatalogUpdates
import com.nekodake.tft.vision.CalibrationPanel
import com.nekodake.tft.data.Catalog
import com.nekodake.tft.library.LibraryScreen
import com.nekodake.tft.season.SeasonScreen
import kotlinx.coroutines.launch

private val Navy = Color(0xFF0B111A)
private val Gold = Color(0xFFE7B75A)
private val Muted = Color(0xFF9EACBD)

class MainActivity : ComponentActivity() {
    private val viewModel by viewModels<MatchViewModel>()
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { TftTheme { TftWorkbench(viewModel) } }
    }
    override fun onStart() { super.onStart(); com.nekodake.tft.capture.CaptureController.setAppVisible(true) }
    override fun onStop() { com.nekodake.tft.capture.CaptureController.setAppVisible(false); super.onStop() }
}

@Composable
private fun TftTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = androidx.compose.material3.darkColorScheme(
        background = Navy, surface = Color(0xFF131C29), primary = Gold, onPrimary = Navy,
        onBackground = Color(0xFFEAF0F6), onSurface = Color(0xFFEAF0F6)), content = content)
}

enum class AppPage(val label: String) { MATCH("对局"), LIBRARY("阵容"), SEASON("S19 机制"), RECAP("复盘"), SETTINGS("设置") }

@Composable
private fun TftWorkbench(viewModel: MatchViewModel) {
    val state by viewModel.state.collectAsState()
    val application = LocalContext.current.applicationContext as TftApplication
    val catalog by application.catalog.collectAsState()
    var page by rememberSaveable { mutableStateOf(AppPage.MATCH) }
    Scaffold(containerColor = Navy, bottomBar = {
        NavigationBar(containerColor = Color(0xFF131C29)) {
            AppPage.entries.forEach { destination -> NavigationBarItem(page == destination, { page = destination },
                icon = { Text(destination.label.take(1)) }, label = { Text(destination.label) }) }
        }
    }) { padding ->
        Surface(Modifier.fillMaxSize().padding(padding), color = Navy) {
            when (page) {
                AppPage.MATCH -> MatchPage(state, viewModel, catalog)
                AppPage.LIBRARY -> if (catalog == null) LoadingPage("离线目录不可用，可在设置重试") else LibraryScreen(catalog!!, state, viewModel.store, Modifier.fillMaxSize())
                AppPage.SEASON -> if (catalog == null) LoadingPage("赛季目录不可用") else SeasonScreen(catalog!!, state.boardIds, state.level, state.emblems, state.highlightedGroups,
                    viewModel.store::setHighlightedGroups, Modifier.fillMaxSize(), state.lockedTeamId, state.ownedItems, state.ownedParts,
                    state.board.map { it?.unitId.orEmpty() }, state.augments)
                AppPage.RECAP -> RecapPage(state)
                AppPage.SETTINGS -> SettingsPage(state, viewModel)
            }
        }
    }
}

@Composable
private fun MatchPage(state: MatchSnapshot, viewModel: MatchViewModel, catalog: Catalog?) {
    val context = LocalContext.current
    var panel by rememberSaveable { mutableStateOf("board") }
    Column(Modifier.fillMaxSize().padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Column { Text("TFT DECISION ENGINE", color = Gold, fontWeight = FontWeight.Bold); Text("${state.phase} · 等级 ${state.level} · ${state.gold} 金币", color = Muted) }
            Text(if (state.captureActive) "识别中" else "手动模式", color = Muted)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            TextButton(onClick = { panel = "board" }) { Text("棋盘") }
            TextButton(onClick = { panel = "advice" }) { Text("建议") }
            TextButton(onClick = { panel = "correct" }) { Text("纠偏") }
        }
        androidx.compose.foundation.layout.Box(Modifier.fillMaxWidth().weight(1f)) {
            when (panel) {
                "board" -> if (catalog != null) BoardEditor(catalog, state.board, viewModel.store::setBoard, Modifier.fillMaxSize())
                    else Text("棋盘编辑需要离线目录", color = Muted)
                "advice" -> OverlayContent(OverlayPage.MATCH)
                else -> OverlayContent(OverlayPage.CORRECT)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = viewModel::newMatch) { Text("新对局") }
            TextButton(onClick = { CaptureController.stop(context) }, enabled = state.captureActive) { Text("关闭识别，保留手动状态") }
        }
    }
}

@Composable private fun LoadingPage(message: String) { Text(message, Modifier.padding(16.dp), color = Muted) }

@Composable private fun RecapPage(state: MatchSnapshot) {
    LazyColumn(Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { Text("对局复盘", color = Gold, fontWeight = FontWeight.Bold) }
        item { Text("当前阶段：${state.phase} · 等级 ${state.level} · 金币 ${state.gold}", color = Muted) }
        item { Text(state.lockedTeamId?.let { "锁定阵容：$it" } ?: "未锁定阵容", color = Muted) }
        items(state.events) { event ->
            Column {
                Text("${event.observedAt} · 阶段 ${event.stage} · 等级 ${event.level ?: "-"} · 金币 ${event.gold ?: "-"}")
                if (event.topComp != null) Text("锁定：${event.topComp}", color = Muted)
                if (event.choices.isNotEmpty()) Text("强化候选：${event.choices.joinToString("、")}", color = Muted)
            }
        }
        items(state.history) { history ->
            Text("历史对局 · ${history.size} 条记录", color = Muted)
            history.forEach { event -> Text("${event.stage} · 等级 ${event.level ?: "-"} · ${event.observedAt}", color = Muted) }
        }
        if (state.events.isEmpty() && state.history.isEmpty()) item { Text("暂无复盘事件", color = Muted) }
    }
}

@Composable private fun SettingsPage(state: MatchSnapshot, viewModel: MatchViewModel) {
    val context = LocalContext.current
    val startCapture = rememberCaptureLauncher()
    val scope = rememberCoroutineScope()
    val updates = remember { context.getSharedPreferences("updates", 0) }
    val overlayActive by AssistantWindow.active.collectAsState()
    val lifecycleOwner = LocalLifecycleOwner.current
    var resumed by remember { mutableStateOf(false) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) resumed = !resumed }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    var daily by remember { mutableStateOf(updates.getBoolean("daily", true)) }
    var updateMessage by rememberSaveable { mutableStateOf("") }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("设置与诊断", color = Gold, fontWeight = FontWeight.Bold)
        Text(if (state.captureActive) "屏幕识别：已启用" else "屏幕识别：未启用，手动功能可用", color = Muted)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = startCapture, enabled = !state.captureActive) { Text("授权并开始识别") }
            Button(onClick = { CaptureController.stop(context) }, enabled = state.captureActive) { Text("停止识别") }
        }
        Text(CaptureController.status.collectAsState().value.message, color = Muted)
        val overlayAllowed = remember(resumed) { Settings.canDrawOverlays(context) }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(if (overlayActive) "悬浮窗运行中" else if (overlayAllowed) "悬浮权限已允许" else "悬浮权限未允许", color = Muted)
            Button(onClick = {
                when {
                    overlayActive -> AssistantWindow.stop(context)
                    overlayAllowed -> AssistantWindow.start(context)
                    else -> context.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}")))
                }
            }) { Text(if (overlayActive) "关闭悬浮窗" else if (overlayAllowed) "启动悬浮窗" else "授予悬浮权限") }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("每日更新离线目录", color = Muted)
            Switch(checked = daily, onCheckedChange = { enabled: Boolean ->
                daily = enabled
                updates.edit().putBoolean("daily", enabled).apply()
                CatalogUpdates.schedule(context, enabled)
            })
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("商店高亮提醒", color = Muted)
            Switch(checked = state.reminders, onCheckedChange = { enabled -> viewModel.update { it.copy(reminders = enabled) } })
        }
        TextButton(onClick = {
            scope.launch {
                updateMessage = (context.applicationContext as TftApplication).refreshCatalog().fold({ "目录已更新 ${it.patch}" }, { "更新失败：${it.message}" })
            }
        }) { Text("立即更新离线目录") }
        if (updateMessage.isNotBlank()) Text(updateMessage, color = Muted)
        CalibrationPanel(Modifier.fillMaxWidth())
        Button(onClick = viewModel::newMatch) { Text("清除当前对局") }
    }
}
