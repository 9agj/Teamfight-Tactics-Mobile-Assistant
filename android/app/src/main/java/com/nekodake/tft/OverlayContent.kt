package com.nekodake.tft

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nekodake.tft.data.Catalog
import com.nekodake.tft.decision.AdvisorResult
import com.nekodake.tft.decision.MatchAdvisor
import com.nekodake.tft.library.LibraryScreen
import com.nekodake.tft.overlay.OverlayPage
import com.nekodake.tft.overlay.OverlayTargets
import com.nekodake.tft.season.SeasonScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private fun MatchSnapshot.teamName(catalog: Catalog?, id: String) =
    customTeams.firstOrNull { it.id == id }?.name ?: catalog?.comps?.firstOrNull { it.id == id }?.name ?: id

internal fun overlayTargets(state: MatchSnapshot, catalog: Catalog?, result: AdvisorResult): OverlayTargets {
    // Preserve the advisor's per-copy limit when the same unit appears in multiple slots.
    val shop = state.shop.mapIndexed { index, id -> id.takeIf { index in result.shopSlots } }
    return OverlayTargets(shop, shop.filterNotNull().toSet(), state.lockedTeamId?.let { state.teamName(catalog, it) }, state.reminders)
}

@Composable
private fun advice(state: MatchSnapshot, catalog: Catalog?): AdvisorResult {
    var advisor by remember(catalog) { mutableStateOf<MatchAdvisor?>(null) }
    LaunchedEffect(catalog) {
        advisor = withContext(Dispatchers.Default) { MatchAdvisor(catalog) }
    }
    var result by remember(state, advisor) { mutableStateOf(AdvisorResult()) }
    LaunchedEffect(state, advisor) {
        val engine = advisor ?: return@LaunchedEffect
        result = withContext(Dispatchers.Default) { engine.evaluate(state) }
    }
    return result
}

@Composable
fun overlayTargets(): OverlayTargets {
    val app = LocalContext.current.applicationContext as TftApplication
    val state by app.store.snapshot.collectAsStateWithLifecycle()
    val catalog by app.catalog.collectAsStateWithLifecycle()
    return overlayTargets(state, catalog, advice(state, catalog))
}

@Composable
fun OverlayContent(page: OverlayPage) {
    val app = LocalContext.current.applicationContext as TftApplication
    val store = app.store
    val state by store.snapshot.collectAsStateWithLifecycle()
    val catalogState by app.catalog.collectAsStateWithLifecycle()
    val catalog = catalogState
    when (page) {
        OverlayPage.MATCH -> MatchAdvice(state, catalog, store, advice(state, catalog))
        OverlayPage.CORRECT -> Corrections(state, catalog, store)
        OverlayPage.LIBRARY -> if (catalog == null) Text("阵容目录暂不可用")
            else LibraryScreen(catalog, state, store, compact = true)
        OverlayPage.SEASON -> if (catalog == null) Text("赛季目录暂不可用")
            else SeasonScreen(catalog, state.boardIds, state.level, state.emblems, state.highlightedGroups,
                store::setHighlightedGroups, lockedTeamId = state.lockedTeamId, ownedItems = state.ownedItems,
                ownedParts = state.ownedParts, armoryIds = state.anvilSlots.map { it.orEmpty() }, ownedAugments = state.augments)
    }
}

