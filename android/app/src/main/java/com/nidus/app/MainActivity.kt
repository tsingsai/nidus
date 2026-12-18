package com.nidus.app

import android.net.Uri
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.Modifier
import androidx.fragment.app.FragmentActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth
import com.nidus.app.ui.lock.AppLockScreen
import com.nidus.app.data.backup.Backup
import com.nidus.app.data.db.NidusDatabase
import com.nidus.app.ui.announce.AnnouncementScreen
import com.nidus.app.ui.day.DayScreen
import com.nidus.app.ui.memorial.MemorialScreen
import com.nidus.app.ui.day.MonthScreen
import com.nidus.app.ui.theme.NidusTheme
import com.nidus.app.ui.model.SearchHit
import com.nidus.app.ui.model.SearchScope
import com.nidus.app.ui.search.SearchScreen
import com.nidus.app.data.seed.SeedData
import com.nidus.app.ui.common.TimeGroup
import com.nidus.app.ui.todo.TodoScreen
import com.nidus.app.ui.trash.TrashScreen
import com.nidus.app.ui.day.YearScreen
import com.nidus.app.ui.common.canUseBiometric
import com.nidus.app.ui.common.promptBiometric

/** 当前看到的是哪一层。日 → 月 → 年,一层比一层粗;回收站是单独的一页。 */
/**
 * 主层:一条固定纵轴 —— 日 -> 月 -> 年。
 *
 * 只有三个值。往上/往回的关系是固定的,所以它们算"位置",不是"目的地"。
 */
private enum class ViewMode { DAY, MONTH, YEAR }

/**
 * 覆盖层:从主层开出去的某个功能,平级、互斥,一次只盖一层。
 *
 * 和主层的区别:**上一层不固定** —— 待办可以从日/月/年任何一层开,
 * 关掉就回到原来那一层。所以它不能和主层塞进同一个 when。
 */
private enum class Overlay { TRASH, TODO, MEMORIAL, ANNOUNCE }

class MainActivity : FragmentActivity() {

    /**
     * 每切到后台一次,这个值 +1。
     * DayScreen 依赖它:值一变,所有气泡回到背面。
     */
    private val flipResetSignal = mutableStateOf(0)

    /** App 是否已经通过验证。false 时只显示锁屏页。 */
    private val unlocked = mutableStateOf(false)

    /**
     * 导出用的口令,在"选完保存位置"之前短暂留住;写完立刻清空。
     * 放在 Activity 上而不是日视图里 —— 系统文件选择器会把日视图销毁,
     * 放在那里的状态和回调都会跟着没掉(这就是 0 KB 文件的原因)。
     */
    private var pendingPassphrase = ""

    /** 用户选好、但还没输口令的备份文件。非空时由日视图弹口令框。 */
    private val pendingRestoreUri = mutableStateOf<Uri?>(null)

    /** 恢复失败的原因。日视图把它显示在口令框里,窗口不关,方便重试。 */
    private val restoreError = mutableStateOf<String?>(null)

    // ---- 导航状态 ----
    // 放在 Activity 上而不是 composition 里:切后台会上锁,锁屏会把这层界面整个销毁,
    // 状态放在 remember 里就跟着没了 —— 回来会莫名其妙跳回日视图。

    /** 当前在哪一层。 */
    private val mode = mutableStateOf(ViewMode.DAY)
    private val currentDate = mutableStateOf(LocalDate.now())
    private val currentMonth = mutableStateOf(YearMonth.now())
    private val currentYear = mutableStateOf(LocalDate.now().year)

    /** 进回收站之前在哪一层 —— 「退出」要回到那里,而不是硬回日视图。 */
    /** 盖在上面的是哪一层;null = 没有。 */
    private val overlay = mutableStateOf<Overlay?>(null)

    /** 历史阅读已解锁:验证过一次后,在回到今天之前不再重复验证。 */
    private val historyUnlocked = mutableStateOf(false)

