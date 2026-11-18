package com.nidus.app.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nidus.app.ui.model.Note
import java.time.Duration
import java.time.format.DateTimeFormatter

private val TIME_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss")

/** 气泡左右内边距,和 Box 的 padding 保持一致。 */
private val BUBBLE_PADDING = 16.dp

/** 字数与三个方块之间的间距。 */
private val COUNT_GAP = 8.dp

/** 三个方块的尺寸与间距(和 BackFace 里的写法保持一致)。 */
private val BLOCK_WIDTH = 16.dp
private val BLOCK_HEIGHT = 11.dp
private val BLOCK_GAP = 4.dp

/**
 * 字数:非空白字符数。
 *
 * 用 Unicode 码点计,不是字节,也不是 UTF-16 单元 —— 这样汉字和英文都是 1 个字符。
 * 空格、换行不算。
 * 副作用:部分 emoji 由多个码点组成(如 👨‍👩‍👧),会被算成好几个字符。
 */
private fun charCount(text: String): Int {
    var count = 0
    var i = 0
    while (i < text.length) {
        val codePoint = text.codePointAt(i)
        if (!Character.isWhitespace(codePoint)) count++
        i += Character.charCount(codePoint)
    }
    return count
}

/**
 * 一条记事的气泡。
 *
 * 交互:
 *   点击            → 翻盖
 *   长按后拖动      → 打开圆环菜单(位置由外部换算并绘制)
 *
 * 视觉:
 *   [highlighted]  表示"这条正在被操作":保持加深,并略微放大
 *   [dimmed]       表示"别的条正在被操作":淡出
 */
@Composable
fun NoteBubble(
    note: Note,
    flipped: Boolean,
    highlighted: Boolean,
    dimmed: Boolean,
    onToggle: () -> Unit,
    onRingStart: (Offset) -> Unit,
    onRingMove: (Offset) -> Unit,
    onRingEnd: () -> Unit,
    onRingCancel: () -> Unit,
    onLongPressBack: () -> Unit,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    /** 正面下方额外的按钮(回收站用它放「恢复」「彻底删除」)。 */
    frontActions: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val rotation: Float by animateFloatAsState(
        targetValue = if (flipped) 180f else 0f,
        animationSpec = tween(durationMillis = 260),
        label = "note-flip",
    )
    val scale: Float by animateFloatAsState(
        targetValue = if (highlighted) 1.03f else 1f,
        animationSpec = tween(durationMillis = 160),
        label = "note-scale",
    )
    val background by animateColorAsState(
        targetValue = if (highlighted) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceVariant
        },
        animationSpec = tween(durationMillis = 160),
        label = "note-bg",
    )

    // 用来把气泡内的坐标换算成屏幕坐标,圆环要画在屏幕上
    val coordinates = remember { mutableStateOf<LayoutCoordinates?>(null) }
    val toRoot: (Offset) -> Offset = { local ->
        coordinates.value?.localToRoot(local) ?: local
    }

    // 手势块只在首次组合时创建一次,直接抓参数会拿到旧值。
    // rememberUpdatedState 保证回调里读到的永远是最新的那一份。
    val currentOnToggle by rememberUpdatedState(onToggle)
    val currentOnRingStart by rememberUpdatedState(onRingStart)
    val currentOnRingMove by rememberUpdatedState(onRingMove)
    val currentOnRingEnd by rememberUpdatedState(onRingEnd)
    val currentOnRingCancel by rememberUpdatedState(onRingCancel)
    val currentOnLongPressBack by rememberUpdatedState(onLongPressBack)
    val currentFlipped by rememberUpdatedState(flipped)

    // 触发区的两条界限:按**真实字号**量出来,不写死 dp。
    // 系统字体变大、换字体、换手机,量出来的宽度都会跟着变。
    val textMeasurer = rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelSmall
    val localDensity = LocalDensity.current

    val bandLeftPx = remember(textMeasurer, labelStyle, localDensity) {
        // 左界限 =「思考已完成，用时」这几个字的右边缘(连同左内边距)
        val frontLabel = textMeasurer
            .measure(AnnotatedString("思考已完成，用时"), labelStyle)
            .size.width.toFloat()
        with(localDensity) { BUBBLE_PADDING.toPx() } + frontLabel
    }

    val bandRightInsetPx = remember(textMeasurer, labelStyle, localDensity) {
        val countWidth = textMeasurer
            .measure(AnnotatedString("0000"), labelStyle)
            .size.width.toFloat()
        with(localDensity) {
            BUBBLE_PADDING.toPx() +
                (BLOCK_WIDTH * 3 + BLOCK_GAP * 2 + COUNT_GAP).toPx() +
                countWidth
        }
    }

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
            .clip(RoundedCornerShape(14.dp))
            .background(background)
            .pointerInput(note.id) {
                detectTapGestures(
                    onTap = { currentOnToggle() },
                    // 长按交给下面的拖动手势;这里给个空实现,避免长按又被当成点击
                    onLongPress = { },
                )
            }
            .pointerInput(note.id, bandLeftPx, bandRightInsetPx) {
                // 只有落在两条界限之间才认这次长按;按到两侧的文字上不算
                var active = false
                detectDragGesturesAfterLongPress(
                    onDragStart = { offset ->
                        if (currentFlipped) {
                            // 正面:只有两条界限之间那段算触发区,长按出圆环
                            val rightPx = size.width - bandRightInsetPx
                            active = offset.x >= bandLeftPx && offset.x <= rightPx
                            if (active) currentOnRingStart(toRoot(offset))
                        } else {
                            // 背面:整条气泡都能长按,打开编辑记录
                            active = false
                            currentOnLongPressBack()
                        }
                    },
                    onDrag = { change, _ ->
                        if (active) currentOnRingMove(toRoot(change.position))
                    },
                    onDragEnd = {
                        if (active) currentOnRingEnd()
                        active = false
                    },
                    onDragCancel = {
                        if (active) currentOnRingCancel()
                        active = false
                    },
                )
            }
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        // 0~90 度时看到背面;超过 90 度翻到正面,再把内容自身转 180 度,避免镜像
        if (rotation <= 90f) {
            NoteBackInfoRow(note)
        } else {
            Box(Modifier.graphicsLayer { rotationX = 180f }) {
                FrontFace(
                    note = note,
                    expanded = expanded,
                    onToggleExpand = onToggleExpand,
                    actions = frontActions,
                )
            }
        }
    }
}

