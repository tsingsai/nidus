package com.nidus.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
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
 *   不是今天  —— 只读,右下角是 `今`;气泡直接显示正面(此时用户已通过验证,不再需要翻盖)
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

    /**
     * 当前草稿**开始写**的时刻。点 "+" 时记下,之后不再变。
     * 它才是这条记事的"创建时间";点「完成」那一刻是"保存时间"。
     */
    var draftStartedAt by remember { mutableStateOf(LocalDateTime.now()) }

    /** 把 "某时刻" 转成数据库用的毫秒时间戳。 */
    fun LocalDateTime.toMillis(): Long =
        atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    /**
     * 结算一条记事:内容非空就写库,返回它的 id(界面用它保持正面)。
     * 空草稿什么也不留。
     */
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
     * 点 "+" 的处理。
     *
     * **关键:编辑器不销毁、不重建。** 只是清空内容、换成新的开始时间。
     * 原因:如果在这里销毁重建,同一格会先显示新时间、随后旧记事才从数据库异步插到上方,
     * 看起来就是"这一行的时间在闪"。原地更新就不会有这一下。
     */
    fun startNewDraft() {
        if (!editing) {
            draftStartedAt = LocalDateTime.now()
            editing = true
            return
        }

        val text = draftText.trim()
        val startedAt = draftStartedAt

        if (text.isEmpty()) {
            // 空草稿没有要落库的东西,直接换一个新的起点
            draftStartedAt = LocalDateTime.now()
            return
        }

        // 有内容:先写库,等这条记事真的出现在列表里,再清空编辑器、换时间。
        // 如果先清空,编辑器会立刻变成新时间,而旧记事要几十毫秒后才从数据库插到上方,
        // 看起来就是"这一行的时间原地闪了一下"。
        scope.launch {
            val id = repository.add(text, startedAt.toMillis())
            flippedIds.value = flippedIds.value + id
            draftText = ""
            draftStartedAt = LocalDateTime.now()
        }
    }

    // 编辑中按返回:保存并结束
    BackHandler(enabled = editing) { finishDraft(true) }

    // 开始编辑 / 新记事落库后,把编辑器滚到可见位置
    LaunchedEffect(editing, notes.size) {
        if (editing) {
            delay(300)
            listState.animateScrollToItem(notes.size)
        }
    }

    Scaffold(
        floatingActionButton = {
            if (isToday) {
                FloatingActionButton(onClick = { startNewDraft() }) {
                    Text(text = "+", fontSize = 26.sp)
                }
            } else {
                FloatingActionButton(onClick = onJumpToToday) {
                    Text(text = "今", fontSize = 16.sp)
                }
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            DayHeader(date, onLongPressDate)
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
                        // 历史视图直接显示正面,不翻盖
                        flipped = !isToday || flippedIds.value.contains(note.id),
                        onToggle = {
                            if (isToday) {
                                flippedIds.value = if (flippedIds.value.contains(note.id)) {
                                    flippedIds.value - note.id
                                } else {
                                    flippedIds.value + note.id
                                }
                            }
                        },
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
}

@Composable
private fun DayHeader(date: LocalDate, onLongPress: () -> Unit) {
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
                modifier = Modifier.pointerInput(onLongPress) {
                    // 长按日期:进入上一层级(月视图)。目前还没有指纹验证,后续补。
                    detectTapGestures(onLongPress = { onLongPress() })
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
