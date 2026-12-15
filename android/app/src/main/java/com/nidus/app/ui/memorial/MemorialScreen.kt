package com.nidus.app.ui.memorial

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
import androidx.compose.foundation.layout.heightIn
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import com.nidus.app.ui.common.BottomCircleButton
import com.nidus.app.ui.model.Memorial
import com.nidus.app.data.memorial.MemorialRepository
import com.nidus.app.ui.model.NoteEdit
import com.nidus.app.ui.note.NoteEditHistoryDialog
import com.nidus.app.ui.common.NoteRingMenu
import com.nidus.app.ui.common.PageMetrics
import com.nidus.app.ui.common.nextAllFaces
import com.nidus.app.ui.common.RingEnabled
import com.nidus.app.ui.common.RingSector
import com.nidus.app.ui.common.RingSize
import com.nidus.app.ui.common.sectorAt
import com.nidus.app.data.edit.EditEntity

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

    // 这里**不做滑入动画** —— 从日视图、月视图进来都要先验证指纹,
    // 动画一开始就会被系统弹窗打断,看起来像卡了一下。干脆直接出现。
    fun close() {
        onExit()
    }

    // 一天 = 一个气泡。所以先把同一 (月, 日) 的聚到一组。
    // 放在前面:下面的"整体翻面"要先知道有哪些天。
    val days: List<MemorialDay> = remember(memorials) {
        memorials
            .groupBy { it.month to it.day }
            .map { (md, list) ->
                MemorialDay(
                    month = md.first,
                    day = md.second,
                    items = list.sortedBy { it.createdAt },
                )
            }
            .sortedWith(compareBy({ it.month }, { it.day }))
    }

    // 默认面:正面。按"每一条纪念"记 —— 同一天的几条各自独立翻面。
    val faceOverrides = remember { mutableStateOf<Map<String, Boolean>>(emptyMap()) }
    var flipStage by remember { mutableStateOf(0) }
    fun faceOf(memorial: Memorial): Boolean = faceOverrides.value[memorial.id] ?: true

    fun cycleFaces() {
        // 默认正面 → 长按第一次全翻到背面;被单独翻过的话,先全部归位到正面
        faceOverrides.value = nextAllFaces(
            current = faceOverrides.value,
            ids = memorials.map { it.id },
            defaultFace = { true },
            flippedFace = false,
        )
    }

    // 分组:月 / 日
    var groupByMonth by remember { mutableStateOf(true) }

    val sections: List<Pair<String, List<MemorialDay>>> = remember(days, groupByMonth) {
        if (days.isEmpty()) {
            emptyList()
        } else if (!groupByMonth) {
            // 选「日」:每一天一段,标题就是那一天
            days.map { "${it.month}月${it.day}日" to listOf(it) }
        } else {
            days.groupBy { it.month }.toSortedMap().map { (month, list) ->
                "${month}月" to list
            }
        }
    }

    // 这一天有几条纪念 —— 背面要显示
    // (气泡自己会算 items.size,这里不再单独存一份)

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
    var historyMemorial by remember { mutableStateOf<Memorial?>(null) }
    val historyVersions by remember(historyMemorial) {
        val id = historyMemorial?.id
        if (id == null) flowOf(emptyList()) else repository.observeVersions(id)
    }.collectAsState(initial = emptyList())

    // 新建 / 编辑卡片
    var sheetSeed by remember { mutableStateOf<Memorial?>(null) }
    var creating by remember { mutableStateOf(false) }

    /** 新建纪念时没点确定就退出的内容,下次新建可以恢复。 */
    var memorialDraft by remember { mutableStateOf<MemorialDraft?>(null) }
    var purgeTarget by remember { mutableStateOf<Memorial?>(null) }
    var sheetTopPx by remember { mutableStateOf(0f) }

    LaunchedEffect(ringSector, ringId) {
        if (ringSector == RingSector.COPY) {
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
            RingSector.COPY -> if (!upgraded) {
                clipboard?.setPrimaryClip(ClipData.newPlainText("nidus", target.content))
            }
            RingSector.EDIT -> {
                // 过了一年编辑窗口的也能打开,只是保存会被拦住
                sheetSeed = target
            }
            RingSector.DELETE -> purgeTarget = target
            RingSector.COUNTDOWN, RingSector.TODO -> Unit
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            // 现在它是盖在日视图上的一层,自己要有底色,否则缝隙会透出下面的内容
            .background(MaterialTheme.colorScheme.background)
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
                    .heightIn(min = PageMetrics.HeaderMin)
                    .padding(horizontal = PageMetrics.HeaderH, vertical = PageMetrics.HeaderV),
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
                            start = PageMetrics.ListH,
                            top = PageMetrics.ListTop,
                            end = PageMetrics.ListH,
                            bottom = PageMetrics.ListBottom,
                        ),
                    verticalArrangement = Arrangement.spacedBy(PageMetrics.ItemGap),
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
                                    // 靠左 —— 居中会和正面那些「第 N 年」的线撞在一起
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 8.dp),
                                )
                            }
                        }
                        items(items = section.second, key = { "${it.month}-${it.day}" }) { day ->
                            // 一天一组:同一天的几条就是几个气泡挨在一起,各自独立翻面。
                            // 组内间距(6dp)比天与天之间(12dp)小,视觉上成一组。
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(PageMetrics.GroupGap),
                            ) {
                                day.items.forEach { memorial ->
                                    MemorialBubble(
                                        memorial = memorial,
                                        thisYear = thisYear,
                                        // 月分组时段标题只有月份,正面要补日期
                                        showDateOnFront = groupByMonth,
                                        flipped = faceOf(memorial),
                                        highlighted = ringId == memorial.id,
                                        dimmed = ringId != null && ringId != memorial.id,
                                        onToggleFlip = {
                                            if (ringId == null) {
                                                faceOverrides.value = faceOverrides.value +
                                                    (memorial.id to !faceOf(memorial))
                                            } else {
                                                closeRing()
                                            }
                                        },
                                        onLongPressBack = {
                                            if (ringId == null) historyMemorial = memorial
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
                                                    if (next != RingSector.COPY && next != RingSector.EDIT) {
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
            }
        }

        BottomCircleButton(
            text = "退出",
            fontSize = 14.sp,
            dimmed = ringId != null,
            onClick = { if (ringId == null) close() },
            searchable = true,
            searchHint = "纪念碑搜索",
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
            // 按住不放会连续翻,不用抬起来再按
            repeatWhileHeld = true,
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

        historyMemorial?.let { memorial ->
            NoteEditHistoryDialog(
                edits = historyVersions.map { edit ->
                    val savedAt = java.time.LocalDateTime.ofInstant(
                        java.time.Instant.ofEpochMilli(edit.savedAt),
                        java.time.ZoneId.systemDefault(),
                    )
                    NoteEdit(
                        id = edit.id,
                        startedAt = java.time.LocalDateTime.ofInstant(
                            java.time.Instant.ofEpochMilli(edit.startedAt),
                            java.time.ZoneId.systemDefault(),
                        ),
                        savedAt = savedAt,
                        content = edit.content,
                        // 这一版是在第几周年改的
                        ruleLabel = "改于 ${(savedAt.year - memorial.startYear).coerceAtLeast(0)} 周年",
                    )
                },
                onDismiss = { historyMemorial = null },
                subtitle = "纪念 ${memorial.startYear}年${memorial.month}月${memorial.day}日",
            )
        }

        purgeTarget?.let { target ->
            AlertDialog(
                onDismissRequest = { purgeTarget = null },
                title = { Text("删除这个碑？") },
                text = { Text("它会移入回收站，之后可以恢复。") },
                confirmButton = {
                    TextButton(
                        onClick = {
                            val id = target.id
                            purgeTarget = null
                            scope.launch {
                                repository.moveToTrash(id)
                                Toast.makeText(context, "已移入回收站", Toast.LENGTH_SHORT).show()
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
                onCheckExists = { month, day -> repository.existsOn(month, day) },
                draft = memorialDraft,
                onSaveDraft = { memorialDraft = it },
                onDismiss = { creating = false },
                onConfirm = { month, day, year, content ->
                    creating = false
                    memorialDraft = null
                    if (content.isNotBlank()) {
                        scope.launch {
                            val ok = repository.create(month, day, year, content)
                            Toast.makeText(
                                context,
                                if (ok) {
                                    "已立纪念"
                                } else {
                                    // 提示里写清是哪一天,不用"这一天"这种相对说法
                                    "${month}月${day}日已经有一条纪念了，去编辑它"
                                },
                                Toast.LENGTH_SHORT,
                            ).show()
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
                // 编辑时排除自己,不然会说自己重复
                onCheckExists = { month, day -> repository.existsOn(month, day, editing.id) },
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

/** 列表里的一行:一天 + 这一天的所有纪念。 */
private data class MemorialDay(
    val month: Int,
    val day: Int,
    val items: List<Memorial>,
) {
    val key: String get() = "$month-$day"
}

/** 「月 / 日」两档。纪念没有年份和时刻,所以不需要四格。 */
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


private fun EditEntity.toNoteEdit(): NoteEdit {
    val zone = ZoneId.systemDefault()
    return NoteEdit(
        id = id,
        startedAt = LocalDateTime.ofInstant(Instant.ofEpochMilli(startedAt), zone),
        savedAt = LocalDateTime.ofInstant(Instant.ofEpochMilli(savedAt), zone),
        content = content,
    )
}
