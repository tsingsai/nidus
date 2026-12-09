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
import androidx.compose.foundation.layout.height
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
import com.nidus.app.ui.common.bodyLineHeight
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
        back = { NoteBackInfoRow(note) },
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
fun NoteBackInfoRow(note: Note) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val labelStyle = MaterialTheme.typography.labelSmall

    // 背面**不写时间** —— 创建和最后编辑各是什么时候,编辑记录里都有,
    // 挤在这一行只会让右边那几个格子离得远。
    // 现在这条和待办、纪念共用同一套右侧三格:×N ｜ 字数 ｜ 灰块。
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
        // 记事背面左边没有专属信息,直接推到右边那一组
        Spacer(Modifier.weight(1f))

        // 右端固定三格:**×N ｜ 字数 ｜ 灰块**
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
        Spacer(Modifier.size(BubbleMetrics.SlotGap))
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
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Bottom,
        ) {
            // 折叠时只露**一行**,「展开」贴在那一行末尾 —— 一眼扫过,不被长文挡住
            Text(
                text = note.content,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f, fill = false),
                maxLines = if (expanded) Int.MAX_VALUE else 1,
            // 省略号表示"还有内容没显示完",胶囊表示"点我" —— 两件事,不重复
            overflow = TextOverflow.Ellipsis,
                onTextLayout = { result ->
                    // 被截断过 = 原文一行装不下。展开时不要更新,否则收起后标记会消失
                    if (!expanded) hasOverflow = result.hasVisualOverflow
                },
            )
        // **展开中永远显示胶囊**:翻到背面再翻回来时,hasOverflow 这个局部状态会被丢掉,
        // 而展开状态下 onTextLayout 又不更新它 —— 只靠 hasOverflow 的话就再也收不起来了
        if (hasOverflow || expanded) {
                Spacer(Modifier.size(6.dp))
                // 小胶囊:淡底 + 超出文字的点击范围,免得难点
                Text(
                    text = if (expanded) "收起" else "展开",
                    style = MaterialTheme.typography.labelSmall,
                    color = muted,
                    modifier = Modifier
                        // 钉成一行正文的高度:胶囊不能比正文高,否则这一行会被它撑起来
                        .height(bodyLineHeight())
                        .clip(RoundedCornerShape(BubbleMetrics.ChipCorner))
                        .clickable(onClick = onToggleExpand)
                        .background(
                            muted.copy(alpha = 0.10f),
                            RoundedCornerShape(BubbleMetrics.ChipCorner),
                        )
                        // 上下不留内边距:胶囊不能把这一行撑高,否则气泡正面就不等高了
                        .padding(horizontal = BubbleMetrics.ChipPadH),
                )
            }
        }
        if (actions != null) {
            Spacer(Modifier.size(2.dp))
            actions()
        }
    }
}
