package com.nidus.app.ui.note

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
import java.time.Duration
import java.time.format.DateTimeFormatter
import com.nidus.app.ui.common.Bubble
import com.nidus.app.ui.common.BubbleMetrics
import com.nidus.app.ui.model.Note

private val TIME_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss")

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
    /** 背面画一个回形针(回收站里用)。暂时只画,点了不响应。 */
    showClip: Boolean = false,
    /** 正面下方额外的按钮(回收站用它放「恢复」「彻底删除」)。 */
    frontActions: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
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
        with(localDensity) { BubbleMetrics.PadH.toPx() } + frontLabel
    }

    val bandRightInsetPx = remember(textMeasurer, labelStyle, localDensity) {
        val countWidth = textMeasurer
            .measure(AnnotatedString("0000"), labelStyle)
            .size.width.toFloat()
        with(localDensity) {
            BubbleMetrics.PadH.toPx() +
                (BubbleMetrics.BlockW * 3 +
                    BubbleMetrics.BlockGap * 2 +
                    BubbleMetrics.SlotGap).toPx() +
                countWidth
        }
    }

    Bubble(
        flipped = flipped,
        highlighted = highlighted,
        dimmed = dimmed,
        onTap = onToggle,
        onLongPressStart = { position ->
            // 正面:长按出圆环;背面:长按打开编辑记录
            if (flipped) onRingStart(position) else onLongPressBack()
        },
        onLongPressMove = onRingMove,
        onLongPressEnd = onRingEnd,
        onLongPressCancel = onRingCancel,
        // 正面只认中间那段(按到两侧的文字上不算);背面整条都可以
        longPressFilter = { offset, size ->
            if (flipped) {
                val rightPx = size.width - bandRightInsetPx
                offset.x >= bandLeftPx && offset.x <= rightPx
            } else {
                true
            }
        },
        back = { NoteBackInfoRow(note, showClip) },
        front = {
            FrontFace(
                note = note,
                expanded = expanded,
                onToggleExpand = onToggleExpand,
                actions = frontActions,
            )
        },
        modifier = modifier,
    )
}

/**
 * 气泡背面的那一行信息:创建时间 · 最近保存时间 · ×N · 字数 · 三个遮蔽方块。
 *
 * 单独抽出来,是为了让**回收站里的记事**复用同一段代码 ——
 * 两边各写一遍"看起来一样"的布局,迟早会走样。
 */
@Composable
fun NoteBackInfoRow(note: Note, showClip: Boolean = false) {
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

    // ×N 和字数各留一个固定宽度的槽 —— 和待办、纪念同一套。
    // 不留的话,`×3` 和 `×12` 会把后面的「字数」「灰块」挤歪。
    val editSlot = remember(measurer, labelStyle, density) {
        with(density) { measurer.measure(AnnotatedString("×99"), labelStyle).size.width.toDp() }
    }
    val countSlot = remember(measurer, labelStyle, density) {
        with(density) { measurer.measure(AnnotatedString("0000"), labelStyle).size.width.toDp() }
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
        Spacer(Modifier.size(BubbleMetrics.SlotGap))
        Text(
            text = note.savedAt.format(TIME_FORMATTER),
            style = timeStyle,
            color = muted,
        )
        // 车位:×N(没改过就空着,但占位)
        Spacer(Modifier.size(BubbleMetrics.SlotGap))
        Box(Modifier.width(editSlot)) {
            if (note.editCount > 0) {
                // 显示的是**第几版**(含最初那一版):改过 1 次 = ×2。
                Text(
                    text = "×${note.editCount + 1}",
                    style = labelStyle,
                    color = muted,
                )
            }
        }
        Spacer(Modifier.weight(1f))
        if (showClip) {
            // 回形针:表示它和某一天的页面有关。点了暂时不响应。
            Text(
                text = "📎",
                style = labelStyle,
                color = muted,
            )
            Spacer(Modifier.size(BubbleMetrics.SlotGap))
        }
        // 车位:字数
        Box(Modifier.width(countSlot), contentAlignment = Alignment.CenterEnd) {
            Text(
                text = charCount(note.content).toString(),
                style = labelStyle,
                color = muted,
            )
        }
        Spacer(Modifier.size(BubbleMetrics.SlotGap))
        MaskBlocks()
    }
}

/**
 * 气泡背面右端那三个灰方块。
 *
 * 记事、回收站、待办都用它 —— 抽出来是为了三处**同一段代码**,
 * 不至于哪天改了一个,别的还是旧样子。
 */
@Composable
fun MaskBlocks() {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Row(horizontalArrangement = Arrangement.spacedBy(BubbleMetrics.BlockGap)) {
        repeat(3) {
            Box(
                Modifier
                    .size(width = BubbleMetrics.BlockW, height = BubbleMetrics.BlockH)
                    .clip(RoundedCornerShape(3.dp))
                    .background(muted.copy(alpha = 0.28f))
            )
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
    // 每一版的用时累加,不是"首尾相减" —— 中间不写东西的时间不算
    val seconds = note.activeSeconds
    val muted = MaterialTheme.colorScheme.onSurfaceVariant

    // 这段正文是不是超过两行(排完版才知道,所以靠 hasVisualOverflow 判断)
    var hasOverflow by remember(note.id) { mutableStateOf(false) }

    Column(Modifier.fillMaxWidth()) {
        Text(
            text = "思考已完成，用时 $seconds 秒",
            style = MaterialTheme.typography.labelSmall,
            color = muted,
        )
        Spacer(Modifier.size(BubbleMetrics.MetaGap))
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
                        .clip(RoundedCornerShape(BubbleMetrics.ChipCorner))
                        .clickable(onClick = onToggleExpand)
                        .background(
                            muted.copy(alpha = 0.10f),
                            RoundedCornerShape(BubbleMetrics.ChipCorner),
                        )
                        .padding(
                            horizontal = BubbleMetrics.ChipPadH,
                            vertical = BubbleMetrics.ChipPadV,
                        ),
                )
            }
        }
        if (actions != null) {
            Spacer(Modifier.size(2.dp))
            actions()
        }
    }
}
