package com.nidus.app.ui

import androidx.activity.compose.BackHandler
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nidus.app.data.NoteRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate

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
 * 日视图(今天)。
 *
 * 数据来自 [NoteRepository](落在 SQLite 里),关掉 App 再打开内容还在。
 *
 * [flipResetSignal] 每次变化时,所有气泡回到背面。由宿主在 App 切到后台时递增。
 */
@Composable
fun DayScreen(flipResetSignal: Int) {
    val context = LocalContext.current
    val repository = remember { NoteRepository(context) }
    // 固定住 Flow 实例,避免每次重组都重新订阅数据库
    val notesFlow = remember { repository.observeAll() }
    val notes by notesFlow.collectAsState(initial = emptyList())

    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val listState = rememberLazyListState()

    val flippedIds = remember(flipResetSignal) { mutableStateOf<Set<String>>(emptySet()) }
    var editing by remember { mutableStateOf(false) }
    var draftText by remember { mutableStateOf("") }

    /** 每开一个新草稿 +1。用它做编辑器的 key,让编辑器重建,从而重新获取焦点。 */
    var draftSeq by remember { mutableStateOf(0) }

    /**
     * 结束当前草稿:有内容就落成一条记事,空草稿什么也不留。
     * [clearFocus] 为 false 时不主动清焦点——用于"保存后立刻开新草稿"的场景。
     */
    val finishDraft: (Boolean) -> Unit = { clearFocus ->
        if (editing) {
            val text = draftText.trim()
            editing = false
            draftText = ""
            if (text.isNotEmpty()) {
                scope.launch {
                    val id = repository.add(text)
                    // 刚写的那条保持正面
                    flippedIds.value = flippedIds.value + id
                }
            }
            if (clearFocus) {
                focusManager.clearFocus()
            }
        }
    }

    // 编辑中按返回:保存并结束
    BackHandler(enabled = editing) { finishDraft(true) }

    // 开新草稿后,等键盘弹出、布局变矮,再把编辑器滚到可见位置
    LaunchedEffect(editing, draftSeq) {
        if (editing) {
            delay(300)
            listState.animateScrollToItem(notes.size)
        }
    }

    Scaffold(
        floatingActionButton = {
            FloatingActionButton(
                onClick = {
                    // 正在写的那条先处理掉:有内容就保存,空的直接丢弃
                    finishDraft(false)
                    // 然后开一条新的,并让编辑器重建以重新获取焦点
                    draftText = ""
                    draftSeq += 1
                    editing = true
                },
            ) {
                Text(text = "+", fontSize = 26.sp)
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            DayHeader()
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
                        flipped = flippedIds.value.contains(note.id),
                        onToggle = {
                            flippedIds.value = if (flippedIds.value.contains(note.id)) {
                                flippedIds.value - note.id
                            } else {
                                flippedIds.value + note.id
                            }
                        },
                    )
                }
                if (editing) {
                    item(key = "editor-$draftSeq") {
                        NewNoteEditor(
                            text = draftText,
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
private fun DayHeader() {
    val today: LocalDate = LocalDate.now()
    val label = buildString {
        append(today.monthValue)
        append("月")
        append(today.dayOfMonth)
        append("日 ")
        append(WEEKDAY_CN[today.dayOfWeek] ?: "")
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
