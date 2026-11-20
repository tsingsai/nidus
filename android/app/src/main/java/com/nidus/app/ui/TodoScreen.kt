package com.nidus.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.widget.Toast
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nidus.app.data.TodoRepository
import com.nidus.app.ui.model.Todo
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import java.time.LocalDateTime

/**
 * 待办页。从日视图**向左滑**进来,向右滑退出。
 *
 * 列表用的气泡和记事气泡是同一套外观;圆环里可用的是 复制 / 编辑 / 删除。
 */
@Composable
fun TodoScreen(
    onExit: () -> Unit,
    onOpenNote: (String) -> Unit,
) {
    val context = LocalContext.current
    val repository = remember { TodoRepository(context) }
    val todos by remember { repository.observeAll() }.collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()

    // 滑入 / 滑出。验证在切换页面之前就做完了(见 DayScreen 的 openTodo),
    // 所以动画开始时人已经验过了,不会再被系统弹窗打断。
    val screenWidth = LocalConfiguration.current.screenWidthDp.dp
    var shown by remember { mutableStateOf(false) }
    val offsetX by animateDpAsState(
        targetValue = if (shown) 0.dp else screenWidth,
        animationSpec = tween(durationMillis = 340),
        label = "todo-slide",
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

    // 待办默认**正面**(看得到要做什么)。所以记的是"哪些翻到了背面"。
    val backIds = remember { mutableStateOf<Set<String>>(emptySet()) }

    // 圆环
    var ringTodoId by remember { mutableStateOf<String?>(null) }
    var ringCenter by remember { mutableStateOf(Offset.Zero) }
    var ringSector by remember { mutableStateOf<RingSector?>(null) }
    var ringUpgraded by remember { mutableStateOf(false) }
    val density = LocalDensity.current
    val innerPx = with(density) { RingSize.innerRadius.toPx() }
    val outerPx = with(density) { RingSize.outerRadius.toPx() }
    val clipboard = remember { context.getSystemService(ClipboardManager::class.java) }
    val vibrator = remember { context.getSystemService(Vibrator::class.java) }

    // 新建 / 编辑的卡片
    var sheetTodo by remember { mutableStateOf<Todo?>(null) }
    var creating by remember { mutableStateOf(false) }
    var purgeTarget by remember { mutableStateOf<Todo?>(null) }
    // 打开编辑卡片的那一刻,用来算这一版改了多少秒
    var editStartedAt by remember { mutableStateOf(LocalDateTime.now()) }
    // 长按背面看修改记录
    var historyTodoId by remember { mutableStateOf<String?>(null) }
    val historyVersions by remember(historyTodoId) {
        val id = historyTodoId
        if (id == null) flowOf(emptyList()) else repository.observeVersions(id)
    }.collectAsState(initial = emptyList())
    var sheetTopPx by remember { mutableStateOf(0f) }
    // 分组粒度。默认「时」= 不分段;选「无」之外的档位时,没日期的统一放最后一段
    var group by remember { mutableStateOf(TimeGroup.HOUR) }
    val listState = remember(group) { LazyListState() }

    val sections: List<Pair<String?, List<Todo>>> = remember(todos, group) {
        val withDue = todos.filter { it.due != null }
        val noDue = todos.filter { it.due == null }
        val head = when (group) {
            TimeGroup.HOUR -> listOf(null to withDue)
            else -> withDue
                .groupBy { group.keyOf(it.due!!) }
                .map { (_, list) -> group.headerOf(list.first().due!!) to list }
        }
        if (noDue.isEmpty()) head else head + (("无日期") to noDue)
    }

    // 在左 / 右扇区停住 500ms → 震动 → 标签升级(复制→导出、编辑→删除)。
    // 记事的圆环有这段,待办页原来漏了,所以停住永远变不成「删除」。
    LaunchedEffect(ringSector, ringTodoId) {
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
        ringTodoId = null
        ringSector = null
        ringUpgraded = false
    }

    fun flipAll() {
        // 全部都在正面时 → 全部翻到背面;否则 → 全部翻回正面
        backIds.value = if (backIds.value.isEmpty()) {
            todos.map { it.id }.toSet()
        } else {
            emptySet()
        }
    }

    fun commitRing() {
        val id = ringTodoId
        val sector = ringSector
        val upgraded = ringUpgraded
        closeRing()
        if (id == null || sector == null) return
        val target = todos.firstOrNull { it.id == id } ?: return
        when (sector) {
            RingSector.LEFT -> if (!upgraded) {
                clipboard?.setPrimaryClip(ClipData.newPlainText("nidus", target.text))
            }
            RingSector.RIGHT -> if (upgraded) {
                // 待办不进回收站,删了就没了 —— 所以要一次确认
                purgeTarget = target
            } else {
                // 记下"打开卡片"的时刻,保存时用它算这一版改了多少秒
                editStartedAt = LocalDateTime.now()
                sheetTodo = target
            }
            RingSector.DOWN -> {
                // 待办上这一格是"勾掉 / 取消勾掉",不是"派生新待办"
                scope.launch {
                    repository.setDone(id, !target.done)
                    Toast.makeText(
                        context,
                        if (target.done) "已取消完成" else "已完成",
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            }
            RingSector.UP -> Unit
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .offset(x = offsetX)
            // 向右滑退出 —— 和向左滑进来的方向对称。
            // 卡片开着时不响应:正在填东西,不该被一次滑动带出去。
            .pointerInput(creating, sheetTodo) {
                if (creating || sheetTodo != null) return@pointerInput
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
                    text = "待办",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.align(Alignment.CenterStart),
                )
                TimeGroupSelector(
                    selected = group,
                    onSelect = { group = it },
                    modifier = Modifier.align(Alignment.Center),
                )
            }
            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant,
                modifier = Modifier.onGloballyPositioned { coordinates ->
                    sheetTopPx = coordinates.positionInRoot().y + coordinates.size.height
                },
            )

            if (todos.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "还没有待办",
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
                        items(items = section.second, key = { it.id }) { todo ->
                        TodoBubble(
                            todo = todo,
                            flipped = !backIds.value.contains(todo.id),
                            highlighted = ringTodoId == todo.id,
                            dimmed = ringTodoId != null && ringTodoId != todo.id,
                            onToggleFlip = {
                                if (ringTodoId == null) {
                                    backIds.value =
                                        if (backIds.value.contains(todo.id)) {
                                            backIds.value - todo.id
                                        } else {
                                            backIds.value + todo.id
                                        }
                                } else {
                                    closeRing()
                                }
                            },
                            onLongPressBack = {
                                if (ringTodoId == null) historyTodoId = todo.id
                            },
                            onRingStart = { position ->
                                ringTodoId = todo.id
                                ringCenter = position
                                ringSector = null
                                ringUpgraded = false
                            },
                            onRingMove = { position ->
                                if (ringTodoId == todo.id) {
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
            dimmed = ringTodoId != null,
            onClick = { if (ringTodoId == null) close() },
            modifier = Modifier
                .align(Alignment.BottomStart)
                .navigationBarsPadding()
                .padding(16.dp),
        )

        BottomCircleButton(
            text = "+",
            fontSize = 26.sp,
            dimmed = ringTodoId != null,
            onClick = { if (ringTodoId == null) creating = true },
            onLongPress = {
                vibrator?.vibrate(VibrationEffect.createOneShot(80, 255))
                flipAll()
            },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(16.dp),
        )

        if (ringTodoId != null) {
            NoteRingMenu(
                center = ringCenter,
                selected = ringSector,
                upgraded = ringUpgraded,
                enabled = RingEnabled(
                    copy = true,
                    export = false,
                    edit = true,
                    delete = true,
                    // 「已完成」整套逻辑还没定,先灰着
                    todo = false,
                ),
            )
        }

        // 修改记录:和记事同一个弹窗,只是不显示"用时"
        if (historyTodoId != null) {
            NoteEditHistoryDialog(
                edits = historyVersions,
                onDismiss = { historyTodoId = null },
            )
        }

        // 删除确认:待办不进回收站,删掉就找不回来了
        purgeTarget?.let { target ->
            AlertDialog(
                onDismissRequest = { purgeTarget = null },
                title = { Text("删除这条待办？") },
                text = {
                    Text("待办不进回收站,删掉就没了。")
                },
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
                    ) {
                        Text("删除", color = MaterialTheme.colorScheme.error)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { purgeTarget = null }) { Text("取消") }
                },
            )
        }

        // 新建
        if (creating) {
            TodoSheet(
                title = "新建待办",
                initialText = "",
                initialDue = null,
                topInsetPx = sheetTopPx,
                onDismiss = { creating = false },
                onConfirm = { text, due ->
                    creating = false
                    if (text.isNotBlank()) {
                        scope.launch { repository.create(text, due, null) }
                    }
                },
            )
        }

        // 编辑
        sheetTodo?.let { editing ->
            TodoSheet(
                title = "编辑待办",
                initialText = editing.text,
                initialDue = editing.due,
                topInsetPx = sheetTopPx,
                isEdit = true,
                onDismiss = { sheetTodo = null },
                onConfirm = { text, due ->
                    val id = editing.id
                    sheetTodo = null
                    if (text.isNotBlank()) {
                        scope.launch { repository.update(id, text, due, editStartedAt) }
                    }
                },
            )
        }
    }
}
