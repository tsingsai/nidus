@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.nidus.app.ui.todo

import android.content.ClipData
import android.content.ClipboardManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.widget.Toast
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyListState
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
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import java.time.LocalDateTime
import com.nidus.app.ui.common.BottomCircleButton
import com.nidus.app.ui.day.DayScreen
import com.nidus.app.ui.note.NoteEditHistoryDialog
import com.nidus.app.ui.common.NoteRingMenu
import com.nidus.app.ui.common.PageMetrics
import com.nidus.app.ui.common.TimeGroup
import com.nidus.app.ui.common.TimeGroupSelector
import com.nidus.app.ui.common.headerOf
import com.nidus.app.ui.common.nextAllFaces
import com.nidus.app.ui.common.RingEnabled
import com.nidus.app.ui.common.RingSector
import com.nidus.app.ui.common.RingSize
import com.nidus.app.ui.model.Todo
import com.nidus.app.data.todo.TodoRepository
import com.nidus.app.ui.common.sectorAt

/** 三段标题。定成常量,免得这里找"未到期"、那里写成别的字。 */
private const val SECTION_OVERDUE = "已逾期"
private const val SECTION_UPCOMING = "未到期"
private const val SECTION_NO_DUE = "无日期"

/**
 * 待办页。从日视图**向左滑**进来,向右滑退出。
 *
 * 列表用的气泡和记事气泡是同一套外观;圆环里可用的是 复制 / 编辑 / 删除。
 */
