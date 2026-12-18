@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.nidus.app.ui.day

import android.content.ClipData
import android.content.ClipboardManager
import android.net.Uri
import android.os.VibrationEffect
import android.os.Vibrator
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import com.nidus.app.ui.common.BottomCircleButton
import com.nidus.app.MainActivity
import com.nidus.app.data.announce.AnnouncementRepository
import com.nidus.app.ui.announce.AnnouncementSheet
import com.nidus.app.data.memorial.MemorialRepository
import com.nidus.app.ui.memorial.MemorialSheet
import com.nidus.app.ui.note.NewNoteEditor
import com.nidus.app.ui.model.Announcement
import com.nidus.app.ui.model.Note
import com.nidus.app.ui.note.NoteBubble
import com.nidus.app.ui.note.NoteEditHistoryDialog
import com.nidus.app.data.note.NoteRepository
import com.nidus.app.ui.common.NoteRingMenu
import com.nidus.app.ui.common.PageMetrics
import com.nidus.app.ui.lock.PassphraseDialog
import com.nidus.app.ui.common.RingEnabled
import com.nidus.app.ui.common.RingSector
import com.nidus.app.ui.common.RingSize
import com.nidus.app.data.todo.TodoRepository
import com.nidus.app.ui.todo.TodoSheet
import com.nidus.app.ui.common.canUseBiometric
import com.nidus.app.ui.common.promptBiometric
import com.nidus.app.ui.common.sectorAt
import com.nidus.app.ui.common.findFragmentActivity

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
    onOpenTrash: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenTodo: () -> Unit,
    onOpenMemorial: () -> Unit,

    /** 长按「告」-> 打开公告页(覆盖层,由 MainActivity 管)。 */
    onOpenAnnouncements: () -> Unit,
    onRequestExport: (String) -> Unit,
    /** 用户选好、但还没输口令的备份文件;非空时弹口令框。 */
    pendingRestoreFile: Uri?,
    /** 上一次恢复失败的原因;非空时显示在口令框里,窗口不关。 */
    restoreError: String?,
    onPickRestoreFile: () -> Unit,
    onRestoreConfirmed: (Uri, String) -> Unit,
    onRestoreCancelled: () -> Unit,
) {
    val isToday = date == LocalDate.now()

    val context = LocalContext.current

    val repository = remember { NoteRepository(context) }
    // 换日期就换数据源;remember(date) 保证不会每次重组都重新订阅
    val notesFlow = remember(date) { repository.observeDay(date) }
    val notes by notesFlow.collectAsState(initial = emptyList())

    val scope = rememberCoroutineScope()
    // ---- 公告 ----
    val announcementRepository = remember { AnnouncementRepository(context) }
    /** 弹窗里的条目;null = 不显示弹窗。 */
    var announceSheet by remember { mutableStateOf<List<Announcement>?>(null) }
    /** 「关于」弹窗。发布版才填内容,现在只是占位。 */
    var aboutOpen by remember { mutableStateOf(false) }
    /** 弹窗标题:自动弹写「有新的事」,手点写「7 天内」。 */
    var announceTitle by remember { mutableStateOf("7 天内") }
    /** 「告」上的红点数字,跟着待办实时变。 */
    val redDot by remember { announcementRepository.observeRedDot() }
        .collectAsState(initial = 0)

    // 进日视图时算一次:有**新进入 7 天窗口**的条目 -> 自动弹(只列新增的)
    LaunchedEffect(Unit) {
        val fresh = announcementRepository.newlyPopped()
        if (fresh.isNotEmpty()) {
            announcementRepository.markPopped(fresh)
            announceTitle = "有新的事"
            announceSheet = fresh
        }
    }

    // 手动单击「告」:列出 7 天内要到来的全部
    fun openAnnouncements() {
        scope.launch {
            announceTitle = "7 天内"
            announceSheet = announcementRepository.within7()
        }
    }

    val focusManager = LocalFocusManager.current
    val listState = rememberLazyListState()

    val flippedIds = remember(flipResetSignal) { mutableStateOf<Set<String>>(emptySet()) }
    /** 哪些记事的正文是展开的。放在这里而不是气泡内部,因为列表滚动时气泡会被回收。 */
    val expandedIds = remember(flipResetSignal) { mutableStateOf<Set<String>>(emptySet()) }
    var editing by remember { mutableStateOf(false) }
    var draftText by remember { mutableStateOf("") }

    /** 当前草稿**开始写**的时刻。点 "+" 时记下,之后不再变。 */
    var draftStartedAt by remember { mutableStateOf(LocalDateTime.now()) }

    // ---- 圆环菜单的状态 ----
    var ringNoteId by remember { mutableStateOf<String?>(null) }
    var ringCenter by remember { mutableStateOf(Offset.Zero) }
    var ringSector by remember { mutableStateOf<RingSector?>(null) }

    /** 手指在左 / 右扇区停够了,动作升级:复制→导出、编辑→删除。 */
    var ringUpgraded by remember { mutableStateOf(false) }

    // ---- 编辑已保存记事的状态 ----
    var editingNoteId by remember { mutableStateOf<String?>(null) }
    var editText by remember { mutableStateOf("") }
    var editStartedAt by remember { mutableStateOf(LocalDateTime.now()) }

    // ---- 导出 ----
    var showExportDialog by remember { mutableStateOf(false) }

    /**
     * 导出前的验证。规格 §4:数据要离开设备,先验证指纹。
     * 没有可用指纹的设备直接放行。
     */
    fun requestExport() {
        val activity = context.findFragmentActivity()
        if (activity == null || !canUseBiometric(context)) {
            showExportDialog = true
            return
        }
        promptBiometric(
            activity = activity,
            title = "导出记事",
            subtitle = "验证指纹后导出全部记事",
            onSuccess = { showExportDialog = true },
            onFail = { /* 取消就什么都不做 */ },
        )
    }

    /**
     * 进回收站。
     *
     * 今天是入口 —— 等于又一次跨进私密区,要验证;
     * 历史某天已经在验证过的会话里,直接进。
     */
    fun openTrash() {
        if (!isToday) {
            onOpenTrash()
            return
        }
        val activity = context.findFragmentActivity()
        if (activity == null || !canUseBiometric(context)) {
            onOpenTrash()
            return
        }
        promptBiometric(
            activity = activity,
            title = "回收站",
            subtitle = "验证指纹后查看已删除的记事",
            onSuccess = { onOpenTrash() },
            onFail = { },
        )
    }

    /** 拖动出搜索框后进入搜索。今天是入口,要验证;历史某天已经在会话内。 */
    fun openSearch() {
        if (!isToday) {
            onOpenSearch()
            return
        }
        val activity = context.findFragmentActivity()
        if (activity == null || !canUseBiometric(context)) {
            onOpenSearch()
            return
        }
        promptBiometric(
            activity = activity,
            title = "搜索",
            subtitle = "验证指纹后搜索全部记事",
            onSuccess = { onOpenSearch() },
            onFail = { },
        )
    }

    /** 进纪念碑谷。碑是私事的时间表,和待办一样要验证。 */
    fun openMemorial() {
        val activity = context.findFragmentActivity()
        if (activity == null || !canUseBiometric(context)) {
            onOpenMemorial()
            return
        }
        promptBiometric(
            activity = activity,
            title = "纪念碑谷",
            subtitle = "验证指纹后查看",
            onSuccess = { onOpenMemorial() },
            onFail = { },
        )
    }

    /** 进待办页。待办本身就是"我什么时候要做什么",要验证。 */
    fun openTodo() {
        val activity = context.findFragmentActivity()
        if (activity == null || !canUseBiometric(context)) {
            onOpenTodo()
            return
        }
        promptBiometric(
            activity = activity,
            title = "待办",
            subtitle = "验证指纹后查看待办",
            onSuccess = { onOpenTodo() },
            onFail = { },
        )
    }

    /** 恢复:先验证指纹,再去选文件;选完文件才问口令。 */    fun requestRestore() {
        val activity = context.findFragmentActivity()
        if (activity == null || !canUseBiometric(context)) {
            onPickRestoreFile()
            return
        }
        promptBiometric(
            activity = activity,
            title = "恢复备份",
            subtitle = "验证指纹后选择备份文件",
            onSuccess = { onPickRestoreFile() },
            onFail = { },
        )
    }

    // ---- 从记事派生的待办 ----
    var todoSource by remember { mutableStateOf<Note?>(null) }
    val todoRepository = remember { TodoRepository(context) }

    // ---- 从记事立的碑 ----
    var memorialSource by remember { mutableStateOf<Note?>(null) }
    val memorialRepository = remember { MemorialRepository(context) }
    // 分隔线在屏幕上的位置,待办卡片的上沿跟着它走
    var sheetTopPx by remember { mutableStateOf(0f) }

    // ---- 编辑记录弹窗:非空时显示 ----
    var historyNoteId by remember { mutableStateOf<String?>(null) }
    val historyEdits by remember(historyNoteId) {
        val id = historyNoteId
        if (id == null) flowOf(emptyList()) else repository.observeEdits(id)
    }.collectAsState(initial = emptyList())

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
        if (content.isBlank()) return
        scope.launch {
            val id = repository.add(content, startedAt.toMillis())
            flippedIds.value = flippedIds.value + id
        }
    }

    /** 结束当前草稿(「完成」和「返回」走这里):编辑器会被销毁。 */
    fun finishDraft(clearFocus: Boolean) {
        if (!editing) return
        // 只去掉末尾空白:行首的空格是排版,要留着
        val text = draftText.trimEnd()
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
        if (ringNoteId != null || editingNoteId != null) return
        if (!editing) {
            draftStartedAt = LocalDateTime.now()
            editing = true
            return
        }
        val text = draftText.trimEnd()
        val startedAt = draftStartedAt
        if (text.isBlank()) {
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

    /** 进入编辑:把这条气泡原地换成输入框,内容预填。 */
    fun startEdit(note: Note) {
        editingNoteId = note.id
        editText = note.content
        // 这一次编辑的开始时刻,写完落库时作为这一版的起点
        editStartedAt = LocalDateTime.now()
    }

    /**
     * 结束编辑。
     * 内容为空 = 放弃这次修改,不写库(和"空草稿不留痕"一致)。
     */
    fun commitEdit() {
        val id = editingNoteId ?: return
        val text = editText.trimEnd()
        val startedAt = editStartedAt
        editingNoteId = null
        editText = ""
        if (text.isBlank()) {
            focusManager.clearFocus()
            return
        }
        scope.launch {
            repository.update(id, text, startedAt.toMillis())
            focusManager.clearFocus()
        }
    }

    /**
     * 长按 `+` / `今`:当前这一天所有气泡统一翻一次面。
     *
     * 判断依据是**当前状态**,不是"第几次":
     *   只要有一条是正面 → 全部压回背面
     *   全部是背面     → 全部翻开
     */
    /** 单条翻面:先把它收起来 —— 展开状态下翻,背面会被撑成全文那么长。 */
    fun collapseNote(id: String) {
        if (expandedIds.value.contains(id)) expandedIds.value = expandedIds.value - id
    }

    fun flipAll() {
        expandedIds.value = emptySet()
        flippedIds.value = if (flippedIds.value.isEmpty()) {
            notes.map { it.id }.toSet()
        } else {
            emptySet()
        }
    }

    fun closeRing() {
        ringNoteId = null
        ringSector = null
        ringUpgraded = false
    }

    /** 松手:按选中的扇区执行动作。 */
    fun commitRing() {
        val noteId = ringNoteId
        val sector = ringSector
        val upgraded = ringUpgraded
        closeRing()
        if (noteId == null || sector == null) return
        val target = notes.firstOrNull { it.id == noteId } ?: return
        when (sector) {
            // 编辑和删除各占一格 —— 删除不再藏在二级里
            RingSector.EDIT -> {
                // 已经有输入框开着(改旧记事或写新草稿)时不切换目标,免得同时出现两个编辑框
                if (isToday && editingNoteId == null && !editing) startEdit(target)
            }
            RingSector.DELETE -> {
                scope.launch {
                    repository.delete(noteId)
                    Toast.makeText(context, "已移入回收站", Toast.LENGTH_SHORT).show()
                }
            }
            // 「复制」停住会升级成「导出」—— 导出的是**全部记事**,不是这一条
            RingSector.COPY -> if (upgraded) {
                requestExport()
            } else {
                clipboard?.setPrimaryClip(ClipData.newPlainText("nidus", target.content))
            }
            // 倒计时:把这条记事的那一天立成纪念;待办:派生一件待办
            RingSector.COUNTDOWN -> memorialSource = target
            RingSector.TODO -> todoSource = target
        }
    }

    // 编辑中按返回:新建草稿是保存,编辑已保存的记事也是保存
    BackHandler(enabled = editing) { finishDraft(true) }
    BackHandler(enabled = editingNoteId != null) { commitEdit() }

    // 停在「复制」够久 → 升级成「导出」。删除已经是一级动作,不用停了
    LaunchedEffect(ringSector, ringNoteId) {
        val sector = ringSector
        if (ringNoteId != null && sector == RingSector.COPY) {
            delay(500)
            ringUpgraded = true
            vibrator?.vibrate(
                VibrationEffect.createOneShot(80, 255)
            )
        }
    }

    // 切到后台再回来:编辑记录弹窗和圆环都收起来。
    // 正在写的内容(草稿、正在改的记事)不动 —— 那是有可能丢东西的状态,关掉等于惩罚用户。
    LaunchedEffect(flipResetSignal) {
        historyNoteId = null
        closeRing()
    }

    // 开始编辑 / 新记事落库后,把编辑器滚到可见位置
    LaunchedEffect(editing, notes.size) {
        if (editing) {
            delay(300)
            listState.animateScrollToItem(notes.size)
        }
    }

    // 点「编辑」后,把那条滚到可见位置
    LaunchedEffect(editingNoteId, notes.size) {
        val id = editingNoteId ?: return@LaunchedEffect
        val index = notes.indexOfFirst { it.id == id }
        if (index >= 0) {
            delay(300)
            listState.animateScrollToItem(index)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            // 向左滑 → 待办页。要从屏幕中间滑,贴右边缘会被系统返回手势吃掉。
            // 正在写东西时不响应 —— 打字时手腕一偏不该跳走。
            .pointerInput(editing) {
                if (editing) return@pointerInput
                var total = 0f
                detectHorizontalDragGestures(
                    onDragStart = { total = 0f },
                    onDragEnd = {
                        if (total < -80.dp.toPx()) openTodo()
                        total = 0f
                    },
                    onDragCancel = { total = 0f },
                    onHorizontalDrag = { _, delta -> total += delta },
                )
            },
    ) {
        Scaffold { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                // 量出头部(含分隔线)在屏幕上的下沿,待办卡片从这条线下面开始
                Box(
                    modifier = Modifier.onGloballyPositioned { coordinates ->
                        sheetTopPx = coordinates.positionInRoot().y + coordinates.size.height
                    },
                ) {
                    DayHeader(
                        date = date,
                        onExportAll = { requestExport() },
                        onRestore = { requestRestore() },
                        onOpenMemorial = { openMemorial() },
                onOpenAbout = { aboutOpen = true },
                onOpenAnnouncements = { openAnnouncements() },
                onOpenAnnouncementPage = onOpenAnnouncements,
                redDot = redDot,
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
                }
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .imePadding(),
                    contentPadding = PaddingValues(
                            start = PageMetrics.ListH,
                            top = PageMetrics.ListTop,
                            end = PageMetrics.ListH,
                            bottom = PageMetrics.ListBottom,
                        ),
                    verticalArrangement = Arrangement.spacedBy(PageMetrics.ItemGap),
                ) {
                    items(items = notes, key = { it.id }) { note ->
                        if (note.id == editingNoteId) {
                            // 编辑态:整条气泡换成输入框,内容预填
                            NewNoteEditor(
                                text = editText,
                                startedAt = editStartedAt,
                                onTextChange = { editText = it },
                                onCommit = { commitEdit() },
                            )
                        } else {
                            NoteBubble(
                                note = note,
                                // 默认背面;点过或长按批量翻过的才是正面
                                flipped = flippedIds.value.contains(note.id),
                                highlighted = ringNoteId == note.id,
                                dimmed = ringNoteId != null && ringNoteId != note.id,
                                onToggle = {
                                    // 正在写的时候也能翻别的气泡 —— 方便参考旧内容
                                    if (ringNoteId == null) {
                                        // 展开状态下翻面,背面会被撑成全文那么长 —— 先收起这一条
                                        collapseNote(note.id)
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
                                    // 今天和历史都能开圆环;写东西的时候也允许(复制要用)
                                    ringNoteId = note.id
                                    ringCenter = position
                                    ringSector = null
                                    ringUpgraded = false
                                },
                                onRingMove = { position ->
                                    if (ringNoteId == note.id) {
                                        val next = sectorAt(position, ringCenter, innerPx, outerPx)
                                        if (next != ringSector) {
                                            ringSector = next
                                            // 换了扇区就取消"停住升级"的状态,重新计时
                                            if (next != RingSector.COPY && next != RingSector.EDIT) {
                                                ringUpgraded = false
                                            }
                                        }
                                    }
                                },
                                onRingEnd = { commitRing() },
                                onRingCancel = { closeRing() },
                                // 长按背面:打开这条记事的编辑记录
                                onLongPressBack = {
                                    if (ringNoteId == null) {
                                        historyNoteId = note.id
                                    }
                                },
                                expanded = expandedIds.value.contains(note.id),
                                onToggleExpand = {
                                    expandedIds.value =
                                        if (expandedIds.value.contains(note.id)) {
                                            expandedIds.value - note.id
                                        } else {
                                            expandedIds.value + note.id
                                        }
                                },
                            )
                        }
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

        // 底部两个圆按钮:同一个组件、同一套尺寸与内边距,只有对齐方向不同
        BottomCircleButton(
            text = if (isToday) "+" else "今",
            fontSize = if (isToday) 26.sp else 16.sp,
            dimmed = ringNoteId != null,
            onClick = {
                if (ringNoteId == null) {
                    if (isToday) startNewDraft() else onJumpToToday()
                }
            },
            onLongPress = {
                // 长按:先震动,再把这一天的气泡统一翻一次面
                vibrator?.vibrate(VibrationEffect.createOneShot(80, 255))
                flipAll()
            },
            // 按住不放会连续翻,不用抬起来再按
            repeatWhileHeld = true,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(16.dp),
        )

        BottomCircleButton(
            text = "回收",
            fontSize = 14.sp,
            dimmed = ringNoteId != null,
            onClick = { if (ringNoteId == null) openTrash() },
            searchable = true,
            searchHint = "记事搜索",
            onOpenSearch = { if (ringNoteId == null) openSearch() },
            vibrate = {
                vibrator?.vibrate(VibrationEffect.createOneShot(40, 255))
            },
            modifier = Modifier
                .align(Alignment.BottomStart)
                .navigationBarsPadding()
                .padding(16.dp),
        )

        // 圆环画在最上层
        if (ringNoteId != null) {
            NoteRingMenu(
                center = ringCenter,
                selected = ringSector,
                upgraded = ringUpgraded,
                enabled = RingEnabled(
                    // 「编辑」不可用的三种情况:历史视图;正在改另一条;正在写新草稿
                    edit = isToday && editingNoteId == null && !editing,
                    // 从这条记事派生一件待办
                    todo = true,
                    // 把这条记事的那一天立成纪念
                    up = true,
                    upLabel = "纪念",
                ),
            )
        }

        // 把这条记事的那一天立成碑:日期用它所属的那天,内容先粘过来
        memorialSource?.let { source ->
            MemorialSheet(
                title = "纪念",
                initial = null,
                defaultMonth = source.createdAt.monthValue,
                defaultDay = source.createdAt.dayOfMonth,
                defaultContent = source.content,
                thisYear = LocalDate.now().year,
                topInsetPx = sheetTopPx,
                onCheckExists = { month, day -> memorialRepository.existsOn(month, day) },
                onDismiss = { memorialSource = null },
                onConfirm = { month, day, year, content ->
                    memorialSource = null
                    if (content.isNotBlank()) {
                        scope.launch {
                            val ok = memorialRepository.create(month, day, year, content)
                            Toast.makeText(
                                context,
                                if (ok) {
                                    "已立纪念"
                                } else {
                                    "${month}月${day}日已经有一条纪念了，去纪念碑谷编辑它"
                                },
                                Toast.LENGTH_SHORT,
                            ).show()
                        }
                    }
                },
            )
        }

        // 从这条记事派生一件待办
        todoSource?.let { source ->
            TodoSheet(
                title = "新建待办",
                initialText = source.content,
                initialDue = null,
                topInsetPx = sheetTopPx,
                onDismiss = { todoSource = null },
                onConfirm = { text, due ->
                    val noteId = source.id
                    todoSource = null
                    if (text.isNotBlank()) {
                        scope.launch {
                            todoRepository.create(text, due, noteId)
                            Toast.makeText(context, "已加入待办", Toast.LENGTH_SHORT).show()
                        }
                    }
                },
            )
        }

        // 「关于」:名字居中放大,版本号在下一行用小字
        if (aboutOpen) {
            androidx.compose.ui.window.Dialog(onDismissRequest = { aboutOpen = false }) {
                androidx.compose.material3.Surface(
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
                    tonalElevation = 3.dp,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 40.dp, vertical = 28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = "Nidus",
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(Modifier.size(6.dp))
                        Text(
                            text = "版本 ${com.nidus.app.BuildConfig.VERSION_NAME}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        // 公告弹窗:自动弹时是新进入窗口的,手点时是 7 天内全部
        announceSheet?.let { items ->
            AnnouncementSheet(
                announcements = items,
                title = announceTitle,
                onOpenAll = {
                    announceSheet = null
                    onOpenAnnouncements()
                },
                onDismiss = { announceSheet = null },
            )
        }

        if (historyNoteId != null) {
            NoteEditHistoryDialog(
                edits = historyEdits,
                onDismiss = { historyNoteId = null },
            )
        }

        // 导出:先设口令
        if (showExportDialog) {
            PassphraseDialog(
                title = "设置口令",
                requireConfirm = true,
                onDismiss = { showExportDialog = false },
                onConfirm = { passphrase ->
                    showExportDialog = false
                    // 选位置和写文件交给 MainActivity —— 它会活过这次系统文件选择器
                    onRequestExport(passphrase)
                },
            )
        }

        // 恢复:选完文件后才问口令
        if (pendingRestoreFile != null) {
            PassphraseDialog(
                title = "输入口令",
                requireConfirm = false,
                errorText = restoreError,
                onDismiss = onRestoreCancelled,
                onConfirm = { passphrase ->
                    onRestoreConfirmed(pendingRestoreFile, passphrase)
                },
            )
        }
    }
}

@Composable
private fun DayHeader(
    date: LocalDate,
    onLongPress: () -> Unit,
    onExportAll: () -> Unit,
    onRestore: () -> Unit,
    onOpenMemorial: () -> Unit,
    /** 单击「告」:弹窗,看 7 天内 */
    onOpenAnnouncements: () -> Unit,
    /** 长按「告」:公告页 */
    onOpenAnnouncementPage: () -> Unit,
    redDot: Int = 0,
    /** 点「关于」。弹窗归日视图管,DayHeader 只负责发出请求。 */
    onOpenAbout: () -> Unit,
) {
    // 手势块只建一次;用 rememberUpdatedState 保证回调里读到的是最新那份
    val currentOnLongPress by rememberUpdatedState(onLongPress)
    var menuOpen by remember { mutableStateOf(false) }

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
                .heightIn(min = PageMetrics.HeaderMin)
                    .padding(horizontal = PageMetrics.HeaderH, vertical = PageMetrics.HeaderV),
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
            // 「告」:单击看 7 天内的弹窗,长按进公告页;右上角挂红点数字
            Box {
                Text(
                    text = "告",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .combinedClickable(
                            onClick = onOpenAnnouncements,
                            onLongClick = onOpenAnnouncementPage,
                        )
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                )
                if (redDot > 0) {
                    Text(
                        text = if (redDot > 99) "99+" else redDot.toString(),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onError,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .offset(x = 6.dp, y = (-6).dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.error)
                            .padding(horizontal = 4.dp),
                    )
                }
            }
            Spacer(Modifier.size(4.dp))
            // 「碑」入口:暂时用方框里一个字,美术推敲完再换
            Text(
                text = "碑",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(onClick = onOpenMemorial)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            )
            Spacer(Modifier.size(4.dp))
            Box {
                Text(
                    text = "···",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable { menuOpen = true }
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                )
                DropdownMenu(
                    expanded = menuOpen,
                    onDismissRequest = { menuOpen = false },
                ) {
                    DropdownMenuItem(
                        text = { Text("导出全部") },
                        onClick = {
                            menuOpen = false
                            onExportAll()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("恢复") },
                        onClick = {
                            menuOpen = false
                            onRestore()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("关于") },
                        onClick = {
                            menuOpen = false
                            onOpenAbout()
                        },
                    )
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}
