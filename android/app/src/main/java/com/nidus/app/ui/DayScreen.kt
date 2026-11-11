package com.nidus.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nidus.app.data.NoteRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

private val WEEKDAY_CN: Map<DayOfWeek, String> = mapOf(
    DayOfWeek.MONDAY to "周一",
    DayOfWeek.TUESDAY to "周二",
    DayOfWeek.WEDNESDAY to "周三",
    DayOfWeek.THURSDAY to "周四",
    DayOfWeek.FRIDAY to "周五",
    DayOfWeek.SATURDAY to "周六",
    DayOfWeek.SUNDAY to "周日",
)

/**
 * 某一天的视图。
 *
 * [date] 由宿主决定:
 *   等于今天  —— 可写,右下角是 `+`
 *   不是今天  —— 只读,右下角是 `今`;气泡直接显示正面
 *
 * [flipResetSignal] 每次变化时,所有气泡回到背面(只对今天有效)。
 */
@Composable
fun DayScreen(
    date: LocalDate,
    flipResetSignal: Int,
    onLongPressDate: () -> Unit,
    onJumpToToday: () -> Unit,
) {
    val isToday = date == LocalDate.now()

    val context = LocalContext.current
    val repository = remember { NoteRepository(context) }
    // 换日期就换数据源;remember(date) 保证不会每次重组都重新订阅
    val notesFlow = remember(date) { repository.observeDay(date) }
    val notes by notesFlow.collectAsState(initial = emptyList())

    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val listState = rememberLazyListState()

    val flippedIds = remember(flipResetSignal) { mutableStateOf<Set<String>>(emptySet()) }
    var editing by remember { mutableStateOf(false) }
    var draftText by remember { mutableStateOf("") }

    /** 当前草稿**开始写**的时刻。点 "+" 时记下,之后不再变。 */
    var draftStartedAt by remember { mutableStateOf(LocalDateTime.now()) }

    // ---- 圆环菜单的状态 ----
    var ringNoteId by remember { mutableStateOf<String?>(null) }
    var ringCenter by remember { mutableStateOf(Offset.Zero) }
    var ringSector by remember { mutableStateOf<RingSector?>(null) }
    var exportUpgraded by remember { mutableStateOf(false) }

    val density = LocalDensity.current
    val innerPx = with(density) { RingSize.innerRadius.toPx() }
    val outerPx = with(density) { RingSize.outerRadius.toPx() }

    val vibrator = remember { context.getSystemService(Vibrator::class.java) }
    val clipboard = remember { context.getSystemService(ClipboardManager::class.java) }

    /** 把 "某时刻" 转成数据库用的毫秒时间戳。 */
    fun LocalDateTime.toMillis(): Long =
        atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    /** 结算一条记事:内容非空就写库。空草稿什么也不留。 */
    fun saveDraft(content: String, startedAt: LocalDateTime) {
        if (content.isEmpty()) return
        scope.launch {
            val id = repository.add(content, startedAt.toMillis())
            flippedIds.value = flippedIds.value + id
        }
    }

    /** 结束当前草稿(「完成」和「返回」走这里):编辑器会被销毁。 */
    fun finishDraft(clearFocus: Boolean) {
        if (!editing) return
        val text = draftText.trim()
        val startedAt = draftStartedAt
        editing = false
        draftText = ""
        saveDraft(text, startedAt)
        if (clearFocus) {
            focusManager.clearFocus()
        }
    }

    /**
     * 点 "+" 的处理。编辑器不销毁、只换内容,避免同一格的时间原地跳变。
     * 有内容时先等落库完成,再清空——否则旧记事会晚一步才出现在上方。
     */
    fun startNewDraft() {
        if (ringNoteId != null) return
        if (!editing) {
            draftStartedAt = LocalDateTime.now()
            editing = true
            return
        }
        val text = draftText.trim()
        val startedAt = draftStartedAt
        if (text.isEmpty()) {
            draftStartedAt = LocalDateTime.now()
            return
        }
        scope.launch {
            val id = repository.add(text, startedAt.toMillis())
            flippedIds.value = flippedIds.value + id
            draftText = ""
            draftStartedAt = LocalDateTime.now()
        }
    }

    /**
     * 长按 `+` / `今`:当前这一天所有气泡统一翻一次面。
     *
     * 判断依据是**当前状态**,不是"第几次":
     *   只要有一条是正面 → 全部压回背面
     *   全部是背面     → 全部翻开
     */
    fun flipAll() {
        flippedIds.value = if (flippedIds.value.isEmpty()) {
            notes.map { it.id }.toSet()
        } else {
            emptySet()
        }
    }

    fun closeRing() {
        ringNoteId = null
        ringSector = null
        exportUpgraded = false
    }

    /** 松手:按选中的扇区执行动作。 */
    fun commitRing() {
        val noteId = ringNoteId
        val sector = ringSector
        val upgraded = exportUpgraded
        closeRing()
        if (noteId == null || sector == null) return
        val target = notes.firstOrNull { it.id == noteId } ?: return
        when (sector) {
            RingSector.RIGHT -> scope.launch { repository.delete(noteId) }
            RingSector.LEFT -> if (upgraded) {
                // 导出界面还没做
            } else {
                clipboard?.setPrimaryClip(ClipData.newPlainText("nidus", target.content))
            }
            // 待办、倒计时还没做
            RingSector.UP, RingSector.DOWN -> Unit
        }
    }

    // 编辑中按返回:保存并结束
    BackHandler(enabled = editing) { finishDraft(true) }

    // 停在「复制」上够久 → 升级为「导出」
    LaunchedEffect(ringSector, ringNoteId) {
        if (ringNoteId != null && ringSector == RingSector.LEFT) {
            delay(500)
            exportUpgraded = true
            vibrator?.vibrate(
                VibrationEffect.createOneShot(80, 255)
            )
        }
    }

    // 开始编辑 / 新记事落库后,把编辑器滚到可见位置
    LaunchedEffect(editing, notes.size) {
        if (editing) {
            delay(300)
            listState.animateScrollToItem(notes.size)
        }
    }

    Box(Modifier.fillMaxSize()) {
        Scaffold(
            floatingActionButton = {
                // 不用 FloatingActionButton,是因为它自带点击、不方便再挂长按
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .shadow(6.dp, CircleShape)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer)
                        .alpha(if (ringNoteId != null) 0.32f else 1f)
                        .pointerInput(isToday) {
                            detectTapGestures(
                                onTap = {
                                    if (ringNoteId == null) {
                                        if (isToday) startNewDraft() else onJumpToToday()
                                    }
                                },
                                // 长按:先震动,再把这一天的气泡统一翻一次面
                                onLongPress = {
                                    vibrator?.vibrate(
                                        VibrationEffect.createOneShot(80, 255)
                                    )
                                    flipAll()
                                },
                            )
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (isToday) "+" else "今",
                        fontSize = if (isToday) 26.sp else 16.sp,
                    )
                }
            },
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                DayHeader(
                    date = date,
                    // 长按到阈值先震一下,表示按对了位置(与规格 §5.7 一致)
                    onLongPress = {
                        // 圆环开着时不响应日期长按,避免两个操作同时生效
                        if (ringNoteId == null) {
                            vibrator?.vibrate(
                                VibrationEffect.createOneShot(80, 255)
                            )
                            onLongPressDate()
                        }
                    },
                )
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .imePadding(),
                    contentPadding = PaddingValues(
                        start = 20.dp,
                        top = 10.dp,
                        end = 20.dp,
                        bottom = 96.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(items = notes, key = { it.id }) { note ->
                        NoteBubble(
                            note = note,
                            // 默认背面;点过或长按批量翻过的才是正面
                            flipped = flippedIds.value.contains(note.id),
                            highlighted = ringNoteId == note.id,
                            dimmed = ringNoteId != null && ringNoteId != note.id,
                            onToggle = {
                                if (ringNoteId == null) {
                                    flippedIds.value =
                                        if (flippedIds.value.contains(note.id)) {
                                            flippedIds.value - note.id
                                        } else {
                                            flippedIds.value + note.id
                                        }
                                } else {
                                    closeRing()
                                }
                            },
                            onRingStart = { position ->
                                // 编辑途中也允许开圆环(复制很有用)
                                if (isToday) {
                                    ringNoteId = note.id
                                    ringCenter = position
                                    ringSector = null
                                    exportUpgraded = false
                                }
                            },
                            onRingMove = { position ->
                                if (ringNoteId == note.id) {
                                    val next = sectorAt(position, ringCenter, innerPx, outerPx)
                                    if (next != ringSector) {
                                        ringSector = next
                                        if (next != RingSector.LEFT) {
                                            exportUpgraded = false
                                        }
                                    }
                                }
                            },
                            onRingEnd = { commitRing() },
                            onRingCancel = { closeRing() },
                        )
                    }
                    if (isToday && editing) {
                        // key 固定:编辑器始终是同一个,不会因 "+" 而重建
                        item(key = "__editor__") {
                            NewNoteEditor(
                                text = draftText,
                                startedAt = draftStartedAt,
                                onTextChange = { draftText = it },
                                onCommit = { finishDraft(true) },
                            )
                        }
                    }
                }
            }
        }

        // 圆环画在最上层
        if (ringNoteId != null) {
            NoteRingMenu(
                center = ringCenter,
                selected = ringSector,
                exportUpgraded = exportUpgraded,
            )
        }
    }
}

@Composable
private fun DayHeader(date: LocalDate, onLongPress: () -> Unit) {
    // 手势块只建一次;用 rememberUpdatedState 保证回调里读到的是最新那份
    val currentOnLongPress by rememberUpdatedState(onLongPress)

    val label = buildString {
        // 不是今年,才显示年份,避免"11月5日"歧义
        if (date.year != LocalDate.now().year) {
            append(date.year)
            append("年")
        }
        append(date.monthValue)
        append("月")
        append(date.dayOfMonth)
        append("日 ")
        append(WEEKDAY_CN[date.dayOfWeek] ?: "")
    }

    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.pointerInput(Unit) {
                    detectTapGestures(onLongPress = { currentOnLongPress() })
                },
            )
            Spacer(Modifier.weight(1f))
            Text(
                text = "···",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}
