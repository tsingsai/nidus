package com.nidus.app

import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.fragment.app.FragmentActivity
import com.nidus.app.data.Backup
import com.nidus.app.data.NidusDatabase
import com.nidus.app.data.SeedData
import com.nidus.app.ui.AppLockScreen
import com.nidus.app.ui.DayScreen
import com.nidus.app.ui.MonthScreen
import com.nidus.app.ui.YearScreen
import com.nidus.app.ui.canUseBiometric
import com.nidus.app.ui.promptBiometric
import com.nidus.app.ui.theme.NidusTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth

/** 当前看到的是哪一层。日 → 月 → 年,一层比一层粗。 */
private enum class ViewMode { DAY, MONTH, YEAR }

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
                    var mode by remember { mutableStateOf(ViewMode.DAY) }
                    var currentDate by remember { mutableStateOf(LocalDate.now()) }
                    var currentMonth by remember { mutableStateOf(YearMonth.now()) }
                    var currentYear by remember { mutableStateOf(LocalDate.now().year) }

                    // 返回键沿着层级往回退:年 → 月 → 日 → 退出
                    BackHandler(enabled = mode == ViewMode.YEAR) { mode = ViewMode.MONTH }
                    BackHandler(enabled = mode == ViewMode.MONTH) { mode = ViewMode.DAY }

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

                    when (mode) {
                        ViewMode.DAY -> DayScreen(
                            date = currentDate,
                            flipResetSignal = flipResetSignal.value,
                            onLongPressDate = { openMonth() },
                            onJumpToToday = { currentDate = LocalDate.now() },
                            onRequestExport = { passphrase ->
                                pendingPassphrase = passphrase
                                // 文件选择器会让本页进入后台,这一次不要上锁
                                skipNextLock = true
                                exportLauncher.launch(Backup.suggestFileName())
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
                    }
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
