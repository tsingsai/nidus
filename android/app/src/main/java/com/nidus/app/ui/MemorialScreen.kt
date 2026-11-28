package com.nidus.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.widget.Toast
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.nidus.app.data.MemorialRepository
import com.nidus.app.ui.model.Memorial
import com.nidus.app.ui.model.NoteEdit
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * 纪念碑谷。
 *
 * 第三个"统一页面":和回收站、待办同构 —— 左下退出、右下 `+`(长按翻面)、
 * 进来要验证。搜索(第四种范围)还没做,所以拖动入口暂时关着。
 *
 * 列表是**一年的日历**:从 1 月 1 日到 12 月 31 日,只列有碑的那些天。
 */
@Composable
fun MemorialScreen(
    onExit: () -> Unit,
    onOpenSearch: () -> Unit,
) {
    val context = LocalContext.current
    val repository = remember { MemorialRepository(context) }
    val memorials by remember { repository.observeAll() }.collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val thisYear = remember { LocalDate.now().year }

    // 滑入 / 滑出
    val screenWidth = LocalConfiguration.current.screenWidthDp.dp
    var shown by remember { mutableStateOf(false) }
    val offsetX by animateDpAsState(
        targetValue = if (shown) 0.dp else screenWidth,
        animationSpec = tween(durationMillis = 340),
        label = "memorial-slide",
    )
    fun close() {
        if (!shown) return
        shown = false
        scope.launch {
            delay(340)
            onExit()
        }
    }
    LaunchedEffect(Unit) { shown = true }

    // 默认面:正面
    val faceOverrides = remember { mutableStateOf<Map<String, Boolean>>(emptyMap()) }
    var flipStage by remember { mutableStateOf(0) }
    fun faceOf(m: Memorial): Boolean = faceOverrides.value[m.id] ?: true

    fun cycleFaces() {
        when {
            flipStage == 0 && faceOverrides.value.isNotEmpty() -> {
                faceOverrides.value = emptyMap()
            }
            flipStage == 0 -> {
                faceOverrides.value = memorials.associate { it.id to true }
                flipStage = 1
            }
            flipStage == 1 -> {
                faceOverrides.value = memorials.associate { it.id to false }
                flipStage = 2
            }
            else -> {
                faceOverrides.value = emptyMap()
                flipStage = 0
            }
        }
    }

    // 分组:月 / 日
    var groupByMonth by remember { mutableStateOf(true) }

    val sections: List<Pair<String, List<Memorial>>> = remember(memorials, groupByMonth) {
        if (memorials.isEmpty()) {
            emptyList()
        } else if (!groupByMonth) {
            // 选「日」:按日子分段,和按月一样有标题
            memorials
                .groupBy { it.month to it.day }
                .toSortedMap(compareBy({ it.first }, { it.second }))
                .map { (md, list) -> "${md.first}月${md.second}日" to list }
        } else {
            memorials.groupBy { it.month }.toSortedMap().map { (month, list) ->
                "${month}月" to list
            }
        }
    }

    // 这一天有几条纪念 —— 背面显示「N 条」
    val dayCounts = remember(memorials) {
        memorials.groupingBy { it.month to it.day }.eachCount()
    }

    // 圆环
    var ringId by remember { mutableStateOf<String?>(null) }
    var ringCenter by remember { mutableStateOf(Offset.Zero) }
    var ringSector by remember { mutableStateOf<RingSector?>(null) }
    var ringUpgraded by remember { mutableStateOf(false) }
    val density = LocalDensity.current
    val innerPx = with(density) { RingSize.innerRadius.toPx() }
    val outerPx = with(density) { RingSize.outerRadius.toPx() }
    val clipboard = remember { context.getSystemService(ClipboardManager::class.java) }
    val vibrator = remember { context.getSystemService(Vibrator::class.java) }

    // 某一条纪念的编辑记录
    var dayPanel by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var historyId by remember { mutableStateOf<String?>(null) }
    val historyVersions by remember(historyId) {
        val id = historyId
        if (id == null) flowOf(emptyList()) else repository.observeVersions(id)
    }.collectAsState(initial = emptyList())

    // 新建 / 编辑卡片
    var sheetSeed by remember { mutableStateOf<Memorial?>(null) }
    var creating by remember { mutableStateOf(false) }
    var purgeTarget by remember { mutableStateOf<Memorial?>(null) }
    var sheetTopPx by remember { mutableStateOf(0f) }

    LaunchedEffect(ringSector, ringId) {
        if (ringSector == RingSector.LEFT || ringSector == RingSector.RIGHT) {
            delay(500)
            if (!ringUpgraded) {
                vibrator?.vibrate(VibrationEffect.createOneShot(40, 255))
                ringUpgraded = true
            }
        } else {
            ringUpgraded = false
        }
    }

    fun closeRing() {
        ringId = null
        ringSector = null
        ringUpgraded = false
    }

    fun commitRing() {
        val id = ringId
        val sector = ringSector
        val upgraded = ringUpgraded
        closeRing()
        if (id == null || sector == null) return
        val target = memorials.firstOrNull { it.id == id } ?: return
        when (sector) {
            RingSector.LEFT -> if (!upgraded) {
                clipboard?.setPrimaryClip(ClipData.newPlainText("nidus", target.content))
            }
            RingSector.RIGHT -> if (upgraded) {
                purgeTarget = target
            } else {
                sheetSeed = target
            }
            RingSector.UP, RingSector.DOWN -> Unit
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .offset(x = offsetX)
            .pointerInput(creating, sheetSeed) {
                if (creating || sheetSeed != null) return@pointerInput
                var total = 0f
                detectHorizontalDragGestures(
                    onDragStart = { total = 0f },
                    onDragEnd = {
                        if (total > 80.dp.toPx()) close()
                        total = 0f
                    },
                    onDragCancel = { total = 0f },
                    onHorizontalDrag = { _, delta -> total += delta },
                )
            },
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
            ) {
                Text(
                    text = "纪念碑谷",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.align(Alignment.CenterStart),
                )
                // 和回收站一样居中
                GroupSwitch(
                    byMonth = groupByMonth,
                    onToggle = { groupByMonth = it },
                    modifier = Modifier.align(Alignment.Center),
                )
            }
            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant,
                modifier = Modifier.onGloballyPositioned { coordinates ->
                    sheetTopPx = coordinates.positionInRoot().y + coordinates.size.height
                },
            )

            if (memorials.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = "还没有碑",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = 20.dp,
                        top = 10.dp,
                        end = 20.dp,
                        bottom = 96.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    sections.forEach { section ->
                        val header = section.first
                        if (header.isNotEmpty()) {
                            item(key = "h-$header") {
                                Text(
                                    text = header,
                                    style = MaterialTheme.typography.labelLarge
                                        .copy(fontFeatureSettings = "tnum"),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 8.dp),
                                )
                            }
                        }
                        items(items = section.second, key = { it.id }) { memorial ->
                            MemorialBubble(
                                memorial = memorial,
                                sameDayCount = dayCounts[memorial.month to memorial.day] ?: 1,
                                flipped = faceOf(memorial),
                                highlighted = ringId == memorial.id,
                                dimmed = ringId != null && ringId != memorial.id,
                                thisYear = thisYear,
                                onToggleFlip = {
                                    if (ringId == null) {
                                        faceOverrides.value =
                                            faceOverrides.value + (memorial.id to !faceOf(memorial))
                                    } else {
                                        closeRing()
                                    }
                                },
                                onLongPressBack = {
                                    // 背面长按:看这一天(标题就是那一天)
                                    if (ringId == null) dayPanel = memorial.month to memorial.day
                                },
                                onRingStart = { position ->
                                    ringId = memorial.id
                                    ringCenter = position
                                    ringSector = null
                                    ringUpgraded = false
                                },
                                onRingMove = { position ->
                                    if (ringId == memorial.id) {
                                        val next = sectorAt(position, ringCenter, innerPx, outerPx)
                                        if (next != ringSector) {
                                            ringSector = next
                                            if (next != RingSector.LEFT && next != RingSector.RIGHT) {
                                                ringUpgraded = false
                                            }
                                        }
                                    }
                                },
                                onRingEnd = { commitRing() },
                                onRingCancel = { closeRing() },
                            )
                        }
                    }
                }
            }
        }

        BottomCircleButton(
            text = "退出",
            fontSize = 14.sp,
            dimmed = ringId != null,
            onClick = { if (ringId == null) close() },
            searchable = false,
            onOpenSearch = { if (ringId == null) onOpenSearch() },
            vibrate = { vibrator?.vibrate(VibrationEffect.createOneShot(40, 255)) },
            modifier = Modifier
                .align(Alignment.BottomStart)
                .navigationBarsPadding()
                .padding(16.dp),
        )

        BottomCircleButton(
            text = "+",
            fontSize = 26.sp,
            dimmed = ringId != null,
            onClick = { if (ringId == null) creating = true },
            onLongPress = {
                vibrator?.vibrate(VibrationEffect.createOneShot(80, 255))
                cycleFaces()
            },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(16.dp),
        )

        if (ringId != null) {
            NoteRingMenu(
                center = ringCenter,
                selected = ringSector,
                upgraded = ringUpgraded,
                enabled = RingEnabled(
                    copy = true,
                    export = false,
                    edit = true,
                    delete = true,
                ),
            )
        }

        if (historyId != null) {
            NoteEditHistoryDialog(
                edits = historyVersions.map { it.toNoteEdit() },
                onDismiss = { historyId = null },
            )
        }

        dayPanel?.let { (month, day) ->
            TodayPanel(
                month = month,
                day = day,
                items = memorials
                    .filter { it.month == month && it.day == day }
                    .sortedBy { it.createdAt },
                thisYear = LocalDate.now().year,
                onLongPressItem = { historyId = it.id },
                onDismiss = { dayPanel = null },
            )
        }

        purgeTarget?.let { target ->
            AlertDialog(
                onDismissRequest = { purgeTarget = null },
                title = { Text("删除这个碑？") },
                text = { Text("碑不进回收站，删掉就没了。") },
                confirmButton = {
                    TextButton(
                        onClick = {
                            val id = target.id
                            purgeTarget = null
                            scope.launch {
                                repository.purge(id)
                                Toast.makeText(context, "已删除", Toast.LENGTH_SHORT).show()
                            }
                        },
                    ) { Text("删除", color = MaterialTheme.colorScheme.error) }
                },
                dismissButton = {
                    TextButton(onClick = { purgeTarget = null }) { Text("取消") }
                },
            )
        }

        if (creating) {
            MemorialSheet(
                title = "新建纪念",
                initial = null,
                thisYear = thisYear,
                topInsetPx = sheetTopPx,
                onDismiss = { creating = false },
                onConfirm = { month, day, year, content ->
                    creating = false
                    if (content.isNotBlank()) {
                        scope.launch {
                            repository.create(month, day, year, content)
                            Toast.makeText(context, "已立碑", Toast.LENGTH_SHORT).show()
                        }
                    }
                },
            )
        }

        sheetSeed?.let { editing ->
            MemorialSheet(
                title = "编辑纪念",
                initial = editing,
                thisYear = thisYear,
                topInsetPx = sheetTopPx,
                onDismiss = { sheetSeed = null },
                onConfirm = { month, day, year, content ->
                    val id = editing.id
                    sheetSeed = null
                    if (content.isNotBlank()) {
                        scope.launch { repository.update(id, month, day, year, content) }
                    }
                },
            )
        }
    }
}

