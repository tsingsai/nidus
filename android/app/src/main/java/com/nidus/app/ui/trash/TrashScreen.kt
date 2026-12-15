package com.nidus.app.ui.trash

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import com.nidus.app.ui.common.BOTTOM_BUTTON_MARGIN
import com.nidus.app.ui.common.BottomCircleButton
import com.nidus.app.ui.model.Memorial
import com.nidus.app.ui.memorial.MemorialBubble
import com.nidus.app.data.memorial.MemorialRepository
import com.nidus.app.ui.model.Note
import com.nidus.app.ui.note.NoteBubble
import com.nidus.app.ui.model.NoteEdit
import com.nidus.app.ui.note.NoteEditHistoryDialog
import com.nidus.app.data.note.NoteRepository
import com.nidus.app.ui.common.NoteRingMenu
import com.nidus.app.ui.common.PageMetrics
import com.nidus.app.ui.common.RingEnabled
import com.nidus.app.ui.common.RingSector
import com.nidus.app.ui.common.RingSize
import com.nidus.app.ui.model.Todo
import com.nidus.app.ui.todo.TodoBubble
import com.nidus.app.data.todo.TodoRepository
import com.nidus.app.ui.common.sectorAt
import com.nidus.app.ui.model.TrashItem
import com.nidus.app.data.edit.EditEntity

private val DELETED_AT: DateTimeFormatter = DateTimeFormatter.ofPattern("M月d日 HH:mm:ss")

/** 回收站里装哪一类。顺序就是按钮的顺序:碑 / 待 / 札。 */
private enum class TrashKind(val label: String) {
    MEMORIAL("碑"),
    TODO("待"),
    NOTE("札"),
}

/** 回收站里的一条。三种东西混在一起,靠 [kind] 决定用哪个气泡。 */
private data class TrashEntry(
    val id: String,
    val kind: TrashKind,
    val deletedAt: LocalDateTime,
    val content: String,
    val note: Note? = null,
    val todo: Todo? = null,
    val memorial: Memorial? = null,
)

/**
 * 回收站。**装三种东西:札(记事)、待(待办)、碑(纪念)。**
 *
 * 顶上一排是**类型筛选**(不是原来的年月日时)—— 用户说回收站不会留很久,
 * 按种类找比按时间找有用。「全部」那一档按删除时间倒序,就是"按时间看"。
 */
