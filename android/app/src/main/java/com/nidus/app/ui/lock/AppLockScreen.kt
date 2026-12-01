package com.nidus.app.ui.lock

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import com.nidus.app.ui.common.canUseBiometric
import com.nidus.app.ui.common.promptBiometric

/**
 * 全屏锁屏页。启动 App 和从后台回来时都走这里。
 *
 * 进页面就自动弹一次指纹;用户取消后停在页面上,可以点按钮重试。
 *
 * **设备上没有可用的指纹时直接放行** —— 现在的取舍是不把用户锁在门外。
 * 这一条以后要改成"回退到系统密码",见交接文件。
 */
@Composable
fun AppLockScreen(onUnlocked: () -> Unit) {
    val context = LocalContext.current
    val activity = context as? FragmentActivity

    // 自动弹一次
    LaunchedEffect(Unit) {
        if (activity == null || !canUseBiometric(context)) {
            onUnlocked()
            return@LaunchedEffect
        }
        promptBiometric(
            activity = activity,
            title = "Nidus",
            subtitle = "验证指纹后进入",
            onSuccess = onUnlocked,
            onFail = { /* 停在锁屏页,等用户点重试 */ },
        )
    }

    Surface(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = "Nidus",
                style = MaterialTheme.typography.headlineMedium,
            )
            Spacer(Modifier.size(40.dp))

            if (activity == null || !canUseBiometric(context)) {
                Text(
                    text = "此设备没有可用的指纹",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                var retry by remember { mutableStateOf(0) }
                // retry 变化时重新弹一次
                LaunchedEffect(retry) {
                    if (retry > 0) {
                        promptBiometric(
                            activity = activity,
                            title = "Nidus",
                            subtitle = "验证指纹后进入",
                            onSuccess = onUnlocked,
                            onFail = { },
                        )
                    }
                }
                Button(onClick = { retry += 1 }) {
                    Text(text = "验证指纹")
                }
            }
        }
    }
}