@Composable
private fun MatchAdvice(s: MatchSnapshot, catalog: Catalog?, store: MatchStore, result: AdvisorResult) {
    val units = remember(catalog) { catalog?.champions.orEmpty().associate { it.id to it.nameZh } }
    val augments = remember(catalog) { catalog?.augments.orEmpty().associateBy { it.id } }
    var showChoices by rememberSaveable(s.choices) { mutableStateOf(true) }
    var reset by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("${s.phase} · 等级 ${s.level} · ${s.gold} 金币 · ${s.health} 生命", style = MaterialTheme.typography.labelLarge)
        if (result.augmentScores.isNotEmpty()) {
            TextButton({ showChoices = !showChoices }) { Text(if (showChoices) "返回阵容" else "强化三选一") }
            if (showChoices) result.augmentScores.forEachIndexed { i, score ->
                val option = augments[score.id]
                val tier = option?.tiers?.get(s.phase) ?: option?.tiers?.get("All") ?: "未评级"
                Text("${if (i == 0) "首选" else "备选"} · ${option?.nameZh ?: score.id} · $tier · ${score.score} 分",
                    color = if (i == 0) MaterialTheme.colorScheme.primary else LocalContentColor.current)
                Text(score.reasons.joinToString(" · "), style = MaterialTheme.typography.bodySmall)
                TextButton({ store.edit { it.copy(augments = (it.augments + score.id).distinct(), choices = emptyList()) } }) {
                    Text("记录已选 ${option?.nameZh ?: score.id}")
                }
            }
        }
        s.lockedTeamId?.let { id ->
            Text("已锁 · ${s.teamName(catalog, id)} · 缺 ${result.lockFormation.missingUnits} 名")
            TextButton({ store.setLockedTeam(null) }) { Text("解除锁阵") }
        }
        if (catalog == null) Text("阵容目录暂不可用，仍可手动纠偏")
        if (result.openingKeep.isNotEmpty()) Text("留牌 · " + result.openingKeep.joinToString("、") { units[it] ?: it })
        Text("商店 · " + s.shop.joinToString(" / ") { id -> id?.let { units[it] ?: it } ?: "空" })
        if (s.augments.isNotEmpty()) Text("已选 · " + s.augments.joinToString("、") { augments[it]?.nameZh ?: it })
        for (item in result.suggestions.filterNot { it.topic == "海克斯" }) {
            Text(item.action, style = MaterialTheme.typography.bodyMedium)
        }
        if (result.rerollCandidates.isNotEmpty()) Text("重铸 · " + result.rerollCandidates.joinToString("、") { id ->
            catalog?.items?.firstOrNull { it.id == id }?.nameZh ?: id
        })
        if (result.top3.isEmpty() && catalog != null) Text("暂无符合条件的阵容")
        result.top3.forEachIndexed { i, comp ->
            HorizontalDivider()
            Text("${i + 1} · ${comp.name} · ${comp.score} 分", color = MaterialTheme.colorScheme.primary)
            Text(comp.reasons.joinToString(" · "), style = MaterialTheme.typography.bodySmall)
            Row {
                TextButton({ store.setLockedTeam(comp.id) }, enabled = comp.id != s.lockedTeamId) { Text("锁阵") }
                TextButton({ store.edit { it.copy(peers = it.peers + comp.id) } }) { Text("排除同行") }
            }
        }
        s.peers.forEach { id -> TextButton({ store.edit { it.copy(peers = it.peers - id) } }) {
            Text("取消排除 · ${s.teamName(catalog, id)}")
        } }
        Row {
            TextButton({ if (reset) store.resetMatch(); reset = !reset }) { Text(if (reset) "确认归档并重置" else "重置本局") }
            if (reset) TextButton({ reset = false }) { Text("取消") }
        }
    }
}