@Composable
fun TrashScreen(
    onExit: () -> Unit,
    onJumpToToday: () -> Unit,
    onOpenSearch: () -> Unit,
) {
    val context = LocalContext.current
    val noteRepository = remember { NoteRepository(context) }
    val todoRepository = remember { TodoRepository(context) }
    val memorialRepository = remember { MemorialRepository(context) }
    val scope = rememberCoroutineScope()

    val notes by remember { noteRepository.observeTrash() }.collectAsState(initial = emptyList())
    val todos by remember { todoRepository.observeTrash() }.collectAsState(initial = emptyList())
    val memorials by remember { memorialRepository.observeTrash() }
        .collectAsState(initial = emptyList())

    // 默认看「札」—— 回收站里最多的就是记事
    var kindFilter by remember { mutableStateOf(TrashKind.NOTE) }

    val entries: List<TrashEntry> = remember(notes, todos, memorials) {
        buildList {
            notes.forEach {
                add(
                    TrashEntry(
                        id = it.id,
                        kind = TrashKind.NOTE,
                        deletedAt = it.deletedAt,
                        content = it.content,
                        note = it.toNote(),
                    )
                )
            }
            todos.forEach {
                add(
                    TrashEntry(
                        id = it.id,
                        kind = TrashKind.TODO,
                        deletedAt = it.deletedAt ?: it.createdAt,
                        content = it.text,
                        todo = it,
                    )
                )
            }
            memorials.forEach {
                add(
                    TrashEntry(
                        id = it.id,
                        kind = TrashKind.MEMORIAL,
                        deletedAt = it.deletedAt ?: it.createdAt,
                        content = it.content,
                        memorial = it,
                    )
                )
            }
        }.sortedByDescending { it.deletedAt }
    }

    val visible = remember(entries, kindFilter) {
        entries.filter { it.kind == kindFilter }
    }

    val listState = rememberLazyListState()
    /** 已经翻到**背面**的那些 —— 默认空,即全部显示正面。 */
    val flippedIds = remember { mutableStateOf<Set<String>>(emptySet()) }
    /** 哪些记事的正文展开了。 */
    val expandedIds = remember { mutableStateOf<Set<String>>(emptySet()) }

    // 圆环:回收站里只有「复制」能用
    var ringId by remember { mutableStateOf<String?>(null) }
    var ringCenter by remember { mutableStateOf(Offset.Zero) }
    var ringSector by remember { mutableStateOf<RingSector?>(null) }
    var ringUpgraded by remember { mutableStateOf(false) }
    val density = LocalDensity.current
    val innerPx = with(density) { RingSize.innerRadius.toPx() }
    val outerPx = with(density) { RingSize.outerRadius.toPx() }
    val clipboard = remember { context.getSystemService(ClipboardManager::class.java) }
    val vibrator = remember { context.getSystemService(Vibrator::class.java) }

    var restoreTarget by remember { mutableStateOf<TrashEntry?>(null) }
    var purgeTarget by remember { mutableStateOf<TrashEntry?>(null) }
    var confirmClearAll by remember { mutableStateOf(false) }

    // 滑入 / 滑出。参数和待办页一样(340ms),但**从左边进来** ——
    // 待办从右边来,回收站从左边来,方向本身就是暗示。
    val screenWidth = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp.dp
    var shown by remember { mutableStateOf(false) }
    val offsetX by androidx.compose.animation.core.animateDpAsState(
        targetValue = if (shown) 0.dp else -screenWidth,
        animationSpec = androidx.compose.animation.core.tween(durationMillis = 340),
        label = "trash-slide",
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

    // 背面长按 → 这一条的编辑记录。三种各有各的来源。
    var historyEntry by remember { mutableStateOf<TrashEntry?>(null) }
    val historyEdits by remember(historyEntry) {
        val target = historyEntry
        when (target?.kind) {
            null -> kotlinx.coroutines.flow.flowOf(emptyList())
            TrashKind.NOTE -> noteRepository.observeEdits(target.id)
            TrashKind.TODO -> todoRepository.observeVersions(target.id)
            TrashKind.MEMORIAL -> memorialRepository.observeVersions(target.id)
                .map { list -> list.map { it.toNoteEditFor(target.memorial) } }
        }
    }.collectAsState(initial = emptyList())

    fun closeRing() {
        ringId = null
        ringSector = null
        ringUpgraded = false
    }

    /** 单条翻面:先把这一条收起 —— 展开状态下翻,背面会被撑成全文那么长。 */
    fun toggleOne(id: String) {
        expandedIds.value = expandedIds.value - id
        toggleFlip(id, flippedIds)
    }

    fun flipAll() {
        expandedIds.value = emptySet()
        flippedIds.value = if (flippedIds.value.isEmpty()) {
            visible.map { it.id }.toSet()
        } else {
            emptySet()
        }
    }

    fun commitRing() {
        val id = ringId
        val sector = ringSector
        val upgraded = ringUpgraded
        closeRing()
        if (id == null || sector == null) return
        val target = visible.firstOrNull { it.id == id } ?: return
        when (sector) {
            RingSector.COPY -> if (!upgraded) {
                clipboard?.setPrimaryClip(ClipData.newPlainText("nidus", target.content))
            }
            // 回收站里:编辑位 = 恢复,删除位 = 彻底删除
            RingSector.EDIT -> restoreTarget = target
            RingSector.DELETE -> purgeTarget = target
            RingSector.COUNTDOWN, RingSector.TODO -> Unit
        }
    }

    LaunchedEffect(kindFilter) {
        listState.scrollToItem(0)
    }

    Box(
        Modifier
            .fillMaxSize()
            // 现在它是盖在日视图上的一层,自己要有底色,否则缝隙会透出下面的内容
            .background(MaterialTheme.colorScheme.background)
            .offset(x = offsetX)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            // 页头:标题 + 类型筛选 + 清空
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = PageMetrics.HeaderMin)
                    .padding(horizontal = PageMetrics.HeaderH, vertical = PageMetrics.HeaderV),
            ) {
                Text(
                    text = "回收站",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.align(Alignment.CenterStart),
                )
                KindFilter(
                    selected = kindFilter,
                    onSelect = { kindFilter = it },
                    modifier = Modifier.align(Alignment.Center),
                )
                // 和日视图那个「碑」同一种小方块,不用 TextButton ——
                // TextButton 自带 40dp 最小高和内边距,会把页头撑得比别的页高
                Text(
                    text = "清空",
                    style = MaterialTheme.typography.labelLarge,
                    color = if (visible.isEmpty()) {
                        // 空的分类里它是灰的,但**仍然在** —— 直接消失会让人以为没有这个功能
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                    } else {
                        MaterialTheme.colorScheme.error
                    },
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .clip(RoundedCornerShape(6.dp))
                        .clickable(enabled = visible.isNotEmpty()) { confirmClearAll = true }
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            if (visible.isEmpty()) {
                // 空的时候也占着列表的位置,只是里面没东西 ——
                // 三个标签来回切时页面不会整块跳动
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = "回收站是空的",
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
                    items(items = visible, key = { it.id }) { entry ->
                        Column(Modifier.fillMaxWidth()) {
                            Text(
                                text = "${entry.deletedAt.format(DELETED_AT)} 删除",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.size(4.dp))
                            when (entry.kind) {
                                TrashKind.NOTE -> entry.note?.let { note ->
                                    NoteBubble(
                                        note = note,
                                        flipped = !flippedIds.value.contains(entry.id),
                                        highlighted = ringId == entry.id,
                                        dimmed = ringId != null && ringId != entry.id,
                                        onToggle = { toggleOne(entry.id) },
                                        onRingStart = { p ->
                                            ringId = entry.id
                                            ringCenter = p
                                            ringSector = null
                                            ringUpgraded = false
                                        },
                                        onRingMove = { p ->
                                            if (ringId == entry.id) {
                                                val next = sectorAt(p, ringCenter, innerPx, outerPx)
                                                if (next != ringSector) {
                                                    ringSector = next
                                                    if (next != RingSector.COPY) ringUpgraded = false
                                                }
                                            }
                                        },
                                        onRingEnd = { commitRing() },
                                        onRingCancel = { closeRing() },
                                        onLongPressBack = { if (ringId == null) historyEntry = entry },
                                        // 回收站里也让长文可折叠 —— 之前强制 true,
                                        // 短记事也会挂一个点不动的「收起」
                                        expanded = expandedIds.value.contains(entry.id),
                                        onToggleExpand = {
                                            expandedIds.value =
                                                if (expandedIds.value.contains(entry.id)) {
                                                    expandedIds.value - entry.id
                                                } else {
                                                    expandedIds.value + entry.id
                                                }
                                        },
                                    )
                                }

                                TrashKind.TODO -> entry.todo?.let { todo ->
                                    TodoBubble(
                                        todo = todo,
                                        flipped = !flippedIds.value.contains(entry.id),
                                        highlighted = ringId == entry.id,
                                        dimmed = ringId != null && ringId != entry.id,
                                        onToggleFlip = { toggleOne(entry.id) },
                                        onLongPressBack = { if (ringId == null) historyEntry = entry },
                                        onRingStart = { p ->
                                            ringId = entry.id
                                            ringCenter = p
                                            ringSector = null
                                            ringUpgraded = false
                                        },
                                        onRingMove = { p ->
                                            if (ringId == entry.id) {
                                                val next = sectorAt(p, ringCenter, innerPx, outerPx)
                                                if (next != ringSector) {
                                                    ringSector = next
                                                    if (next != RingSector.COPY) ringUpgraded = false
                                                }
                                            }
                                        },
                                        onRingEnd = { commitRing() },
                                        onRingCancel = { closeRing() },
                                    )
                                }

                                TrashKind.MEMORIAL -> entry.memorial?.let { memorial ->
                                    MemorialBubble(
                                        memorial = memorial,
                                        thisYear = LocalDateTime.now().year,
                                        showDateOnFront = true,
                                        flipped = !flippedIds.value.contains(entry.id),
                                        highlighted = ringId == entry.id,
                                        dimmed = ringId != null && ringId != entry.id,
                                        onToggleFlip = { toggleOne(entry.id) },
                                        onLongPressBack = { if (ringId == null) historyEntry = entry },
                                        onRingStart = { p ->
                                            ringId = entry.id
                                            ringCenter = p
                                            ringSector = null
                                            ringUpgraded = false
                                        },
                                        onRingMove = { p ->
                                            if (ringId == entry.id) {
                                                val next = sectorAt(p, ringCenter, innerPx, outerPx)
                                                if (next != ringSector) {
                                                    ringSector = next
                                                    if (next != RingSector.COPY) ringUpgraded = false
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
            // 按住「退出」向右拖 = 回收站搜索(重写这一页时漏掉了入口)
            searchable = true,
            onOpenSearch = { if (ringId == null) onOpenSearch() },
            searchHint = "回收站搜索",
            // 拉到位时震一下(每 500ms 一次) —— 拖到哪才算够,得有个手感
            vibrate = {
                vibrator?.vibrate(android.os.VibrationEffect.createOneShot(40, 255))
            },
            modifier = Modifier
                .align(Alignment.BottomStart)
                .navigationBarsPadding()
                .padding(BOTTOM_BUTTON_MARGIN),
        )

        BottomCircleButton(
            text = "今",
            fontSize = 18.sp,
            dimmed = ringId != null,
            onClick = { if (ringId == null) onJumpToToday() },
            onLongPress = {
                vibrator?.vibrate(VibrationEffect.createOneShot(80, 255))
                flipAll()
            },
            // 按住不放会连续翻,不用抬起来再按
            repeatWhileHeld = true,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(BOTTOM_BUTTON_MARGIN),
        )

        if (ringId != null) {
            NoteRingMenu(
                center = ringCenter,
                selected = ringSector,
                upgraded = ringUpgraded,
                enabled = RingEnabled(
                    copy = true,
                    export = false,
                    // 这两格换了名字:恢复 / 彻底删除。不放在气泡外面。
                    edit = true,
                    delete = true,
                    editLabel = "恢复",
                    deleteLabel = "彻底删除",
                ),
            )
        }

        restoreTarget?.let { entry ->
            AlertDialog(
                onDismissRequest = { restoreTarget = null },
                title = { Text("恢复这一条？") },
                text = { Text("它会回到原来的位置。") },
                confirmButton = {
                    TextButton(
                        onClick = {
                            restoreTarget = null
                            scope.launch {
                                restore(entry, noteRepository, todoRepository, memorialRepository)
                                Toast.makeText(context, "已恢复", Toast.LENGTH_SHORT).show()
                            }
                        },
                    ) { Text("恢复") }
                },
                dismissButton = {
                    TextButton(onClick = { restoreTarget = null }) { Text("取消") }
                },
            )
        }

        purgeTarget?.let { entry ->
            AlertDialog(
                onDismissRequest = { purgeTarget = null },
                title = { Text("彻底删除？") },
                text = { Text("删掉就找不回来了。") },
                confirmButton = {
                    TextButton(
                        onClick = {
                            purgeTarget = null
                            scope.launch {
                                purge(entry, noteRepository, todoRepository, memorialRepository)
                                Toast.makeText(context, "已彻底删除", Toast.LENGTH_SHORT).show()
                            }
                        },
                    ) { Text("删除", color = MaterialTheme.colorScheme.error) }
                },
                dismissButton = {
                    TextButton(onClick = { purgeTarget = null }) { Text("取消") }
                },
            )
        }

        historyEntry?.let { entry ->
            NoteEditHistoryDialog(
                edits = historyEdits,
                onDismiss = { historyEntry = null },
                subtitle = when (entry.kind) {
                    TrashKind.NOTE -> null
                    TrashKind.TODO -> "待办 · ${entry.content.take(12)}"
                    TrashKind.MEMORIAL -> entry.memorial?.let {
                        "纪念 ${it.startYear}年${it.month}月${it.day}日"
                    }
                },
            )
        }

        if (confirmClearAll) {
            AlertDialog(
                onDismissRequest = { confirmClearAll = false },
                title = { Text("清空回收站？") },
                text = { Text("这里一共有 ${visible.size} 条，删掉就找不回来了。") },
                confirmButton = {
                    TextButton(
                        onClick = {
                            confirmClearAll = false
                            scope.launch {
                                noteRepository.purgeAllTrash()
                                todoRepository.purgeAllTrash()
                                memorialRepository.purgeAllTrash()
                                Toast.makeText(context, "已清空", Toast.LENGTH_SHORT).show()
                            }
                        },
                    ) { Text("全部删除", color = MaterialTheme.colorScheme.error) }
                },
                dismissButton = {
                    TextButton(onClick = { confirmClearAll = false }) { Text("取消") }
                },
            )
        }
    }
}

/** 恢复:按类型走各自的仓库。 */
private suspend fun restore(
    entry: TrashEntry,
    notes: NoteRepository,
    todos: TodoRepository,
    memorials: MemorialRepository,
) {
    when (entry.kind) {
        TrashKind.NOTE -> notes.restore(entry.id)
        TrashKind.TODO -> todos.restore(entry.id)
        TrashKind.MEMORIAL -> memorials.restore(entry.id)
    }
}

/** 彻底删除:按类型走各自的仓库。 */
private suspend fun purge(
    entry: TrashEntry,
    notes: NoteRepository,
    todos: TodoRepository,
    memorials: MemorialRepository,
) {
    when (entry.kind) {
        TrashKind.NOTE -> notes.purge(entry.id)
        TrashKind.TODO -> todos.purge(entry.id)
        TrashKind.MEMORIAL -> memorials.purge(entry.id)
    }
}

private fun toggleFlip(id: String, flippedIds: androidx.compose.runtime.MutableState<Set<String>>) {
    flippedIds.value = if (flippedIds.value.contains(id)) {
        flippedIds.value - id
    } else {
        flippedIds.value + id
    }
}

/** 回收站里圆环只认「复制」,起手都是同一个动作。 */

/** 顶上那一排类型筛选:碑 / 待 / 札(默认札)。 */
@Composable
private fun KindFilter(
    selected: TrashKind,
    onSelect: (TrashKind) -> Unit,
    modifier: Modifier = Modifier,
) {
    val outline = MaterialTheme.colorScheme.outline
    val options: List<TrashKind> = TrashKind.entries

    Row(
        modifier = modifier
            .height(IntrinsicSize.Min)
            .clip(RoundedCornerShape(8.dp))
            .border(1.dp, outline, RoundedCornerShape(8.dp)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        options.forEachIndexed { index, value ->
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
                        if (value == selected) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            Color.Transparent
                        }
                    )
                    .clickable { onSelect(value) }
                    .padding(horizontal = 12.dp, vertical = 5.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(text = value.label, style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

/** TrashItem → Note(气泡要 Note 的形状)。 */
private fun TrashItem.toNote(): Note = Note(
    id = id,
    createdAt = createdAt,
    savedAt = savedAt,
    editCount = editCount,
    content = content,
)

/** 纪念的版本记录 → 编辑记录用的那种形状。 */
private fun EditEntity.toNoteEditFor(memorial: Memorial?): NoteEdit {
    val zone = java.time.ZoneId.systemDefault()
    val saved = LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(savedAt), zone)
    return NoteEdit(
        id = id,
        startedAt = LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(startedAt), zone),
        savedAt = saved,
        content = content,
        ruleLabel = memorial?.let {
            "改于 ${(saved.year - it.startYear).coerceAtLeast(0)} 周年"
        },
    )
}