@Composable
fun TodoScreen(
    onExit: () -> Unit,
    onOpenNote: (String) -> Unit,
    /** 参数是当前在不在归档态 —— 归档和待办要搜不同的范围 */
    onOpenSearch: (archived: Boolean) -> Unit,
    /** 归档态由外面持有 —— 从搜索回来要还在归档页 */
    archiving: Boolean,
    onArchivingChange: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    val repository = remember { TodoRepository(context) }
    val todos by remember { repository.observeAll() }.collectAsState(initial = emptyList())
    val archived by remember { repository.observeArchived() }.collectAsState(initial = emptyList())
    // 归档态:列表只显示归档的,默认背面;再点一下回到正常列表
    var confirmArchive by remember { mutableStateOf(false) }
    var archivableCount by remember { mutableStateOf(0) }
    // 归档列表按**归档时间**分段,不是按到期时间 —— 归档是往回看,不是待办
    var archiveGroup by remember { mutableStateOf(TimeGroup.MONTH) }
    val visibleTodos = if (archiving) archived else todos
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

    // 默认面:未完成 → 正面,已完成 → 背面。
    // 这里只记"被手动翻过的那些",没记的按完成状态走。
    // true = 正面。
    val faceOverrides = remember { mutableStateOf<Map<String, Boolean>>(emptyMap()) }
    // 长按 + 的三段:0 默认、1 全正面、2 全背面
    var flipStage by remember { mutableStateOf(0) }

    // 每天零点之后第一次进待办页:把已完成的自动归档
    LaunchedEffect(Unit) {
        repository.autoArchiveIfNewDay()
    }

    // 每次进出归档都把"翻过面"的记录清掉 —— 进去永远从默认面(背面)开始,
    // 不会接着上次翻到一半的样子
    LaunchedEffect(archiving) {
        faceOverrides.value = emptyMap()
        flipStage = 0
    }

    fun faceOf(todo: Todo): Boolean =
        faceOverrides.value[todo.id] ?: (if (archiving) false else !todo.done)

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

    /** 新建待办时没点确定就退出的内容,下次新建可以恢复。 */
    var todoDraft by remember { mutableStateOf<TodoDraft?>(null) }

    /** 哪些待办的正文是展开的。 */
    val expandedIds = remember { mutableStateOf<Set<String>>(emptySet()) }
    var creating by remember { mutableStateOf(false) }
    var purgeTarget by remember { mutableStateOf<Todo?>(null) }
    // 勾掉 / 取消勾掉前的确认
    var doneTarget by remember { mutableStateOf<Todo?>(null) }
    // 打开编辑卡片的那一刻,用来算这一版改了多少秒
    var editStartedAt by remember { mutableStateOf(LocalDateTime.now()) }
    // 长按背面看修改记录
    var historyTodoId by remember { mutableStateOf<String?>(null) }
    val historyVersions by remember(historyTodoId) {
        val id = historyTodoId
        if (id == null) flowOf(emptyList()) else repository.observeVersions(id)
    }.collectAsState(initial = emptyList())
    var sheetTopPx by remember { mutableStateOf(0f) }

    // 时间轴要跟得上"现在" —— 一条待办跨过到期时刻,就该从「未到期」挪到「已逾期」。
    // **每秒算一次**,能看到它自己跳过去的那一下。
    val now by produceState(initialValue = LocalDateTime.now()) {
        while (true) {
            delay(1_000)
            value = LocalDateTime.now()
        }
    }

    // 正在被"从箱子里取出来看"的那一条:圆环开在它身上、或者正在编辑它、看它的记录。
    val pinnedId: String? = ringTodoId ?: sheetTodo?.id ?: historyTodoId
    // 取出来的那一刻,时间对它冻住 —— 别的照常走
    var pinnedAt by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(pinnedId) {
        if (pinnedId != null) pinnedAt = LocalDateTime.now()
    }

    /**
     * 三段,拼起来是一条连续的时间轴:
     *
     *   已逾期(过去,从旧到新) → 未到期(未来,从近到远) → 无日期
     *
     * **已完成的不单独拎出去** —— 它留在原位,靠正反面区分。
     *
     * **正在操作的那一条用取出时的时间判定**,所以它在手里不会跳段;
     * 列表里其他条目继续按真实时间走。
     */
    val sections: List<Pair<String, List<Todo>>> = remember(visibleTodos, now, pinnedId, pinnedAt, archiving, archiveGroup) {
        fun reference(todo: Todo): LocalDateTime =
            if (todo.id == pinnedId) pinnedAt else now

        val overdue = visibleTodos.filter { it.due != null && it.due.isBefore(reference(it)) }
        val upcoming = visibleTodos.filter { it.due != null && !it.due.isBefore(reference(it)) }
        val noDue = visibleTodos.filter { it.due == null }
        if (archiving) {
            // 归档:按归档时间由近到远,分段单位由顶上的「年/月/日/时」决定
            return@remember visibleTodos
                .filter { it.archivedAt != null }
                .sortedByDescending { it.archivedAt }
                .groupBy { archiveGroup.headerOf(it.archivedAt!!) ?: "" }
                .toSortedMap(compareByDescending { it })
                .map { (header, items) -> header to items }
        }
        buildList {
            // 排版顺序就是时间轴:过去 → 未来 → 没有时间。
            if (overdue.isNotEmpty()) add(SECTION_OVERDUE to overdue)
            if (upcoming.isNotEmpty()) add(SECTION_UPCOMING to upcoming)
            if (noDue.isNotEmpty()) add(SECTION_NO_DUE to noDue)
        }
    }

    /**
     * 一进来落在哪一段。
     *
     * **段序永远是时间轴**(已逾期 → 未到期 → 无日期),但落点按"最该看的那一段"挑:
     *
     *   有未到期   → 落在未到期
     *   没有未到期 → 落在无日期
     *   都没有     → 落在已逾期
     *
     * 所以一条待办都没有日期时,打开就是无日期打头,不会先看到一堆逾期。
     * 归档态不关心这些,从头开始。
     */
    val startIndex = remember(archiving, sections) {
        if (archiving) {
            0
        } else {
            // 挑"最该看的"那一段:未到期 > 无日期 > 已逾期
            val target = listOf(SECTION_UPCOMING, SECTION_NO_DUE, SECTION_OVERDUE)
                .firstOrNull { want -> sections.any { it.first == want } }
            var index = 0
            var hit = 0
            for ((header, items) in sections) {
                if (header == target) {
                    hit = index
                    break
                }
                index += 1 + items.size // 一段标题 + 这一段的条目
            }
            hit
        }
    }

    // 列表状态在**数据到位那一刻**才建,直接把起始位置给进去 ——
    // 不再"先画出来再滚过去",所以看不到上面那截已逾期。
    //
    // 键里带 sections.isNotEmpty():第一次是空,数据到了会重建一次并落对位置;
    // 之后再变(新建、勾掉)不会再重建,不会抢用户的位置。
    val hasSections = sections.isNotEmpty()
    val listState = remember(archiving, hasSections) {
        LazyListState(firstVisibleItemIndex = if (archiving) 0 else startIndex)
    }

    fun cycleFaces() {
        // 翻面前先把展开的收起 —— 否则背面会跟着变高
        expandedIds.value = emptySet()
        faceOverrides.value = nextAllFaces(
            current = faceOverrides.value,
            ids = visibleTodos.map { it.id },
            defaultFace = { id -> visibleTodos.firstOrNull { it.id == id }?.let { !it.done } ?: true },
            // 归档态默认是背面 -> 第一下翻到正面;待办态默认多为正面 -> 第一下翻到背面
            flippedFace = archiving,
        )
    }


    // 数据到位那一刻再对齐一次,偏移归零 ——
    // 只建状态的话,列表可能落在某条气泡的中间(露出半截时间行)
    LaunchedEffect(archiving, hasSections) {
        if (hasSections) listState.scrollToItem(if (archiving) 0 else startIndex)
    }

    // 翻面会改变气泡高度,列表跟着重排 —— 顶部可能因此露出上面的「已逾期」。
    // 所以每次翻完把顶部锚回「未到期」那一行:想看逾期只能自己往下拖。

    // 停在「复制」够久 → 升级成「导出」。删除已经是一级动作,不用停了
    LaunchedEffect(ringSector, ringTodoId) {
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
        ringTodoId = null
        ringSector = null
        ringUpgraded = false
    }

    fun commitRing() {
        val id = ringTodoId
        val sector = ringSector
        val upgraded = ringUpgraded
        closeRing()
        if (id == null || sector == null) return
        val target = todos.firstOrNull { it.id == id } ?: return
        when (sector) {
            RingSector.COPY -> if (!upgraded) {
                clipboard?.setPrimaryClip(ClipData.newPlainText("nidus", target.text))
            }
            RingSector.EDIT -> {
                // 记下"打开卡片"的时刻,保存时用它算这一版改了多少秒
                editStartedAt = LocalDateTime.now()
                sheetTodo = target
            }
            RingSector.DELETE -> {
                // 待办也是进回收站,不是真删
                purgeTarget = target
            }
            RingSector.TODO -> doneTarget = target
            RingSector.COUNTDOWN -> Unit
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            // 现在它是盖在日视图上的一层,自己要有底色,否则缝隙会透出下面的内容
            .background(MaterialTheme.colorScheme.background)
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
                    .heightIn(min = PageMetrics.HeaderMin)
                    .padding(horizontal = PageMetrics.HeaderH, vertical = PageMetrics.HeaderV),
            ) {
                Text(
                    text = if (archiving) "归档" else "待办",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.align(Alignment.CenterStart),
                )
                if (archiving) {
                    TimeGroupSelector(
                        selected = archiveGroup,
                        onSelect = { archiveGroup = it },
                        modifier = Modifier.align(Alignment.Center),
                    )
                }
                // 和回收站的「清空」同一种小方块。
                // 点 = 归档已完成的;长按 = 看归档记录(常用手法,同时把功能藏起来)
                Text(
                    text = if (archiving) "返回" else "归档",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .clip(RoundedCornerShape(6.dp))
                        .combinedClickable(
                            onClick = {
                                if (archiving) {
                                    onArchivingChange(false)
                                } else {
                                    scope.launch {
                                        archivableCount = repository.archivableCount()
                                        if (archivableCount > 0) confirmArchive = true
                                    }
                                }
                            },
                            onLongClick = {
                                // 和长按「今」同一个手感:先震一下再翻
                                vibrator?.vibrate(VibrationEffect.createOneShot(80, 255))
                                onArchivingChange(!archiving)
                            },
                        )
                        .padding(horizontal = 10.dp, vertical = 4.dp),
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
                            start = PageMetrics.ListH,
                            top = PageMetrics.ListTop,
                            end = PageMetrics.ListH,
                            bottom = PageMetrics.ListBottom,
                        ),
                    verticalArrangement = Arrangement.spacedBy(PageMetrics.ItemGap),
                ) {
                    sections.forEach { section ->
                        val header = section.first
                        // 「时」这一档不分段,header 是空的 —— 不占那一行,否则顶部空一条
                        if (header.isNotEmpty()) {
                            item(key = "header-$header") {
                                Text(
                                    text = header,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    // 靠左 —— 和纪念碑谷一样,居中会干扰气泡里的内容
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 8.dp),
                                )
                            }
                        }
                        items(items = section.second, key = { it.id }) { todo ->
                        TodoBubble(
                            todo = todo,
                            flipped = faceOf(todo),
                            highlighted = ringTodoId == todo.id,
                            dimmed = ringTodoId != null && ringTodoId != todo.id,
                            expanded = expandedIds.value.contains(todo.id),
                            onToggleExpand = {
                                expandedIds.value = if (expandedIds.value.contains(todo.id)) {
                                    expandedIds.value - todo.id
                                } else {
                                    expandedIds.value + todo.id
                                }
                            },
                            onToggleFlip = {
                                if (ringTodoId == null) {
                                    // 展开状态下翻面会把它撑长,先收起这一条
                                    expandedIds.value = expandedIds.value - todo.id
                                    faceOverrides.value =
                                        faceOverrides.value + (todo.id to !faceOf(todo))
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

        BottomCircleButton(
            text = "退出",
            fontSize = 14.sp,
            dimmed = ringTodoId != null,
            onClick = { if (ringTodoId == null) close() },
            searchable = true,
            searchHint = if (archiving) "归档搜索" else "待办搜索",
            onOpenSearch = { if (ringTodoId == null) onOpenSearch(archiving) },
            vibrate = {
                vibrator?.vibrate(VibrationEffect.createOneShot(40, 255))
            },
            modifier = Modifier
                .align(Alignment.BottomStart)
                .navigationBarsPadding()
                .padding(16.dp),
        )

        BottomCircleButton(
            text = if (archiving) "今" else "+",
            // 「+」要大,「今」用正常字号 —— 同一个按钮,两种字符的视觉重量不一样
            fontSize = if (archiving) 18.sp else 26.sp,
            dimmed = ringTodoId != null,
            onClick = {
                if (ringTodoId == null) {
                    // 归档是只读的,不能新建 —— 这个位置换成「今」,点它回到正常列表
                    if (archiving) close() else creating = true
                }
            },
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

        if (ringTodoId != null) {
            val ringTodoDone = todos.firstOrNull { it.id == ringTodoId }?.done == true
            NoteRingMenu(
                center = ringCenter,
                selected = ringSector,
                upgraded = ringUpgraded,
                enabled = RingEnabled(
                    copy = true,
                    export = false,
                    edit = true,
                    delete = true,
                    todo = true,
                    // 这一格在待办上写「已完成 / 取消完成」,不是「待办」
                    todoLabel = if (ringTodoDone) "取消完成" else "已完成",
                ),
            )
        }

        // 修改记录:和记事同一个弹窗,只是不显示"用时"
        if (historyTodoId != null) {
            NoteEditHistoryDialog(
                edits = historyVersions,
                onDismiss = { historyTodoId = null },
                // 气泡上的时间信息太多,这里补一句"这条的到期是什么",省得靠回忆
                subtitle = visibleTodos.firstOrNull { it.id == historyTodoId }?.let { todo ->
                    todo.due?.let { due ->
                        "到期 " + due.format(
                            java.time.format.DateTimeFormatter.ofPattern("yyyy年MM月dd日 HH:mm:ss")
                        )
                    } ?: "没有到期时间"
                },
            )
        }

        // 勾掉 / 取消勾掉前先确认:会记一版
        doneTarget?.let { target ->
            val markingDone = !target.done
            AlertDialog(
                onDismissRequest = { doneTarget = null },
                title = { Text(if (markingDone) "标记为已完成？" else "取消完成？") },
                text = { Text("会像编辑一样记录一版。") },
                confirmButton = {
                    TextButton(
                        onClick = {
                            doneTarget = null
                            scope.launch {
                                repository.setDone(target.id, markingDone)
                                Toast.makeText(
                                    context,
                                    if (markingDone) "已完成" else "已取消完成",
                                    Toast.LENGTH_SHORT,
                                ).show()
                            }
                        },
                    ) { Text("确定") }
                },
                dismissButton = {
                    TextButton(onClick = { doneTarget = null }) { Text("取消") }
                },
            )
        }

        // 删除确认:待办不进回收站,删掉就找不回来了
        if (confirmArchive) {
        AlertDialog(
            onDismissRequest = { confirmArchive = false },
            title = { Text("归档已完成的待办？") },
            text = { Text("会把 $archivableCount 条已完成的移出列表，之后可以在归档里查到。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmArchive = false
                        scope.launch { repository.archiveDone() }
                    },
                ) { Text("归档") }
            },
            dismissButton = {
                TextButton(onClick = { confirmArchive = false }) { Text("取消") }
            },
        )
    }

    purgeTarget?.let { target ->
            AlertDialog(
                onDismissRequest = { purgeTarget = null },
                title = { Text("删除这条待办？") },
                text = {
                    Text("它会移入回收站，之后还能恢复。")
                },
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
                draft = todoDraft,
                onSaveDraft = { todoDraft = it },
                onDismiss = { creating = false },
                onConfirm = { text, due ->
                    creating = false
                    todoDraft = null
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
