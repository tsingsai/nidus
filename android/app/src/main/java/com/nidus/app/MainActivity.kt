package com.nidus.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import com.nidus.app.ui.DayScreen
import com.nidus.app.ui.theme.NidusTheme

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
                    DayScreen(flipResetSignal = flipResetSignal.value)
                }
            }
        }
    }

    override fun onStop() {
        super.onStop()
        flipResetSignal.value += 1
    }
}
