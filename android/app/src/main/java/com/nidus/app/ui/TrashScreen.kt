package com.nidus.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nidus.app.data.NoteRepository
import com.nidus.app.ui.model.Note
import com.nidus.app.ui.model.TrashItem
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import java.time.YearMonth
import java.time.format.DateTimeFormatter

private val TRASH_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss")
private val TRASH_DAY: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy年M月d日")

/** 列表按什么单位分段。默认「时」= 不分段,一条接一条。 */
enum class TrashGroup(val label: String) {
    YEAR("年"),
    MONTH("月"),
    DAY("日"),
    HOUR("时"),
}

/**
 * 回收站。
 *
 * 气泡和日视图**用同一个 [NoteBubble]**,区别只有:
 *   - 气泡外面多一行删除时间(粗细按分段粒度变化)
 *   - 正面多「恢复」「彻底删除」
 *   - 圆环里只有「复制」可用
 */
@Composable
fun TrashScreen(
    onExit: () -> Unit,
    onJumpToToday: () -> Unit,
) {
    val context = LocalContext.current
    val repository = remember { NoteRepository(context) }
    val items by remember { repository.observeTrash() }.collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()

    var group by remember { mutableStateOf(TrashGroup.HOUR) }
    val flippedIds = remember { mutableStateOf<Set<String>>(emptySet()) }
    val expandedIds = remember { mutableStateOf<Set<String>>(emptySet()) }

    // ---- 圆环 ----
    var ringNoteId by remember { mutableStateOf<String?>(null) }
    var ringCenter by remember { mutableStateOf(Offset.Zero) }
    var ringSector by remember { mutableStateOf<RingSector?>(null) }
    var ringUpgraded by remember { mutableStateOf(false) }
    val density = LocalDensity.current
    val innerPx = with(density) { RingSize.innerRadius.toPx() }
    val outerPx = with(density) { RingSize.outerRadius.toPx() }
    val clipboard = remember { context.getSystemService(ClipboardManager::class.java) }
    val vibrator = remember { context.getSystemService(Vibrator::class.java) }

    // ---- 编辑记录 ----
    var historyNoteId by remember { mutableStateOf<String?>(null) }
    val historyEdits by remember(historyNoteId) {
        val id = historyNoteId
        if (id == null) flowOf(emptyList()) else repository.observeEdits(id)
    }.collectAsState(initial = emptyList())

    // ---- 确认框 ----
    var restoreTarget by remember { mutableStateOf<TrashItem?>(null) }
    var purgeTarget by remember { mutableStateOf<TrashItem?>(null) }
    var confirmClearAll by remember { mutableStateOf(false) }

    fun closeRing() {
        ringNoteId = null
        ringSector = null
        ringUpgraded = false
    }

    fun flipAll() {
        flippedIds.value = if (flippedIds.value.isEmpty()) {
            items.map { it.id }.toSet()
        } else {
            emptySet()
        }
    }

    fun commitRing() {
        val id = ringNoteId
        val sector = ringSector
        val upgraded = ringUpgraded
        closeRing()
        if (id == null || sector == null) return
        // 回收站里只有「复制」可用:导出、编辑、删除都是灰的
        if (sector == RingSector.LEFT && !upgraded) {
            val target = items.firstOrNull { it.id == id } ?: return
            clipboard?.setPrimaryClip(ClipData.newPlainText("nidus", target.content))
        }
    }

    val sections = remember(items, group) { buildSections(items, group) }

    Box(Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                // 这一页没有 Scaffold,状态栏和导航栏的让位要自己补
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            // 顶部:标题 + 分段选择 + 清空
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
            ) {
                Text(
                    text = "回收站",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.align(Alignment.CenterStart),
                )
                GroupSelector(
                    selected = group,
                    onSelect = { group = it },
                    modifier = Modifier.align(Alignment.Center),
                )
                if (items.isNotEmpty()) {
                    TextButton(
                        onClick = { confirmClearAll = true },
                        modifier = Modifier.align(Alignment.CenterEnd),
                    ) {
                        Text("清空全部", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            if (items.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "回收站是空的",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                LazyColumn(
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
                        if (header != null) {
                            item(key = "header-$header") {
                                Text(
                                    text = header,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 8.dp),
                                )
                            }
                        }
                        items(items = section.second, key = { it.id }) { item ->
                            Column(Modifier.fillMaxWidth()) {
                                Text(
                                    text = lineOf(item, group),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(bottom = 5.dp),
                                )
                                NoteBubble(
                                    note = item.toNote(),
                                    flipped = flippedIds.value.contains(item.id),
                                    highlighted = false,
                                    dimmed = ringNoteId != null && ringNoteId != item.id,
                                    onToggle = {
                                        if (ringNoteId == null) {
                                            flippedIds.value =
                                                if (flippedIds.value.contains(item.id)) {
                                                    flippedIds.value - item.id
                                                } else {
                                                    flippedIds.value + item.id
                                                }
                                        } else {
                                            closeRing()
                                        }
                                    },
                                    onRingStart = { position ->
                                        ringNoteId = item.id
                                        ringCenter = position
                                        ringSector = null
                                        ringUpgraded = false
                                    },
                                    onRingMove = { position ->
                                        if (ringNoteId == item.id) {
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
                                    onLongPressBack = {
                                        if (ringNoteId == null) historyNoteId = item.id
                                    },
                                    expanded = expandedIds.value.contains(item.id),
                                    onToggleExpand = {
                                        expandedIds.value =
                                            if (expandedIds.value.contains(item.id)) {
                                                expandedIds.value - item.id
                                            } else {
                                                expandedIds.value + item.id
                                            }
                                    },
                                    frontActions = {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            // 靠左放:贴右边容易在单手操作时误触
                                            horizontalArrangement = Arrangement.Start,
                                        ) {
                                            TextButton(
                                                onClick = { restoreTarget = item },
                                            ) { Text("恢复") }
                                            TextButton(onClick = { purgeTarget = item }) {
                                                Text(
                                                    text = "彻底删除",
                                                    color = MaterialTheme.colorScheme.error,
                                                )
                                            }
                                        }
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }

        // 底部两个圆按钮:退出 / 今
        BottomCircleButton(
            text = "退出",
            fontSize = 14.sp,
            dimmed = ringNoteId != null,
            onClick = { if (ringNoteId == null) onExit() },
            modifier = Modifier
                .align(Alignment.BottomStart)
                .navigationBarsPadding()
                .padding(16.dp),
        )
        BottomCircleButton(
            text = "今",
            fontSize = 16.sp,
            dimmed = ringNoteId != null,
            onClick = { if (ringNoteId == null) onJumpToToday() },
            onLongPress = {
                vibrator?.vibrate(VibrationEffect.createOneShot(80, 255))
                flipAll()
            },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(16.dp),
        )

        // 圆环
        if (ringNoteId != null) {
            NoteRingMenu(
                center = ringCenter,
                selected = ringSector,
                upgraded = ringUpgraded,
                enabled = RingEnabled(
                    copy = true,
                    export = false,
                    edit = false,
                    delete = false,
                ),
            )
        }

        // 编辑记录
        if (historyNoteId != null) {
            NoteEditHistoryDialog(
                edits = historyEdits,
                onDismiss = { historyNoteId = null },
            )
        }
    }

    // 恢复一条:也要确认 —— 手一滑就把记事放回去了,很难再找到它
    restoreTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { restoreTarget = null },
            title = { Text("恢复这条记事？") },
            text = { Text("它会回到原来的日期。") },
            confirmButton = {
                TextButton(onClick = {
                    val id = target.id
                    restoreTarget = null
                    scope.launch {
                        repository.restore(id)
                        Toast.makeText(context, "已恢复", Toast.LENGTH_SHORT).show()
                    }
                }) {
                    Text("恢复")
                }
            },
            dismissButton = {
                TextButton(onClick = { restoreTarget = null }) { Text("取消") }
            },
        )
    }

    // 彻底删除一条
    purgeTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { purgeTarget = null },
            title = { Text("彻底删除？") },
            text = { Text("这条记事的正文和全部修改记录都会被清除，无法撤销。") },
            confirmButton = {
                TextButton(onClick = {
                    val id = target.id
                    purgeTarget = null
                    scope.launch {
                        repository.purge(id)
                        Toast.makeText(context, "已彻底删除", Toast.LENGTH_SHORT).show()
                    }
                }) {
                    Text("删除", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { purgeTarget = null }) { Text("取消") }
            },
        )
    }

    // 清空
    if (confirmClearAll) {
        AlertDialog(
            onDismissRequest = { confirmClearAll = false },
            title = { Text("清空回收站？") },
            text = { Text("将永久删除 ${items.size} 条记事，无法撤销。") },
            confirmButton = {
                TextButton(onClick = {
                    val count = items.size
                    confirmClearAll = false
                    scope.launch {
                        repository.purgeAllTrash()
                        Toast.makeText(context, "已清空 $count 条", Toast.LENGTH_SHORT).show()
                    }
                }) {
                    Text("全部删除", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmClearAll = false }) { Text("取消") }
            },
        )
    }
}

/** 四个连在一起的方框:年 / 月 / 日 / 时。 */
@Composable
private fun GroupSelector(
    selected: TrashGroup,
    onSelect: (TrashGroup) -> Unit,
    modifier: Modifier = Modifier,
) {
    val outline = MaterialTheme.colorScheme.outline
    Row(
        modifier = modifier
            .height(IntrinsicSize.Min)
            .clip(RoundedCornerShape(8.dp))
            .border(1.dp, outline, RoundedCornerShape(8.dp)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TrashGroup.entries.forEachIndexed { index, option ->
            if (index > 0) {
                Box(
                    Modifier
                        .width(1.dp)
                        .fillMaxHeight()
                        .background(outline)
                )
            }
            Box(
                modifier = Modifier
                    .background(
                        if (option == selected) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            Color.Transparent
                        }
                    )
                    .clickable { onSelect(option) }
                    .padding(horizontal = 12.dp, vertical = 5.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = option.label,
                    style = MaterialTheme.typography.labelMedium,
                )
            }
        }
    }
}

/**
 * 按粒度分段。返回「标题(可能为 null) → 这一段里的记事」。
 *
 * 标题承担"粗"的部分,气泡外面那行补"细"的部分,合起来正好是一个完整时间。
 */
private fun buildSections(
    items: List<TrashItem>,
    group: TrashGroup,
): List<Pair<String?, List<TrashItem>>> = when (group) {
    TrashGroup.HOUR -> listOf(null to items)
    TrashGroup.DAY -> items
        .groupBy { it.deletedAt.toLocalDate() }
        .map { (day, list) -> day.format(TRASH_DAY) to list }
    TrashGroup.MONTH -> items
        .groupBy { YearMonth.from(it.deletedAt) }
        .map { (month, list) -> "${month.year}年${month.monthValue}月" to list }
    TrashGroup.YEAR -> items
        .groupBy { it.deletedAt.year }
        .map { (year, list) -> "${year}年" to list }
}

private fun lineOf(item: TrashItem, group: TrashGroup): String {
    val date = item.deletedAt.toLocalDate()
    val time = item.deletedAt.format(TRASH_TIME)
    return when (group) {
        TrashGroup.HOUR -> "${date.format(TRASH_DAY)} $time 删除"
        TrashGroup.DAY -> "$time 删除"
        TrashGroup.MONTH -> "${date.dayOfMonth}日 $time 删除"
        TrashGroup.YEAR -> "${date.monthValue}月${date.dayOfMonth}日 $time 删除"
    }
}

private fun TrashItem.toNote(): Note = Note(
    id = id,
    createdAt = createdAt,
    savedAt = savedAt,
    editCount = editCount,
    content = content,
)
