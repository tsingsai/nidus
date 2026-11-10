package com.nidus.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.nidus.app.ui.DayScreen
import com.nidus.app.ui.MonthScreen
import com.nidus.app.ui.theme.NidusTheme
import java.time.LocalDate
import java.time.YearMonth

class MainActivity : ComponentActivity() {

    /**
     * 每切到后台一次,这个值 +1。
     * DayScreen 依赖它:值一变,所有气泡回到背面。
     */
    private val flipResetSignal = mutableStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            NidusTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    // 正在看哪一天
                    var currentDate by remember { mutableStateOf(LocalDate.now()) }
                    // 是否处在月视图
                    var showingMonth by remember { mutableStateOf(false) }
                    // 月视图正在看哪个月
                    var currentMonth by remember { mutableStateOf(YearMonth.now()) }

                    // 在月视图里按返回:回到日视图,而不是退出 App
                    BackHandler(enabled = showingMonth) { showingMonth = false }

                    if (showingMonth) {
                        MonthScreen(
                            month = currentMonth,
                            onPrevMonth = { currentMonth = currentMonth.minusMonths(1) },
                            onNextMonth = { currentMonth = currentMonth.plusMonths(1) },
                            onSelectDay = { day ->
                                currentDate = day
                                showingMonth = false
                            },
                            onJumpToToday = {
                                currentDate = LocalDate.now()
                                currentMonth = YearMonth.now()
                                showingMonth = false
                            },
                        )
                    } else {
                        DayScreen(
                            date = currentDate,
                            flipResetSignal = flipResetSignal.value,
                            onLongPressDate = {
                                currentMonth = YearMonth.from(currentDate)
                                showingMonth = true
                            },
                            onJumpToToday = { currentDate = LocalDate.now() },
                        )
                    }
                }
            }
        }
    }

    override fun onStop() {
        super.onStop()
        flipResetSignal.value += 1
    }
}
