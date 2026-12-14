package com.nidus.app.ui.announce

import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.nidus.app.data.memorial.MemorialRepository
import com.nidus.app.data.todo.TodoRepository
import com.nidus.app.ui.common.PageMetrics
import com.nidus.app.ui.common.sectorAt
import com.nidus.app.ui.memorial.MemorialBubble
import com.nidus.app.ui.model.Announcement
import com.nidus.app.ui.note.NoteEditHistoryDialog
import com.nidus.app.ui.todo.TodoBubble
import java.time.LocalDate
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.platform.LocalDensity

/**
 * 「告」单击时弹出来的这一层。
 *
 * 里面只放**这次的条目**:
 *   - 自动弹时是"新进入窗口的"
 *   - 手点时是"7 天内全部"
 *
 * 条目是**真的气泡**:能翻面、能展开、长按背面看编辑记录。
 * **弹窗里长按正面 = 直接复制**(圆环外径 84dp,在这张卡片里会被裁掉一半),
 * 完整的圆环放在公告页。
 */
@Composable
fun AnnouncementSheet(
    announcements: List<Announcement>,
    /** 自动弹的标题写「有新的事」,手点的写「7 天内」。 */
    title: String,
    onOpenAll: () -> Unit,
    onDismiss: () -> Unit,
) {
    // 弹窗尺寸固定,不随内容变:
    // 一条和十条一样大,展开气泡时边框不动 —— 内容在列表里自己滚。
    val screenHeight = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp.dp
    val cardHeight = minOf(screenHeight * 0.6f, 420.dp)

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier.width(300.dp).height(cardHeight),
            shape = RoundedCornerShape(16.dp),
            tonalElevation = 3.dp,
        ) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(title, style = MaterialTheme.typography.titleMedium)
                }
                Spacer(Modifier.size(8.dp))

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = if (announcements.isEmpty()) {
                        Alignment.Center
                    } else {
                        Alignment.TopStart
                    },
                ) {
                    if (announcements.isEmpty()) {
                        Text(
                            text = "近七天没有要来的",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        AnnouncementFeed(
                            items = announcements,
                            modifier = Modifier.fillMaxSize(),
                            ringEnabled = false,
                        )
                    }
                }

                Spacer(Modifier.size(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onOpenAll) { Text("查看全部") }
                    TextButton(onClick = onDismiss) { Text("知道了") }
                }
            }
        }
    }
}

/**
 * 公告的条目列表 —— 弹窗和公告页共用,**只有这一份实现**。
 *
 * 自己管:翻面、展开、编辑记录;圆环由调用方决定要不要(见 [ringEnabled])。
 */
@Composable
fun AnnouncementFeed(
    items: List<Announcement>,
    modifier: Modifier = Modifier,
    ringEnabled: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    listState: LazyListState = rememberLazyListState(),
    onRingStart: (Announcement, Offset) -> Unit = { _, _ -> },
    onRingMove: (Offset) -> Unit = {},
    onRingEnd: () -> Unit = {},
    onRingCancel: () -> Unit = {},
) {
    val context = LocalContext.current
    val todoRepository = remember { TodoRepository(context) }
    val memorialRepository = remember { MemorialRepository(context) }
    val clipboard = remember { context.getSystemService(ClipboardManager::class.java) }

    // 记的是"已经翻到背面"的那些 —— 默认显示正面
    val backSet = remember { mutableStateOf<Set<String>>(emptySet()) }
    val expandedIds = remember { mutableStateOf<Set<String>>(emptySet()) }

    // 按住的那一条:圆环的扇区由坐标算,弹窗里则是"按住就复制"的那一条
    var heldItem by remember { mutableStateOf<Announcement?>(null) }
    var ringCenter by remember { mutableStateOf(Offset.Zero) }
    var ringSector by remember { mutableStateOf<com.nidus.app.ui.common.RingSector?>(null) }

    val density = LocalDensity.current
    val innerPx = with(density) { com.nidus.app.ui.common.RingSize.innerRadius.toPx() }
    val outerPx = with(density) { com.nidus.app.ui.common.RingSize.outerRadius.toPx() }

    var historyItem by remember { mutableStateOf<Announcement?>(null) }
    val historyEdits by remember(historyItem) {
        val item = historyItem
        when {
            item == null -> flowOf(emptyList())
            // 待办那边已经给出 NoteEdit;纪念给的是原始版本行,要转一下
            item.todo != null -> todoRepository.observeVersions(item.todo.id)
            item.memorial != null -> memorialRepository.observeVersions(item.memorial.id)
                .map { list -> list.map { it.toNoteEditRow() } }
            else -> flowOf(emptyList())
        }
    }.collectAsState(initial = emptyList())

    /** 复制这一条的正文。 */
    fun copy(item: Announcement) {
        val text = item.todo?.text ?: item.memorial?.content ?: return
        clipboard?.setPrimaryClip(ClipData.newPlainText("nidus", text))
        Toast.makeText(context, "已复制", Toast.LENGTH_SHORT).show()
    }

    Box(Modifier.fillMaxWidth()) {
        LazyColumn(
            state = listState,
            modifier = modifier.fillMaxWidth(),
            contentPadding = contentPadding,
            verticalArrangement = Arrangement.spacedBy(PageMetrics.ItemGap),
        ) {
            items(items = items, key = { it.key }) { item ->
                AnnouncementBubble(
                    item = item,
                    flipped = !backSet.value.contains(item.key),
                    expanded = expandedIds.value.contains(item.key),
                    onToggleFlip = {
                        // 展开状态下翻面,背面会被撑成全文那么长 —— 先收起这一条
                        expandedIds.value = expandedIds.value - item.key
                        backSet.value = if (backSet.value.contains(item.key)) {
                            backSet.value - item.key
                        } else {
                            backSet.value + item.key
                        }
                    },
                    onToggleExpand = {
                        expandedIds.value = if (expandedIds.value.contains(item.key)) {
                            expandedIds.value - item.key
                        } else {
                            expandedIds.value + item.key
                        }
                    },
                    onLongPressBack = { historyItem = item },
                    onRingStart = { position ->
                        if (ringEnabled) {
                            heldItem = item
                            ringCenter = position
                            ringSector = null
                            onRingStart(item, position)
                        } else {
                            // 弹窗里没有圆环:按住正面就是复制
                            copy(item)
                        }
                    },
                    onRingMove = { position ->
                        if (ringEnabled) {
                            ringSector = sectorAt(position, ringCenter, innerPx, outerPx)
                            onRingMove(position)
                        }
                    },
                    onRingEnd = {
                        if (ringEnabled) {
                            if (ringSector == com.nidus.app.ui.common.RingSector.COPY) {
                                heldItem?.let { copy(it) }
                            }
                            heldItem = null
                            ringSector = null
                            onRingEnd()
                        }
                    },
                    onRingCancel = {
                        if (ringEnabled) {
                            heldItem = null
                            ringSector = null
                            onRingCancel()
                        }
                    },
                )
            }
        }

        // 圆环由调用方画在自己那一层(公告页的根 Box),这里不画 ——
        // 画在列表里会被裁切,坐标也会错位
    }

    if (historyItem != null) {
        NoteEditHistoryDialog(
            edits = historyEdits,
            onDismiss = { historyItem = null },
        )
    }
}

