package com.nidus.app.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

private val BASE_SIZE = 56.dp
private val END_RADIUS = 14.dp

/** 底部圆按钮的直径。别处要给它让位置时用这个,不要另写一个数。 */
val BOTTOM_BUTTON_SIZE: Dp = BASE_SIZE

/** 圆按钮离屏幕边缘的内边距。 */
val BOTTOM_BUTTON_MARGIN = 16.dp

/**
 * 屏幕底部的圆按钮。
 *
 * 日视图的「回收」、回收站的「退出」、右下角的 `+` / `今`,**全部用这一个组件**。
 *
 * 两个额外的能力,都是可选的:
 *   [onLongPress] 长按(右下角用来整体翻面)
 *   [searchable]  按住向右拖,圆按钮被拉长成搜索框,拖满约 1/3 屏宽时震动;
 *                 松手进搜索,没拖满就弹回
 *
 * 拉长只是宽度和圆角在变 —— 外观、尺寸、内边距仍由同一段代码决定。
 */
@Composable
fun BottomCircleButton(
    text: String,
    fontSize: TextUnit,
    dimmed: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongPress: (() -> Unit)? = null,
    /** 为真时长按会**连续触发**:先等 500ms 触发第一下,之后每秒一下,不用松手。 */
    repeatWhileHeld: Boolean = false,
    searchable: Boolean = false,
    /** 拖动拉长时,框里显示的字(比如「记事搜索」)。拖完就不显示了。 */
    searchHint: String? = null,
    onOpenSearch: (() -> Unit)? = null,
    vibrate: () -> Unit = {},
) {
    val currentOnClick by rememberUpdatedState(onClick)
    val currentOnLongPress by rememberUpdatedState(onLongPress)
    val currentOnOpenSearch by rememberUpdatedState(onOpenSearch)
    val currentVibrate by rememberUpdatedState(vibrate)

    val screenWidth = LocalConfiguration.current.screenWidthDp.dp
    // 从按钮左边缘算起,手指向右移动约 1/3 屏宽算"到位"
    val targetWidth: Dp = screenWidth / 3f

    var progress by remember { mutableStateOf(0f) }
    var atEnd by remember { mutableStateOf(false) }
    // 手指是否按在按钮上
    var held by remember { mutableStateOf(false) }
    // 这一次按压有没有触发过长按 —— 触发过的,松手不能再算点击
    var longFired by remember { mutableStateOf(false) }

    /**
     * 按住不放时**自动连续触发**。
     *
     * 节奏:500ms 第一下 -> 再 1s 第二下 -> 之后每 500ms 一下。
     * 松手后重新按下,从这个节奏的开头再来一遍。
     */
    LaunchedEffect(held, repeatWhileHeld) {
        if (!held || !repeatWhileHeld || onLongPress == null) return@LaunchedEffect
        // 节奏:第一下 500ms,之后每 1.5 秒一下 —— 给眼睛留出看清翻转的时间
        delay(500)
        longFired = true
        currentOnLongPress?.invoke()
        while (true) {
            delay(1500)
            currentOnLongPress?.invoke()
        }
    }

    // 停在终点不动时,每 500ms 再震一次,提醒"按够了,可以松手"
    LaunchedEffect(atEnd) {
        while (atEnd) {
            currentVibrate()
            delay(500)
        }
    }

    val height = BASE_SIZE
    val width = lerp(BASE_SIZE, targetWidth, progress)
    val radius = lerp(BASE_SIZE / 2, END_RADIUS, progress)

    val gesture = if (searchable) {
        Modifier.pointerInput(searchable) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val touchSlop = viewConfiguration.touchSlop
                var dragging = false
                var reached = false
                var finished = false

                while (!finished) {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (!change.pressed) {
                        finished = true
                        break
                    }
                    val dx = change.position.x - down.position.x
                    if (dx > touchSlop) dragging = true
                    if (dragging) {
                        val next = (dx / targetWidth.toPx()).coerceIn(0f, 1f)
                        progress = next
                        atEnd = next >= 1f
                        // 松手那一瞬的位置说了算:拖到够远再拖回来,就不该算进入搜索
                        reached = next >= 1f
                        change.consume()
                    }
                }

                progress = 0f
                atEnd = false

                when {
                    // 拖满并松手 → 进搜索
                    dragging && reached -> currentOnOpenSearch?.invoke()
                    // 没拖动过 → 当成点击
                    !dragging -> currentOnClick()
                    // 拖了但没拉满 → 什么都不做,已经弹回
                    else -> Unit
                }
            }
        }
    } else if (repeatWhileHeld && onLongPress != null) {
        // 连续触发模式:自己跟踪"按下 / 抬起",长按交给上面的 LaunchedEffect
        Modifier.pointerInput(Unit) {
            detectTapGestures(
                onTap = { if (!longFired) currentOnClick() },
                onPress = {
                    longFired = false
                    held = true
                    tryAwaitRelease()
                    held = false
                },
            )
        }
    } else {
        Modifier.pointerInput(Unit) {
            detectTapGestures(
                onTap = { currentOnClick() },
                // 没有长按动作时也给个空实现:否则长按会被当成一次点击
                onLongPress = { currentOnLongPress?.invoke() },
            )
        }
    }

    Box(
        modifier = modifier
            .size(width = width, height = height)
            .shadow(6.dp, RoundedCornerShape(radius))
            .clip(RoundedCornerShape(radius))
            .background(MaterialTheme.colorScheme.primaryContainer)
            .alpha(if (dimmed) 0.32f else 1f)
            .then(gesture),
        contentAlignment = Alignment.Center,
    ) {
        // 拖动时文字淡出,放大镜淡入
        Text(
            text = text,
            fontSize = fontSize,
            modifier = Modifier.alpha((1f - progress * 2f).coerceIn(0f, 1f)),
        )
        // 拖动过程中:左边写出"在搜什么",右边是放大镜;松手进了搜索页就不再显示
        if (progress > 0f && searchHint != null) {
            Text(
                text = searchHint,
                fontSize = 13.sp,
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = 16.dp)
                    .alpha(progress),
            )
        }
        if (progress > 0f) {
            Text(
                text = "⌕",
                fontSize = 18.sp,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 16.dp)
                    .alpha(progress),
            )
        }
    }
}