    /** 搜索是**再盖一层**,不占 overlay 的位置 —— 底下那一层保持组合,不会被拆。 */
    private val searchOpen = mutableStateOf(false)

    /** 进搜索之前在哪一层;关闭搜索要回到那里。 */
    private val searchScope = mutableStateOf(SearchScope.ACTIVE)

    /** 待办页是不是在归档态。放在 Activity 上,从搜索回来才不会掉回待办列表。 */
    private val todoArchiving = mutableStateOf(false)

    /** 搜索页的输入与分段。同样放在 Activity 上,切后台回来还在。 */
    private val searchQuery = mutableStateOf("")
    private val searchGroup = mutableStateOf(TimeGroup.HOUR)
    private val searchHits = mutableStateOf<List<SearchHit>>(emptyList())

    /** 导出 / 恢复进行中的终端式进度。 */
    private val backupRunning = mutableStateOf(false)
    private val backupTitle = mutableStateOf("")
    private val backupLines = mutableStateOf<List<String>>(emptyList())
    /** 成功之后弹窗不自动关:等用户看完点「关闭」。 */
    private val backupFinished = mutableStateOf(false)

    /** 这次切后台是我们自己弹了文件选择器,不要上锁。 */
    private var skipNextLock = false

    private val exportLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        val passphrase = pendingPassphrase
        pendingPassphrase = ""
        if (uri == null || passphrase.isEmpty()) return@registerForActivityResult

