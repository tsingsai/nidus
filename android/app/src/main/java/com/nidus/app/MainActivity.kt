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
import androidx.compose.ui.Modifier
import androidx.fragment.app.FragmentActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth
import com.nidus.app.ui.lock.AppLockScreen
import com.nidus.app.data.backup.Backup
import com.nidus.app.ui.announce.AnnouncementScreen
import com.nidus.app.ui.day.DayScreen
import com.nidus.app.ui.memorial.MemorialScreen
import com.nidus.app.ui.day.MonthScreen
import com.nidus.app.data.db.NidusDatabase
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
private enum class ViewMode { DAY, MONTH, YEAR, TRASH, SEARCH, TODO, MEMORIAL }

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
    private val modeBeforeTrash = mutableStateOf(ViewMode.DAY)

    /** 进搜索之前在哪一层;关闭搜索要回到那里。 */
    /**
     * 搜索是**盖在当前页上面的一层**,不是另一页。
     *
     * 关掉时底下的页面从头到尾没被拆掉 —— 不留进场动画、滚动位置和翻面状态都还在。
     */
    private val searchOpen = mutableStateOf(false)

    /** 公告页:和搜索一样,是盖在当前页上的一层。 */
    private val announceOpen = mutableStateOf(false)
    private val searchScope = mutableStateOf(SearchScope.ACTIVE)

    /** 待办页是不是在归档态。放在 Activity 上,从搜索回来才不会掉回待办列表。 */
    private val todoArchiving = mutableStateOf(false)

    /** 搜索页的输入与分段。同样放在 Activity 上,切后台回来还在。 */
    private val searchQuery = mutableStateOf("")
    private val searchGroup = mutableStateOf(TimeGroup.HOUR)
    private val searchHits = mutableStateOf<List<SearchHit>>(emptyList())

    /** 这次切后台是我们自己弹了文件选择器,不要上锁。 */
    private var skipNextLock = false

    private val exportLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        val passphrase = pendingPassphrase
        pendingPassphrase = ""
        if (uri == null || passphrase.isEmpty()) return@registerForActivityResult

        CoroutineScope(Dispatchers.IO).launch {
            val message = try {
                Backup.export(applicationContext, uri, passphrase)
                "已导出"
            } catch (e: Exception) {
                "导出失败：${e.message}"
            }
            runOnUiThread {
                Toast.makeText(applicationContext, message, Toast.LENGTH_LONG).show()
            }
        }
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
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val count = Backup.restore(applicationContext, uri, passphrase)
                runOnUiThread {
                    pendingRestoreUri.value = null
                    restoreError.value = null
                    Toast.makeText(
                        applicationContext,
                        "已恢复 $count 条记事",
                        Toast.LENGTH_LONG,
                    ).show()
                }
            } catch (e: Exception) {
                val reason = when (e) {
                    is javax.crypto.AEADBadTagException -> "口令不对"
                    is javax.crypto.BadPaddingException -> "口令不对"
                    else -> e.message ?: e.javaClass.simpleName
                }
                runOnUiThread { restoreError.value = reason }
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

        // 开发期:库里一条记事都没有时,自动填一批测试数据。
        // 只在调试包生效,正式包不会跑。
        if (BuildConfig.DEBUG) {
            CoroutineScope(Dispatchers.IO).launch {
                SeedData.seedIfEmpty(NidusDatabase.get(applicationContext))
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
                    var modeBeforeTrash by this@MainActivity.modeBeforeTrash
                    var searchOpen by this@MainActivity.searchOpen
                    var announceOpen by this@MainActivity.announceOpen
                    var searchScope by this@MainActivity.searchScope
                    var todoArchiving by this@MainActivity.todoArchiving

                    /** 关闭搜索:按钮和返回键走同一条路,行为一致。 */
                    fun closeSearch() {
                        searchQuery.value = ""
                        searchGroup.value = TimeGroup.HOUR
                        searchHits.value = emptyList()
                        searchOpen = false
                    }

                    // 返回键沿着层级往回退:年 → 月 → 日 → 退出;回收站退回日视图
                    BackHandler(enabled = mode == ViewMode.YEAR) { mode = ViewMode.MONTH }
                    BackHandler(enabled = mode == ViewMode.MONTH) { mode = ViewMode.DAY }
                    BackHandler(enabled = mode == ViewMode.TRASH) { mode = modeBeforeTrash }
                    // 搜索浮层自己的返回键在下面对应位置注册 ——
                    // BackHandler 是"后注册的优先",放在这里会被底下页面的处理器抢走
                    BackHandler(enabled = mode == ViewMode.TODO) { mode = ViewMode.DAY }
                    BackHandler(enabled = mode == ViewMode.MEMORIAL) { mode = ViewMode.DAY }

                    /** 日 → 月:跨过隐私边界,要指纹。没有指纹的设备直接放行。 */
                    fun openMonth() {
                        if (!canUseBiometric(this)) {
                            currentMonth = YearMonth.from(currentDate)
                            mode = ViewMode.MONTH
                            return
                        }
                        promptBiometric(
                            activity = this,
                            title = "查看往日",
                            subtitle = "验证指纹后翻看历史",
                            onSuccess = {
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
                            onJumpToToday = { currentDate = LocalDate.now() },
                            onOpenTrash = {
                                modeBeforeTrash = mode
                                mode = ViewMode.TRASH
                            },
                            onOpenSearch = {
                                searchScope = SearchScope.ACTIVE
                                searchOpen = true
                            },
                            onOpenTodo = { mode = ViewMode.TODO },
                            onOpenAnnouncements = { announceOpen = true },
                            onOpenMemorial = { mode = ViewMode.MEMORIAL },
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
                                currentMonth = YearMonth.now()
                                currentYear = LocalDate.now().year
                                mode = ViewMode.DAY
                            },
                        )

                        ViewMode.TRASH -> TrashScreen(
                            onExit = { mode = modeBeforeTrash },
                            onJumpToToday = {
                                currentDate = LocalDate.now()
                                mode = ViewMode.DAY
                            },
                            onOpenSearch = {
                                searchScope = SearchScope.TRASH
                                searchOpen = true
                            },
                        )

                        // 搜索不再是一个 mode —— 它是盖在上面的浮层(见 when 之后)
                        ViewMode.SEARCH -> Unit

                        ViewMode.TODO -> TodoScreen(
                            archiving = todoArchiving,
                            onArchivingChange = { todoArchiving = it },
                            onExit = {
                                todoArchiving = false
                                mode = ViewMode.DAY
                            },
                            onOpenNote = { },
                            onOpenSearch = { archived ->
                                // 归档态进来的是「归档搜索」,和待办搜索是两个范围
                                searchScope = if (archived) SearchScope.ARCHIVED else SearchScope.TODO
                                todoArchiving = archived
                                searchOpen = true
                            },
                        )

                        ViewMode.MEMORIAL -> MemorialScreen(
                            onExit = { mode = ViewMode.DAY },
                            onOpenSearch = {
                                searchScope = SearchScope.MEMORIAL
                                searchOpen = true
                            },
                        )
                    }

                    // 搜索盖在这一层上面,底下的页面不拆不重建
                    if (searchOpen) {
                        // **在这里注册**才能压过底下的页面:BackHandler 后注册的优先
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
                    // 公告页:同样盖在上面,底下的页面不拆
                    if (announceOpen) {
                        BackHandler { announceOpen = false }
                        AnnouncementScreen(
                            onClose = { announceOpen = false },
                            onJumpToToday = {
                                announceOpen = false
                                mode = ViewMode.DAY
                                currentDate = LocalDate.now()
                            },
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
