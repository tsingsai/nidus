package com.nidus.app

import android.os.Bundle
import androidx.activity.ComponentActivity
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
import com.nidus.app.ui.theme.NidusTheme
import java.time.LocalDate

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
                    // 当前正在看哪一天。现在只有"今天"这一个入口;
                    // 以后月视图点某天,就改这里的值。
                    var currentDate by remember { mutableStateOf(LocalDate.now()) }

                    DayScreen(
                        date = currentDate,
                        flipResetSignal = flipResetSignal.value,
                        onJumpToToday = { currentDate = LocalDate.now() },
                    )
                }
            }
        }
    }

    override fun onStop() {
        super.onStop()
        flipResetSignal.value += 1
    }
}