        beginBackupProgress("正在导出")
        CoroutineScope(Dispatchers.IO).launch {
            val ok = try {
                Backup.export(applicationContext, uri, passphrase) { line ->
                    appendBackupLine(line)
                }
                true
            } catch (e: Exception) {
                appendBackupLine("导出失败：${e.message}")
                false
            }
            if (ok) {
                // 成功:弹窗留在屏幕上,直到用户点「关闭」
                markBackupSuccess()
            } else {
                // 失败也停住,让用户看清原因
                markBackupFailed("导出失败")
            }
        }
    }

    /** 导出 / 恢复的终端式进度:标题 + 一行行追加的文本。 */
    private fun beginBackupProgress(title: String) {
        runOnUiThread {
            backupTitle.value = title
            backupLines.value = emptyList()
            backupRunning.value = true
        }
    }

    private fun appendBackupLine(line: String) {
        runOnUiThread {
            backupLines.value = (backupLines.value + line).takeLast(200)
        }
    }

    private fun endBackupProgress() {
        runOnUiThread {
            backupRunning.value = false
            backupFinished.value = false
        }
    }

    /** 成功:停在完成状态,弹窗不自动关。 */
    private fun markBackupSuccess() {
        runOnUiThread {
            backupTitle.value = backupTitle.value.replace("正在", "") + "完成"
            backupFinished.value = true
        }
    }

    /** 失败:同样停住,让用户看清错误;点关闭后再走原来的错误提示。 */
    private fun markBackupFailed(title: String) {
        runOnUiThread {
            backupTitle.value = title
            backupFinished.value = true
        }
    }

    /** 用户点「关闭」(或完成后点外面 / 按返回)。 */
    private fun closeBackupProgress() {
        endBackupProgress()
    }

    private val restoreLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        // 只记下选中的文件;口令稍后由日视图弹框问
        if (uri != null) pendingRestoreUri.value = uri
    }

    /** 真正执行恢复。失败时保留口令框,把原因显示在里面。 */
    private fun restore(uri: Uri, passphrase: String) {
        restoreError.value = null
        beginBackupProgress("正在恢复")
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val count = Backup.restore(applicationContext, uri, passphrase) { line ->
                    appendBackupLine(line)
                }
                // 整个库换掉了:回到日视图今天,免得其它层显示的是换库前的旧数据
                runOnUiThread {
                    pendingRestoreUri.value = null
                    restoreError.value = null
                    mode.value = ViewMode.DAY
                    currentDate.value = LocalDate.now()
                    currentMonth.value = YearMonth.now()
                    currentYear.value = LocalDate.now().year
                    overlay.value = null
                    searchOpen.value = false
                    todoArchiving.value = false
                    historyUnlocked.value = false
                    searchQuery.value = ""
                    searchGroup.value = TimeGroup.HOUR
                    searchHits.value = emptyList()
                    flipResetSignal.value += 1
                    Toast.makeText(
                        applicationContext,
                        "已恢复全部数据(记事 $count 条)",
                        Toast.LENGTH_LONG,
                    ).show()
                }
                // 成功:弹窗留在屏幕上,直到用户点「关闭」
                markBackupSuccess()
            } catch (e: Exception) {
                val reason = when (e) {
                    is javax.crypto.AEADBadTagException -> "口令不对"
                    is javax.crypto.BadPaddingException -> "口令不对"
                    else -> e.message ?: e.javaClass.simpleName
                }
                runOnUiThread { restoreError.value = reason }
                // 失败也停住,让用户看清原因(关掉后原来的口令框里也还有)
                markBackupFailed("恢复失败")
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // 正式版禁止截图与录屏;调试包不设,否则没法截图看问题
        if (!BuildConfig.DEBUG) {
            window.setFlags(
                WindowManager.LayoutParams.FLAG_SECURE,
                WindowManager.LayoutParams.FLAG_SECURE,
            )
        }

        // 开发期:调试包启动时自动填一套测试数据(只跑一次,由 prefs 标记控制)。
        // 正式包不会跑 —— 正式版首次打开是空的。
        if (BuildConfig.DEBUG) {
            CoroutineScope(Dispatchers.IO).launch {
                SeedData.seedForBackupTest(NidusDatabase.get(applicationContext), applicationContext)
            }
        }

        setContent {
            NidusTheme {
                if (!unlocked.value) {
                    // 冷启动、以及从后台回来,都先停在这里
                    AppLockScreen(onUnlocked = { unlocked.value = true })
                } else {
                    Surface(modifier = Modifier.fillMaxSize()) {
                    // 这些状态存在 Activity 上,所以锁屏销毁界面再回来还在原处
                    var mode by this@MainActivity.mode
                    var currentDate by this@MainActivity.currentDate
                    var currentMonth by this@MainActivity.currentMonth
                    var currentYear by this@MainActivity.currentYear
                    var overlay by this@MainActivity.overlay
                    var searchOpen by this@MainActivity.searchOpen
                    var searchScope by this@MainActivity.searchScope
                    var todoArchiving by this@MainActivity.todoArchiving

                    /** 关闭搜索:按钮和返回键走同一条路,行为一致。 */
                    fun closeSearch() {
                        searchQuery.value = ""
                        searchGroup.value = TimeGroup.HOUR
                        searchHits.value = emptyList()
                        // **只关掉搜索这一层**:底下那一层一直在,不重建,也就不会重播进入动画
                        searchOpen = false
                    }

                    // 返回键沿着层级往回退:年 → 月 → 日 → 退出;回收站退回日视图
                    BackHandler(enabled = mode == ViewMode.YEAR) { mode = ViewMode.MONTH }
                    BackHandler(enabled = mode == ViewMode.MONTH) { mode = ViewMode.DAY }
                    BackHandler(enabled = overlay != null && !searchOpen) {
                        // 待办页里还有一档「归档」:归档 → 待办 → 日视图,不要一步退到底
                        if (overlay == Overlay.TODO && todoArchiving) {
                            todoArchiving = false
                        } else {
                            if (overlay == Overlay.TODO) todoArchiving = false
                            overlay = null
                        }
                    }
                    // 搜索浮层自己的返回键在下面对应位置注册 ——
                    // BackHandler 是"后注册的优先",放在这里会被底下页面的处理器抢走

                    /** 日 → 月:跨过隐私边界,要指纹。没有指纹的设备直接放行。 */
                    fun openMonth() {
                        if (historyUnlocked.value || !canUseBiometric(this)) {
                            currentMonth = YearMonth.from(currentDate)
                            mode = ViewMode.MONTH
                            return
                        }
                        promptBiometric(
                            activity = this,
                            title = "查看往日",
                            subtitle = "验证指纹后翻看历史",
                            onSuccess = {
                                historyUnlocked.value = true
                                currentMonth = YearMonth.from(currentDate)
                                mode = ViewMode.MONTH
                            },
                            onFail = { /* 留在日视图 */ },
                        )
                    }

                    Box(Modifier.fillMaxSize()) {
                    when (mode) {
                        ViewMode.DAY -> DayScreen(
                            date = currentDate,
                            flipResetSignal = flipResetSignal.value,
                            onLongPressDate = { openMonth() },
                            onJumpToToday = {
                                currentDate = LocalDate.now()
                                historyUnlocked.value = false
                            },
                            onOpenTrash = { overlay = Overlay.TRASH },
                            onOpenSearch = {
                                searchScope = SearchScope.ACTIVE
                                searchOpen = true
                            },
                            onOpenTodo = { overlay = Overlay.TODO },
                            onOpenAnnouncements = { overlay = Overlay.ANNOUNCE },
                            onOpenMemorial = { overlay = Overlay.MEMORIAL },
                            onRequestExport = { passphrase ->
                                pendingPassphrase = passphrase
                                // 文件选择器会让本页进入后台,这一次不要上锁
                                skipNextLock = true
                                exportLauncher.launch(Backup.suggestFileName())
                            },
                            pendingRestoreFile = pendingRestoreUri.value,
                            restoreError = restoreError.value,
                            onPickRestoreFile = {
                                skipNextLock = true
                                restoreLauncher.launch(arrayOf("*/*"))
                            },
                            onRestoreConfirmed = { uri, passphrase ->
                                // 先不清 pendingRestoreUri:失败时窗口要留着重试
                                restore(uri, passphrase)
                            },
                            onRestoreCancelled = {
                                pendingRestoreUri.value = null
                                restoreError.value = null
                            },
                        )

                        ViewMode.MONTH -> MonthScreen(
                            month = currentMonth,
                            onPrevMonth = { currentMonth = currentMonth.minusMonths(1) },
                            onNextMonth = { currentMonth = currentMonth.plusMonths(1) },
                            onOpenYear = {
                                currentYear = currentMonth.year
                                mode = ViewMode.YEAR
                            },
                            onSelectDay = { day ->
                                currentDate = day
                                mode = ViewMode.DAY
                            },
                            onJumpToToday = {
                                currentDate = LocalDate.now()
                                historyUnlocked.value = false
                                currentMonth = YearMonth.now()
                                mode = ViewMode.DAY
                            },
                        )

                        ViewMode.YEAR -> YearScreen(
                            year = currentYear,
                            onPrevYear = { currentYear -= 1 },
                            onNextYear = { currentYear += 1 },
                            onSelectMonth = { month ->
                                currentMonth = YearMonth.of(currentYear, month)
                                mode = ViewMode.MONTH
                            },
                            onJumpToToday = {
                                currentDate = LocalDate.now()
                                historyUnlocked.value = false
                                currentMonth = YearMonth.now()
                                currentYear = LocalDate.now().year
                                mode = ViewMode.DAY
                            },
                        )

                    }

                    // 覆盖层:和主层并列,盖在它上面。
                    // **主层不动** —— 所以关掉覆盖层时,日/月/年还在原位。
                    when (overlay) {
                        Overlay.TRASH -> TrashScreen(
                            onExit = { overlay = null },
                            onJumpToToday = {
                                currentDate = LocalDate.now()
                                historyUnlocked.value = false
                                overlay = null
                            },
                            onOpenSearch = {
                                searchScope = SearchScope.TRASH
                                searchOpen = true
                            },
                        )

                        Overlay.TODO -> TodoScreen(
                            archiving = todoArchiving,
                            onArchivingChange = { todoArchiving = it },
                            onExit = {
                                todoArchiving = false
                                overlay = null
                            },
                            onOpenNote = { },
                            onOpenSearch = { archived ->
                                // 归档态进来的是「归档搜索」,和待办搜索是两个范围
                                searchScope = if (archived) SearchScope.ARCHIVED else SearchScope.TODO
                                todoArchiving = archived
                                searchOpen = true
                            },
                        )

                        Overlay.MEMORIAL -> MemorialScreen(
                            onExit = { overlay = null },
                            onOpenSearch = {
                                searchScope = SearchScope.MEMORIAL
                                searchOpen = true
                            },
                        )

                        Overlay.ANNOUNCE -> AnnouncementScreen(
                            onClose = { overlay = null },
                            onJumpToToday = {
                                overlay = null
                                mode = ViewMode.DAY
                                currentDate = LocalDate.now()
                                historyUnlocked.value = false
                            },
                        )

                        null -> Unit
                    }

                    // 搜索盖在最上面:底下那一层（回收站 / 待办 / 纪念）保持组合,
                    // 关掉搜索时它不会被拆掉重建 —— 进入动画不会再播一遍
                    if (searchOpen) {
                        // 在这里注册才能压过底下页面的返回键
                        BackHandler { closeSearch() }
                        SearchScreen(
                            scope = searchScope,
                            query = searchQuery.value,
                            onQueryChange = { searchQuery.value = it },
                            group = searchGroup.value,
                            onGroupChange = { searchGroup.value = it },
                            hits = searchHits.value,
                            onHitsChange = { searchHits.value = it },
                            onClose = { closeSearch() },
                        )
                    }


                    // 搜索和公告也是覆盖层,统一在下面这个 when 里 ——
                    // 原来它们各是一个布尔 + 一个 if
                    // 导出 / 恢复的终端式进度
                    if (backupRunning.value) {
                        BackupProgressDialog(
                            title = backupTitle.value,
                            lines = backupLines.value,
                            finished = backupFinished.value,
                            onClose = { closeBackupProgress() },
                        )
                    }
                    }   // Box 结束
                    }
                }
            }
        }
    }

    override fun onStop() {
        super.onStop()
        // 退到后台就上锁,回到前台要重新验证
        historyUnlocked.value = false
        flipResetSignal.value += 1
        // 没有宽限时间:一切后台就上锁,回来必须重新验证。
        // 例外:这一次后台是我们自己弹的系统文件选择器。
        if (skipNextLock) {
            skipNextLock = false
        } else {
            unlocked.value = false
        }
    }
}

/** 终端式的进度弹窗:不可点掉,做完自动消失。 */
@Composable
private fun BackupProgressDialog(
    title: String,
    lines: List<String>,
    finished: Boolean,
    onClose: () -> Unit,
) {
    // 进行中:点外面 / 按返回都关不掉。完成后才能关。
    Dialog(onDismissRequest = { if (finished) onClose() }) {
        Surface(shape = RoundedCornerShape(16.dp), tonalElevation = 3.dp) {
            Column(
                modifier = Modifier
                    .width(320.dp)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                )
                Spacer(Modifier.size(10.dp))
                val scroll = rememberScrollState()
                LaunchedEffect(lines.size) { scroll.scrollTo(scroll.maxValue) }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(200.dp)
                        .verticalScroll(scroll),
                ) {
                    lines.forEach { line ->
                        Text(
                            text = line,
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurface,
                            softWrap = false,
                        )
                    }
                }
                if (finished) {
                    Spacer(Modifier.size(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        TextButton(onClick = onClose) { Text("关闭") }
                    }
                }
            }
        }
    }
}