/** 「月 / 日」两档。碑没有年份和时刻,所以不需要四格。 */
@Composable
private fun GroupSwitch(byMonth: Boolean, onToggle: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(Color.Transparent),
    ) {
        listOf("月" to true, "日" to false).forEach { (label, value) ->
            Box(
                modifier = Modifier
                    .background(
                        if (byMonth == value) MaterialTheme.colorScheme.primaryContainer
                        else Color.Transparent
                    )
                    .clickable { onToggle(value) }
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (byMonth == value) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.outline
                    },
                )
            }
        }
    }
}

/**
 * 这一天的所有纪念。长按背面进来,标题就是那一天。
 *
 * 一年内可以编辑的那条正常显示;超过一年编辑窗口的变淡并标「已过」。
 * 长按其中一条 → 那一条的编辑记录。
 */
@Composable
private fun TodayPanel(
    month: Int,
    day: Int,
    items: List<Memorial>,
    thisYear: Int,
    onLongPressItem: (Memorial) -> Unit,
    onDismiss: () -> Unit,
) {
    val now = LocalDateTime.now()
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(16.dp), tonalElevation = 3.dp) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                Row(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "${month}月${day}日",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onDismiss) { Text("✕") }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                items.forEachIndexed { index, memorial ->
                    val editable = memorial.isEditable(now)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .pointerInput(memorial.id) {
                                // 只长按,不点击 —— 点会误触
                                detectTapGestures(
                                    onLongPress = { onLongPressItem(memorial) },
                                )
                            }
                            .padding(vertical = 12.dp)
                            .alpha(if (editable) 1f else 0.45f),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "第${memorial.anniversary(thisYear)}年",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(Modifier.size(10.dp))
                        Text(
                            text = "×${memorial.versions}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.weight(1f))
                        Text(
                            text = if (editable) "编辑记录" else "已过编辑期",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (index != items.lastIndex) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
            }
        }
    }
}

private fun com.nidus.app.data.EditEntity.toNoteEdit(): NoteEdit {
    val zone = ZoneId.systemDefault()
    return NoteEdit(
        id = id,
        startedAt = LocalDateTime.ofInstant(Instant.ofEpochMilli(startedAt), zone),
        savedAt = LocalDateTime.ofInstant(Instant.ofEpochMilli(savedAt), zone),
        content = content,
    )
}