/**
 * 气泡背面的那一行信息:创建时间 · 最近保存时间 · ×N · 字数 · 三个遮蔽方块。
 *
 * 单独抽出来,是为了让**回收站里的记事**复用同一段代码 ——
 * 两边各写一遍"看起来一样"的布局,迟早会走样。
 */
@Composable
fun NoteBackInfoRow(note: Note) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val labelStyle = MaterialTheme.typography.labelSmall

    // 数字开等宽(tnum),否则"15:11:08"和"20:49:22"宽度不同,列就对齐不了
    val timeStyle = remember(labelStyle) {
        labelStyle.copy(fontFeatureSettings = "tnum")
    }

    val timeColumn = remember(measurer, timeStyle, density) {
        with(density) {
            measurer.measure(AnnotatedString("00:00:00"), timeStyle).size.width.toDp()
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = note.createdAt.format(TIME_FORMATTER),
            style = timeStyle,
            color = muted,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.width(timeColumn),
        )
        // 间隔固定,不依赖空格宽度,这样每条记事的保存时间都在同一竖线上
        Spacer(Modifier.size(12.dp))
        Text(
            text = note.savedAt.format(TIME_FORMATTER),
            style = timeStyle,
            color = muted,
        )
        if (note.editCount > 0) {
            Spacer(Modifier.size(8.dp))
            // 显示的是**第几版**(含最初那一版):改过 1 次 = ×2。没改过就不显示。
            Text(
                text = "×${note.editCount + 1}",
                style = labelStyle,
                color = muted,
            )
        }
        Spacer(Modifier.weight(1f))
        Text(
            text = charCount(note.content).toString(),
            style = MaterialTheme.typography.labelSmall,
            color = muted,
        )
        Spacer(Modifier.size(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            repeat(3) {
                Box(
                    Modifier
                        .size(width = BLOCK_WIDTH, height = BLOCK_HEIGHT)
                        .clip(RoundedCornerShape(3.dp))
                        .background(muted.copy(alpha = 0.28f))
                )
            }
        }
    }
}

@Composable
private fun FrontFace(
    note: Note,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    actions: (@Composable () -> Unit)? = null,
) {
    val seconds = Duration.between(note.createdAt, note.savedAt).seconds
    val muted = MaterialTheme.colorScheme.onSurfaceVariant

    // 这段正文是不是超过两行(排完版才知道,所以靠 hasVisualOverflow 判断)
    var hasOverflow by remember(note.id) { mutableStateOf(false) }

    Column(Modifier.fillMaxWidth()) {
        Text(
            text = "思考已完成，用时 $seconds 秒",
            style = MaterialTheme.typography.labelSmall,
            color = muted,
        )
        Spacer(Modifier.size(6.dp))
        Text(
            text = note.content,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = if (expanded) Int.MAX_VALUE else 2,
            // 省略号表示"还有内容没显示完",胶囊表示"点我" —— 两件事,不重复
            overflow = TextOverflow.Ellipsis,
            onTextLayout = { result ->
                // 被截断过 = 原文两行装不下。展开时不要更新,否则收起后标记会消失
                if (!expanded) hasOverflow = result.hasVisualOverflow
            },
        )
        if (hasOverflow) {
            Spacer(Modifier.size(2.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                // 小胶囊:淡底 + 超出文字的点击范围,免得难点
                Text(
                    text = if (expanded) "收起" else "展开",
                    style = MaterialTheme.typography.labelSmall,
                    color = muted,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable(onClick = onToggleExpand)
                        .background(muted.copy(alpha = 0.10f), RoundedCornerShape(6.dp))
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                )
            }
        }
        if (actions != null) {
            Spacer(Modifier.size(2.dp))
            actions()
        }
    }
}
