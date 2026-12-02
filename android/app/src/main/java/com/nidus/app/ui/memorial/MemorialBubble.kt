package com.nidus.app.ui.memorial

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
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import com.nidus.app.ui.common.Bubble
import com.nidus.app.ui.common.BubbleMetrics
import com.nidus.app.ui.note.MaskBlocks
import com.nidus.app.ui.model.Memorial

/**
 * 一条纪念的气泡。
 *
 * **一条 = 一个气泡**,同一天的几条就是几个气泡挨在一起,各自独立翻面。
 *
 * 正面 —— (月分组时先写日期)+ 内容 + 一条嵌「N 周年」的线
 * 背面 —— 还剩/已过 N 天 · ×编辑次数 · 字数 · 三个灰块
 *
 * 背面**不写日期** —— 创建时间和纪念的那一天可能不是同一天,写哪个都会让人误会。
 */
@Composable
fun MemorialBubble(
    memorial: Memorial,
    thisYear: Int,
    /** 分段粒度是「月」时,正面要补上具体日期;「日」时段标题已经是日期了。 */
    showDateOnFront: Boolean,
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
) {
    Bubble(
        flipped = flipped,
        highlighted = highlighted,
        dimmed = dimmed,
        onTap = onToggleFlip,
        // 和记事一样:正面长按出圆环,背面长按看这一条的编辑记录
        onLongPressStart = { position ->
            if (flipped) onRingStart(position) else onLongPressBack()
        },
        onLongPressMove = onRingMove,
        onLongPressEnd = onRingEnd,
        onLongPressCancel = onRingCancel,
        // 只认中间那段:圆环弹出来时左右要能露出来
        longPressFilter = { offset, size ->
            if (flipped) {
                offset.x >= size.width * 0.25f && offset.x <= size.width * 0.75f
            } else {
                true
            }
        },
        back = { MemorialBack(memorial) },
        front = { MemorialFront(memorial, thisYear, showDateOnFront, frontActions) },
    )
}

@Composable
private fun MemorialBack(memorial: Memorial) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val labelStyle = MaterialTheme.typography.labelSmall

    // 槽位:还剩多少天 │ ×编辑次数 │ 字数 │ 灰块
    val daysSlot = remember(measurer, labelStyle, density) {
        with(density) {
            measurer.measure(AnnotatedString("已过 999 天"), labelStyle).size.width.toDp() + 8.dp
        }
    }
    val editSlot = remember(measurer, labelStyle, density) {
        with(density) { measurer.measure(AnnotatedString("×99"), labelStyle).size.width.toDp() }
    }
    val charSlot = remember(measurer, labelStyle, density) {
        with(density) { measurer.measure(AnnotatedString("0000"), labelStyle).size.width.toDp() }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 车位一:距离那一天还有多久
        Text(
            text = daysFromToday(memorial),
            style = labelStyle,
            color = muted,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.width(daysSlot),
        )

        // 车位二:改过几次(含创建那一版)
        Spacer(Modifier.size(BubbleMetrics.SlotGap))
        Box(Modifier.width(editSlot)) {
            Text("×${memorial.versions}", style = labelStyle, color = muted)
        }

        Spacer(Modifier.weight(1f))

        // 车位三:字数
        Box(Modifier.width(charSlot), contentAlignment = Alignment.CenterEnd) {
            Text(memorial.content.length.toString(), style = labelStyle, color = muted)
        }
        Spacer(Modifier.size(BubbleMetrics.SlotGap))

        MaskBlocks()
    }
}

@Composable
private fun MemorialFront(
    memorial: Memorial,
    thisYear: Int,
    showDate: Boolean,
    actions: (@Composable () -> Unit)? = null,
) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    var expanded by remember(memorial.id) { mutableStateOf(false) }
    var hasOverflow by remember(memorial.id) { mutableStateOf(false) }

    Column(Modifier.fillMaxWidth()) {
        // 第一行:哪一天 + 现在是第几周年;右边空着的位置放倒计时
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "${memorial.month}月${memorial.day}日　现 ${memorial.anniversary(thisYear)} 周年",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFeatureSettings = "tnum",
                ),
                color = muted,
            )
            Spacer(Modifier.weight(1f))
            Text(
                text = daysFromToday(memorial),
                style = MaterialTheme.typography.labelSmall,
                color = muted,
            )
        }
        Spacer(Modifier.size(BubbleMetrics.MetaGap))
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
        if (actions != null) {
            Spacer(Modifier.size(2.dp))
            actions()
        }
    }
}

/**
 * 距**下一次**这一天还有多少天。
 *
 * 纪念是每年一次的,所以永远看"下一次",不看这一条属于哪一年 ——
 * 那一年的日子过了,下一次自然就是明年。
 */
private fun daysFromToday(memorial: Memorial): String {
    val today = LocalDate.now()
    val thisYear = runCatching { LocalDate.of(today.year, memorial.month, memorial.day) }
        .getOrNull() ?: return ""
    val next = if (thisYear.isBefore(today)) thisYear.plusYears(1) else thisYear
    val days = ChronoUnit.DAYS.between(today, next)
    return if (days == 0L) "就是今天" else "$days 天后"
}