/**
 * 一条公告:待办用待办气泡,纪念用纪念气泡。
 *
 * 两类气泡长得像(都是同一套外壳),所以**外面标一个类型** —— 待办 / 纪念,
 * 不然在混排的公告里分不出这条是"要做的事"还是"要记的日子"。
 */
@Composable
fun AnnouncementBubble(
    item: Announcement,
    flipped: Boolean,
    expanded: Boolean = false,
    onToggleFlip: () -> Unit,
    onToggleExpand: () -> Unit = {},
    onLongPressBack: () -> Unit = {},
    onRingStart: (Offset) -> Unit = {},
    onRingMove: (Offset) -> Unit = {},
    onRingEnd: () -> Unit = {},
    onRingCancel: () -> Unit = {},
) {
    val todo = item.todo
    val memorial = item.memorial
    Column(Modifier.fillMaxWidth()) {
        // 两类气泡共用同一套外壳,外面标一个类型才分得清
        Text(
            text = if (todo != null) "待办" else "纪念",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.size(2.dp))
        if (todo != null) {
            TodoBubble(
                todo = todo,
                flipped = flipped,
                highlighted = false,
                dimmed = false,
                expanded = expanded,
                onToggleExpand = onToggleExpand,
                onToggleFlip = onToggleFlip,
                onLongPressBack = onLongPressBack,
                onRingStart = onRingStart,
                onRingMove = onRingMove,
                onRingEnd = onRingEnd,
                onRingCancel = onRingCancel,
            )
        } else if (memorial != null) {
            MemorialBubble(
                memorial = memorial,
                thisYear = LocalDate.now().year,
                showDateOnFront = true,
                flipped = flipped,
                highlighted = false,
                dimmed = false,
                onToggleFlip = onToggleFlip,
                onLongPressBack = onLongPressBack,
                onRingStart = onRingStart,
                onRingMove = onRingMove,
                onRingEnd = onRingEnd,
                onRingCancel = onRingCancel,
            )
        }
    }
}

/** 版本记录行 → 编辑记录弹窗要的形状(公告里用不到"改于 N 周年",只取时间与正文)。 */
private fun com.nidus.app.data.edit.EditEntity.toNoteEditRow(): com.nidus.app.ui.model.NoteEdit {
    val zone = java.time.ZoneId.systemDefault()
    return com.nidus.app.ui.model.NoteEdit(
        id = id,
        startedAt = java.time.LocalDateTime.ofInstant(
            java.time.Instant.ofEpochMilli(startedAt), zone,
        ),
        savedAt = java.time.LocalDateTime.ofInstant(
            java.time.Instant.ofEpochMilli(savedAt), zone,
        ),
        content = content,
    )
}
