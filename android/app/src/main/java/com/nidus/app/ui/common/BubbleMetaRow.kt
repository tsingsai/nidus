package com.nidus.app.ui.common

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.time.LocalDate

/**
 * 气泡正面的第一行:**日期列 ｜ 说明列 ｜ 倒计时**。
 *
 * 待办和纪念用同一个控件,所以两种气泡叠在一起时,三列是对齐的:
 *
 * ```
 * 12月10日   到期            还有 12 天      ← 待办
 * 12月10日   现 2 周年        还有 12 天      ← 纪念
 * ```
 *
 * 日期列和说明列都按**最长可能出现的串**量出固定宽度,
 * 所以"1月1日"和"12月31日"、"现 9 周年"和"现 99 周年"都落在同一条竖线上。
 */
@Composable
fun BubbleMetaRow(
    date: String,
    /** 说明列。为 null 时**这一列不占位** —— 待办不需要"到期"两个字。 */
    label: String?,
    trailing: String?,
    modifier: Modifier = Modifier,
) {
    val mutecd = MaterialTheme.colorScheme.onSurfaceVariant
    val style = MaterialTheme.typography.labelSmall
    // 量宽度和显示都要用**同一个**样式:
    // 显示那边开了 tnum(等宽数字),数字比默认字宽,按默认字量就会短一截 —— 日期被裁。
    val tnumStyle = remember(style) { style.copy(fontFeatureSettings = "tnum") }
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current

    val dateWidth = remember(measurer, tnumStyle, density) {
        measureWidth(measurer, tnumStyle, density, "27年12月")
    }
    val labelWidth = remember(measurer, tnumStyle, density) {
        measureWidth(measurer, tnumStyle, density, "现 99 周年")
    }

    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(dateWidth)) {
            Text(
                text = date,
                style = tnumStyle,
                color = mutecd,
                maxLines = 1,
                softWrap = false,
            )
        }
        if (label != null) {
            Spacer(Modifier.width(BubbleMetrics.SlotGap))
            Box(Modifier.width(labelWidth)) {
                Text(
                    text = label,
                    style = style,
                    color = mutecd,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
        Spacer(Modifier.weight(1f))
        if (trailing != null) {
            Text(text = trailing, style = style, color = mutecd, maxLines = 1, softWrap = false)
        }
    }
}

private fun measureWidth(
    measurer: androidx.compose.ui.text.TextMeasurer,
    style: TextStyle,
    density: androidx.compose.ui.unit.Density,
    sample: String,
): Dp = with(density) {
    measurer.measure(AnnotatedString(sample), style).size.width.toDp() + 2.dp
}

/**
 * 日期的短写法:
 *
 *   今年   `12月10日`
 *   跨年   `27年4月`  —— 只到月,因为"明年 4 月"这种说法到月就够了
 *
 * 年份跨得远(比如 2030 年)也照样写 `30年4月`。
 */
fun shortDate(date: LocalDate, today: LocalDate = LocalDate.now()): String =
    if (date.year == today.year) {
        "${date.monthValue}月${date.dayOfMonth}日"
    } else {
        "${date.year % 100}年${date.monthValue}月"
    }
