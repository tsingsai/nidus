package com.nidus.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nidus.app.ui.model.Memorial

/**
 * 碑的气泡。
 *
 * 外壳(翻转、圆角、底色、手势)用 [Bubble],和记事、待办是同一段代码。
 *
 * 正面 —— 碑的内容
 * 背面 —— 日期 ｜ ×N ｜ 周年 ｜ 字数 ｜ 三个灰块
 *
 * 背面的槽位和记事、待办是同一套模型(见规格 §6.5):每类信息占固定宽度,
 * 没有内容也留着位,这样几行之间的列才对得齐。
 */
@Composable
fun MemorialBubble(
    memorial: Memorial,
    /** 这一天一共有几条纪念。背面显示「N 条」。 */
    sameDayCount: Int,
    flipped: Boolean,
    highlighted: Boolean,
    dimmed: Boolean,
    thisYear: Int,
    onToggleFlip: () -> Unit,
    onLongPressBack: () -> Unit,
    onRingStart: (Offset) -> Unit,
    onRingMove: (Offset) -> Unit,
    onRingEnd: () -> Unit,
    onRingCancel: () -> Unit,
) {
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
        // 和记事、待办一样只认中间那段
        longPressFilter = { offset, size ->
            if (flipped) {
                offset.x >= size.width * 0.25f && offset.x <= size.width * 0.75f
            } else {
                true
            }
        },
        back = { MemorialBack(memorial, thisYear, sameDayCount) },
        front = { MemorialFront(memorial) },
    )
}

@Composable
private fun MemorialBack(memorial: Memorial, thisYear: Int, sameDayCount: Int) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val labelStyle = MaterialTheme.typography.labelSmall

    // 槽位和记事对齐:
    //   大时间(日期) │ 小时间的位置(第 N 年) │ ×N │ 字数 │ 灰框
    // 量完再加一点余量 —— 取整误差会让最后一个字被裁掉。
    val dateSlot = remember(measurer, labelStyle, density) {
        with(density) {
            measurer.measure(AnnotatedString("12月31日"), labelStyle).size.width.toDp() + 8.dp
        }
    }
    val yearSlot = remember(measurer, labelStyle, density) {
        with(density) {
            // 「第」+ 两个数字 + 「年」,只留数字本身的宽度,不留空白
            measurer.measure(AnnotatedString("第99年"), labelStyle).size.width.toDp()
        }
    }
    // ×N 那个槽在这里是「N 条」—— 说的是**这一天有几条纪念**,
    // 不是这一条改过几版。改过几版要进「这一日」里才看得到。
    val countSlotOfDay = remember(measurer, labelStyle, density) {
        with(density) { measurer.measure(AnnotatedString("99 条"), labelStyle).size.width.toDp() }
    }
    val countSlot = remember(measurer, labelStyle, density) {
        with(density) { measurer.measure(AnnotatedString("0000"), labelStyle).size.width.toDp() }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 车位一:大时间 —— 几月几日
        Text(
            text = "${memorial.month}月${memorial.day}日",
            style = labelStyle.copy(fontFeatureSettings = "tnum"),
            color = muted,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.width(dateSlot),
        )

        // 车位二:这一天有几条(1 条也显示)。
        // 第 N 年不放在背面 —— 它嵌在正面的分割线里(和编辑记录那样)。
        Spacer(Modifier.size(12.dp))
        Box(Modifier.width(countSlotOfDay)) {
            Text("$sameDayCount 条", style = labelStyle, color = muted)
        }

        Spacer(Modifier.weight(1f))

        // 车位四:字数
        Box(Modifier.width(countSlot), contentAlignment = Alignment.CenterEnd) {
            Text(memorial.content.length.toString(), style = labelStyle, color = muted)
        }
        Spacer(Modifier.size(8.dp))

        MaskBlocks()
    }
}

@Composable
private fun MemorialFront(memorial: Memorial) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    // 超过两行就折叠,和记事正面一样的处理
    var hasOverflow by remember(memorial.id) { mutableStateOf(false) }
    var expanded by remember(memorial.id) { mutableStateOf(false) }

    Column(Modifier.fillMaxWidth()) {
        Text(
            text = memorial.content,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = if (expanded) Int.MAX_VALUE else 2,
            overflow = TextOverflow.Ellipsis,
            onTextLayout = { result -> hasOverflow = result.hasVisualOverflow },
        )
        if (hasOverflow || expanded) {
            Spacer(Modifier.size(2.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                Text(
                    text = if (expanded) "收起" else "展开",
                    style = MaterialTheme.typography.labelSmall,
                    color = muted,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable { expanded = !expanded }
                        .background(muted.copy(alpha = 0.10f), RoundedCornerShape(6.dp))
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                )
            }
        }
    }
}
