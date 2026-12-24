package com.nekodake.tft

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Navy = Color(0xFF0B111A)
private val Panel = Color(0xFF131C29)
private val Panel2 = Color(0xFF1B2838)
private val Gold = Color(0xFFE7B75A)
private val Muted = Color(0xFF9EACBD)
private val Green = Color(0xFF72D6A0)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { TftTheme { TftWorkbench() } }
    }
}

@Composable
private fun TftTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = androidx.compose.material3.darkColorScheme(
        background = Navy, surface = Panel, primary = Gold, onPrimary = Navy,
        onBackground = Color(0xFFEAF0F6), onSurface = Color(0xFFEAF0F6)
    ), content = content)
}

@Composable
private fun TftWorkbench() {
    var query by remember { mutableStateOf("") }
    var activeTab by remember { mutableStateOf("搭配") }
    var decision by remember { mutableStateOf(DecisionState()) }
    val board = remember { mutableStateListOf("迭嘉", "慎", "阿狸", "瑟提", "艾希", "永恩") }
    val suggestions = listOf("先做前排：石像鬼石板甲", "保留大棒，优先合珠光护手", "4-2 升 8 级寻找主 C")
    val context = LocalContext.current
    val dataLoaded = remember {
        runCatching { context.assets.open("s19_mechanics.json").bufferedReader().use { it.readText().contains("collab_groups") } }.getOrDefault(false)
    }
    Surface(Modifier.fillMaxSize(), color = Navy) {
        Column(Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.height(42.dp)) {
                Column(Modifier.weight(1f)) {
                    Text("TFT DECISION ENGINE", color = Gold, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Text("S19  ·  棋盘决策工作台", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                }
                Text("阶段 4-2", color = Muted, fontSize = 13.sp)
                Spacer(Modifier.width(12.dp))
                Text("生命值 78", color = Green, fontWeight = FontWeight.Bold)
                IconButton(onClick = { activeTab = "设置" }) { Icon(Icons.Default.Tune, "设置", tint = Muted) }
            }
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TraitPanel(Modifier.width(148.dp).fillMaxHeight())
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    OutlinedTextField(value = query, onValueChange = { query = it }, modifier = Modifier.fillMaxWidth().height(52.dp), singleLine = true,
                        placeholder = { Text("搜索英雄、装备或海克斯", color = Muted) }, leadingIcon = { Icon(Icons.Default.Search, null, tint = Gold) })
                    Spacer(Modifier.height(8.dp))
                    BoardPanel(board, activeTab, Modifier.weight(1f)) { board.add("新单位") }
                    Spacer(Modifier.height(8.dp))
                    BottomControls(state = decision, onLevelUp = { decision = decision.levelUp() }, onToggleLock = { decision = decision.toggleLock() })
                }
                ShopPanel(
                    modifier = Modifier.width(176.dp).fillMaxHeight(),
                    state = decision,
                    onRefresh = { decision = decision.refresh(listOf("敖兴", "妮蔻", "李青", "索拉卡", "霞")) },
                )
            }
            Text(if (dataLoaded) "离线数据已加载 · Season 19 · 40 个协作羁绊  |  Android 端使用手动输入，桌面截屏/热键/悬浮能力未迁移" else "离线数据不可用 · Android 端使用手动输入", color = Muted, fontSize = 10.sp, modifier = Modifier.padding(top = 6.dp))
        }
    }
}

@Composable
private fun TraitPanel(modifier: Modifier) {
    Card(modifier, colors = CardDefaults.cardColors(Panel), shape = RoundedCornerShape(10.dp)) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("羁绊", color = Gold, fontWeight = FontWeight.Bold)
            listOf("龙神  4", "玉龙  3", "护卫  2", "法师  2", "迅捷射手  2").forEach {
                Row(Modifier.fillMaxWidth().background(Panel2, RoundedCornerShape(6.dp)).padding(7.dp)) {
                    Text(it, fontSize = 12.sp); Spacer(Modifier.weight(1f)); Text("●", color = Green, fontSize = 10.sp)
                }
            }
        }
    }
}

@Composable
private fun BoardPanel(board: List<String>, tab: String, modifier: Modifier, add: () -> Unit) {
    Card(modifier.fillMaxWidth(), colors = CardDefaults.cardColors(Panel), shape = RoundedCornerShape(10.dp)) {
        Column(Modifier.padding(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("棋盘 · $tab", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                TextButton(onClick = add) { Icon(Icons.Default.Add, null, Modifier.size(15.dp)); Text("添加", fontSize = 12.sp) }
            }
            Column(Modifier.fillMaxWidth().weight(1f), verticalArrangement = Arrangement.SpaceEvenly) {
                repeat(4) { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterHorizontally)) {
                        repeat(7) { col ->
                            val index = row * 7 + col
                            val unit = board.getOrNull(index)
                            Box(Modifier.size(42.dp).border(1.dp, if (unit != null) Gold else Color(0xFF334458), RoundedCornerShape(6.dp)).background(if (unit != null) Color(0xFF2A3D4D) else Panel2, RoundedCornerShape(6.dp)), contentAlignment = Alignment.Center) {
                                if (unit != null) Text(unit, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ShopPanel(modifier: Modifier, state: DecisionState, onRefresh: () -> Unit) {
    Card(modifier, colors = CardDefaults.cardColors(Panel), shape = RoundedCornerShape(10.dp)) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) { Text("商店", color = Gold, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f)); Text("${state.gold} 金币", color = Green, fontSize = 12.sp) }
            state.shop.forEach { unit ->
                Box(Modifier.fillMaxWidth().height(44.dp).background(Panel2, RoundedCornerShape(6.dp)).padding(8.dp), contentAlignment = Alignment.CenterStart) { Text(unit, fontWeight = FontWeight.SemiBold) }
            }
            Button(onClick = onRefresh, enabled = !state.locked && state.gold >= 2, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(Gold, Navy)) { Text(if (state.locked) "已锁定" else "刷新  2") }
        }
    }
}

@Composable
private fun BottomControls(state: DecisionState, onLevelUp: () -> Unit, onToggleLock: () -> Unit) {
    Card(Modifier.fillMaxWidth().height(54.dp), colors = CardDefaults.cardColors(Panel), shape = RoundedCornerShape(10.dp)) {
        Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("等级 ${state.level}", fontWeight = FontWeight.Bold); Spacer(Modifier.width(12.dp)); Text("经验 ${state.experience} / 60", color = Muted, fontSize = 12.sp); Spacer(Modifier.weight(1f))
            TextButton(onClick = onLevelUp, enabled = state.gold >= 4 && state.level < 10) { Text("升级  4") }
            TextButton(onClick = onToggleLock) { Text(if (state.locked) "解锁" else "锁定") }
        }
    }
}
