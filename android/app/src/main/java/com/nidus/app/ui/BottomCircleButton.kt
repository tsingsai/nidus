package com.nidus.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp

/**
 * 屏幕底部的圆形按钮。
 *
 * 日视图的「回收」、回收站的「退出」、右下角的 `+` / `今`,
 * **全部用这一个组件** —— 对称和一致不能靠多处各写一遍。
 */
@Composable
fun BottomCircleButton(
    text: String,
    fontSize: TextUnit,
    dimmed: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongPress: (() -> Unit)? = null,
) {
    val currentOnClick by rememberUpdatedState(onClick)
    val currentOnLongPress by rememberUpdatedState(onLongPress)

    Box(
        modifier = modifier
            .size(56.dp)
            .shadow(6.dp, CircleShape)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primaryContainer)
            .alpha(if (dimmed) 0.32f else 1f)
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { currentOnClick() },
                    // 没有长按动作时也给个空实现:否则长按会被当成一次点击
                    onLongPress = { currentOnLongPress?.invoke() },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(text = text, fontSize = fontSize)
    }
}
