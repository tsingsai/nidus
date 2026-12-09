package com.nidus.app.ui.common

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp

/**
 * 气泡的外壳。
 *
 * 负责所有气泡**共有的东西**:上下翻转、选中放大、未选中淡出、圆角底色、
 * 点击和长按拖动的识别。
 *
 * 记事气泡、回收站气泡、搜索里的气泡、待办气泡 —— **全部用这一个**,
 * 各自只提供 [back] 和 [front] 两块内容。这样它们的形状、动画、手感天然一致。
 *
 * [longPressFilter] 用来限制长按的触发范围(记事气泡只认中间那段);
 * 返回 false 时这次长按不算。
 */
@Composable
fun Bubble(
    flipped: Boolean,
    highlighted: Boolean,
    dimmed: Boolean,
    onTap: () -> Unit,
    onLongPressStart: (Offset) -> Unit,
    onLongPressMove: (Offset) -> Unit,
    onLongPressEnd: () -> Unit,
    onLongPressCancel: () -> Unit,
    modifier: Modifier = Modifier,
    longPressFilter: ((Offset, IntSize) -> Boolean)? = null,
    back: @Composable () -> Unit,
    front: @Composable () -> Unit,
) {
    val rotation: Float by animateFloatAsState(
        targetValue = if (flipped) 180f else 0f,
        animationSpec = tween(durationMillis = 260),
        label = "bubble-flip",
    )
    val scale: Float by animateFloatAsState(
        targetValue = if (highlighted) 1.03f else 1f,
        animationSpec = tween(durationMillis = 160),
        label = "bubble-scale",
    )
    val background: androidx.compose.ui.graphics.Color by animateColorAsState(
        targetValue = if (highlighted) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceVariant
        },
        animationSpec = tween(durationMillis = 160),
        label = "bubble-bg",
    )

    val coordinates = remember { mutableStateOf<LayoutCoordinates?>(null) }
    val toRoot: (Offset) -> Offset = { local ->
        coordinates.value?.localToRoot(local) ?: local
    }

    val currentOnTap by rememberUpdatedState(onTap)
    val currentOnStart by rememberUpdatedState(onLongPressStart)
    val currentOnMove by rememberUpdatedState(onLongPressMove)
    val currentOnEnd by rememberUpdatedState(onLongPressEnd)
    val currentOnCancel by rememberUpdatedState(onLongPressCancel)
    val currentFilter by rememberUpdatedState(longPressFilter)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                rotationX = rotation
                cameraDistance = 16f * density
                scaleX = scale
                scaleY = scale
            }
            .alpha(if (dimmed) 0.32f else 1f)
            .onGloballyPositioned { coordinates.value = it }
            .clip(RoundedCornerShape(BubbleMetrics.Corner))
            .background(background)
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { currentOnTap() },
                    // 长按交给下面的拖动手势;这里给空实现,避免长按被当成点击
                    onLongPress = { },
                )
            }
            .pointerInput(Unit) {
                var active = false
                detectDragGesturesAfterLongPress(
                    onDragStart = { offset ->
                        val filter = currentFilter
                        active = filter == null || filter(offset, size)
                        if (active) currentOnStart(toRoot(offset))
                    },
                    onDrag = { change, _ ->
                        if (active) currentOnMove(toRoot(change.position))
                    },
                    onDragEnd = {
                        if (active) currentOnEnd()
                        active = false
                    },
                    onDragCancel = {
                        if (active) currentOnCancel()
                        active = false
                    },
                )
            }
            .padding(horizontal = BubbleMetrics.PadH, vertical = BubbleMetrics.PadV),
    ) {
        // 0~90 度看背面;超过 90 度看正面(正面自身再转 180 度,避免镜像)
        //
        // **两张面都量出来,取较高的那个当气泡高度。**
        // 只画一面的话,高度跟着这一面走 —— "有日期的待办"和"没日期的"高度不同,
        // 翻面就会缩。这里两面都摆出来量一遍、只摆放其中一面,高度恒定。
        SubcomposeLayout { constraints ->
            val backPlaceables = subcompose("back") { back() }
                .map { it.measure(constraints.copy(minHeight = 0)) }
            val frontPlaceables = subcompose("front") {
                Box(Modifier.graphicsLayer { rotationX = 180f }) { front() }
            }.map { it.measure(constraints.copy(minHeight = 0)) }

            val height = maxOf(
                backPlaceables.maxOfOrNull { it.height } ?: 0,
                frontPlaceables.maxOfOrNull { it.height } ?: 0,
            )
            layout(constraints.maxWidth, height) {
                if (rotation <= 90f) {
                    backPlaceables.forEach { it.place(0, (height - it.height) / 2) }
                } else {
                    frontPlaceables.forEach { it.place(0, (height - it.height) / 2) }
                }
            }
        }
    }
}
