package com.nidus.app.ui.todo

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.runtime.produceState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.background
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import com.nidus.app.ui.common.Bubble
import com.nidus.app.ui.common.BubbleMetaRow
import com.nidus.app.ui.common.BubbleMetrics
import com.nidus.app.ui.common.bodyLineHeight
import com.nidus.app.ui.common.shortDate
import com.nidus.app.ui.note.MaskBlocks
import com.nidus.app.ui.model.Todo
import com.nidus.app.ui.common.todoCountdown

private val TODO_STAMP: DateTimeFormatter = DateTimeFormatter.ofPattern("M月d日 HH:mm:ss")

/**
 * 待办的气泡。
 *
 * 外壳(翻转、圆角、底色、手势)直接用 [Bubble] —— 和记事气泡是**同一段代码**,
 * 所以形状、动画、手感完全一致。这里只决定里面放什么:
 *   背面 —— 创建时间 · 还剩多久 · 📎
 *   正面 —— □/☑ + 待办那句话
 */
@Composable
fun TodoBubble(
    todo: Todo,
    flipped: Boolean,
    highlighted: Boolean,
    dimmed: Boolean,
    onToggleFlip: () -> Unit,
    onLongPressBack: () -> Unit,
    onRingStart: (Offset) -> Unit,
    onRingMove: (Offset) -> Unit,
    onRingEnd: () -> Unit,
    onRingCancel: () -> Unit,
    /** 正面下方的额外按钮(回收站用它放「恢复」「彻底删除」)。 */
    frontActions: (@Composable () -> Unit)? = null,
    /** 正文是否展开。和记事共用同一套:折叠只露一行,所有气泡正面等高。 */
    expanded: Boolean = false,
    onToggleExpand: () -> Unit = {},
) {
    // 剩余时间要自己走 —— 背面的"3 小时 12 分 05 秒"如果只算一次,就永远是那个数
    val now by produceState(initialValue = LocalDateTime.now()) {
        while (true) {
            delay(1000)
            value = LocalDateTime.now()
        }
    }

    Bubble(
        flipped = flipped,
        highlighted = highlighted,
        dimmed = dimmed,
        onTap = onToggleFlip,
        // 和记事一样:正面长按出圆环,背面长按看修改记录
        onLongPressStart = { position ->
            if (flipped) onRingStart(position) else onLongPressBack()
        },
        onLongPressMove = onRingMove,
        onLongPressEnd = onRingEnd,
        onLongPressCancel = onRingCancel,
        // 和记事一样只认中间那段:圆环弹出来时左右要能露出来,不被手指挡住。
        // 待办正面两侧没有信息,所以用中间 25%~75% 这个几何区间就够。
        longPressFilter = { offset, size ->
            if (flipped) {
                offset.x >= size.width * 0.25f && offset.x <= size.width * 0.75f
            } else {
                true
            }
        },
        back = { TodoBack(todo, now) },
        front = { TodoFront(todo, now, frontActions, expanded, onToggleExpand) },
    )
}

@Composable
private fun TodoBack(todo: Todo, now: LocalDateTime) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val labelStyle = MaterialTheme.typography.labelSmall

    // 背面是一条被切成若干**固定车位**的行:每个槽宽度不随内容有无而变,
    // 这样不同待办之间的列能对齐 —— 有 ×N 的、没 ×N 的、已完成的,位置都对得上。
    val editSlot = remember(measurer, labelStyle, density) {
        with(density) { measurer.measure(AnnotatedString("×99"), labelStyle).size.width.toDp() }
    }
    val doneSlot = remember(measurer, labelStyle, density) {
        with(density) { measurer.measure(AnnotatedString("已完成"), labelStyle).size.width.toDp() }
    }
    val countSlot = remember(measurer, labelStyle, density) {
        with(density) { measurer.measure(AnnotatedString("0000"), labelStyle).size.width.toDp() }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 左边空着 —— 以后放链接。到期的精确时刻在正面已有,
        // 真的要知道具体哪一刻,长按背面进编辑记录里看。
        Spacer(Modifier.weight(1f))

        // 「已完成」放在右端那一组的最左边 —— 从右边算位置,跨行一定对齐
        Box(Modifier.width(doneSlot)) {
            if (todo.done) {
                Text(
                    text = "已完成",
                    style = labelStyle,
                    color = muted,
                )
            }
        }
        Spacer(Modifier.size(BubbleMetrics.SlotGap))

        // 右端固定三格:**×N ｜ 字数 ｜ 灰块**,所有气泡从右往左都是这个次序
        Box(Modifier.width(editSlot)) {
            if (todo.versions > 1) {
                Text(
                    text = "×${todo.versions}",
                    style = labelStyle,
                    color = muted,
                )
            }
        }
        Spacer(Modifier.size(BubbleMetrics.SlotGap))

        // 车位四:字数
        Box(Modifier.width(countSlot), contentAlignment = Alignment.CenterEnd) {
            Text(
                text = todo.text.length.toString(),
                style = labelStyle,
                color = muted,
            )
        }
        Spacer(Modifier.size(BubbleMetrics.SlotGap))

        // 车位五:三个灰方块
        MaskBlocks()
    }
}


@Composable
private fun TodoFront(
    todo: Todo,
    now: LocalDateTime,
    actions: (@Composable () -> Unit)? = null,
    expanded: Boolean = false,
    onToggleExpand: () -> Unit = {},
) {
    Column(Modifier.fillMaxWidth()) {
        // 和记事正面同构:一小行元信息 + 正文。
        // 这里只放"还剩多久",具体的年月日时分秒在背面 —— 两个都放会没有重点。
        val remaining = if (todo.done) null else todoCountdown(todo.due, now)
        if (remaining != null) {
            // 日期 ｜ 倒计时。**不写「到期」** —— 待办本来就是"到期"的意思,
            // 那两个字不提供任何新信息。
            BubbleMetaRow(
                date = todo.due?.let { shortDate(it.toLocalDate()) }.orEmpty(),
                label = null,
                trailing = remaining,
            )
            Spacer(Modifier.size(BubbleMetrics.MetaGap))
        }
        var hasOverflow by remember(todo.id) { mutableStateOf(false) }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Bottom,
        ) {
            Text(
                text = todo.text,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f, fill = false),
                maxLines = if (expanded) Int.MAX_VALUE else 1,
                overflow = TextOverflow.Ellipsis,
                onTextLayout = { result ->
                    if (!expanded) hasOverflow = result.hasVisualOverflow
                },
            )
            if (hasOverflow || expanded) {
                Spacer(Modifier.size(6.dp))
                Text(
                    text = if (expanded) "收起" else "展开",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        // 钉成一行正文的高度:胶囊不能比正文高,否则这一行会被它撑起来
                        .height(bodyLineHeight())
                        .clip(RoundedCornerShape(BubbleMetrics.ChipCorner))
                        .clickable(onClick = onToggleExpand)
                        .background(
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.10f),
                            RoundedCornerShape(BubbleMetrics.ChipCorner),
                        )
                        // 只留横向内边距:胶囊不能把这一行撑高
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