@Composable
private fun Corrections(s: MatchSnapshot, catalog: Catalog?, store: MatchStore) {
    val units = remember(catalog) { catalog?.champions.orEmpty().associate { it.id to it.nameZh } }
    val items = remember(catalog) { catalog?.items.orEmpty().associate { it.id to it.nameZh } }
    val augments = remember(catalog) { catalog?.augments.orEmpty().associate { it.id to it.nameZh } }
    val traits = remember(catalog) { catalog?.traits.orEmpty().associate { it.id to it.nameZh } }
    fun countList(counts: Map<String, Int>) = counts.flatMap { (id, n) -> List(n.coerceIn(0, 28)) { id } }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (s.manual.isNotEmpty()) TextButton(store::resumeRecognition) { Text("恢复自动识别 · ${s.manual.size} 项手动修正") }
        CorrectionField("阶段", s.phase) { phase ->
            if (!phase.matches(Regex("[1-9]-[1-9]"))) "阶段格式：2-1" else { store.setPhase(phase); null }
        }
        NumberField("等级", s.level, 1..10, store::setLevel)
        NumberField("金币", s.gold, 0..9999, store::setGold)
        NumberField("生命", s.health, 0..999) { hp -> store.edit { it.copy(health = hp) } }
        SlotField("商店 · 五格", s.shop, units, size = 5, save = store::setShop)
        SlotField("备战席", s.bench, units, 9) { ids -> store.edit { it.copy(bench = ids) } }
        SlotField("统计上场英雄", s.activeUnits, units) { store.setActiveUnits(it.filterNotNull()) }
        SlotField("散件", s.ownedParts, items) { store.setOwnedParts(it.filterNotNull()) }
        SlotField("装备", s.ownedItems, items) { store.setOwnedItems(it.filterNotNull()) }
        SlotField("羁绊 · 按人数重复", countList(s.traits), traits) { ids ->
            store.edit("traits") { it.copy(traits = ids.filterNotNull().groupingBy { id -> id }.eachCount()) }
        }
        SlotField("纹章 · 羁绊名称", countList(s.emblems), traits) { ids ->
            store.edit("emblems") { it.copy(emblems = ids.filterNotNull().groupingBy { id -> id }.eachCount()) }
        }
        SlotField("强化三选一", s.choices, augments, distinctTrio = true) { ids ->
            store.edit("choices") { it.copy(choices = ids.filterNotNull()) }
        }
        SlotField("已选强化", s.augments, augments) { ids ->
            store.edit("augments") { it.copy(augments = ids.filterNotNull().distinct()) }
        }
        SlotField("锻造选项", s.anvilSlots, items) { ids -> store.edit("anvilSlots") { it.copy(anvilSlots = ids) } }
    }
}

@Composable
private fun NumberField(label: String, current: Int, range: IntRange, save: (Int) -> Unit) {
    CorrectionField(label, current.toString()) { text ->
        val n = text.toIntOrNull()
        if (n == null || n !in range) "范围 ${range.first} 至 ${range.last}" else { save(n); null }
    }
}

@Composable
private fun SlotField(label: String, values: List<String?>, names: Map<String, String>, size: Int? = null,
                      distinctTrio: Boolean = false, save: (List<String?>) -> Unit) {
    val current = values.joinToString(",") { id -> id?.let { names[it] ?: it } ?: "" }
    CorrectionField("$label · 逗号分隔", current) { raw ->
        val entries = if (raw.isBlank()) emptyList() else raw.split(',', '，', '、').map { it.trim() }
        if (entries.size > (size ?: 64)) return@CorrectionField "最多 ${size ?: 64} 项"
        val ids = entries.map { value ->
            when {
                value.isEmpty() -> null
                value in names || names.isEmpty() || value in values -> value
                else -> names.entries.singleOrNull { it.value == value }?.key
                    ?: return@CorrectionField "名称不唯一或不存在：$value"
            }
        }
        if (distinctTrio && ids.isNotEmpty() && (ids.size != 3 || ids.filterNotNull().distinct().size != 3)) {
            return@CorrectionField "需填写三个不同强化，或全部清空"
        }
        save(if (size == null) ids else List(size) { ids.getOrNull(it) })
        null
    }
}

@Composable
private fun CorrectionField(label: String, current: String, save: (String) -> String?) {
    var draft by remember(current) { mutableStateOf(current) }
    var error by remember(current) { mutableStateOf<String?>(null) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        OutlinedTextField(draft, { draft = it; error = null }, Modifier.weight(1f).testTag("correct-$label"),
            label = { Text(label, maxLines = 1) }, singleLine = true, isError = error != null)
        TextButton({ error = save(draft.trim()) }, Modifier.testTag("save-$label"), enabled = draft != current) { Text("保存") }
    }
    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
}
