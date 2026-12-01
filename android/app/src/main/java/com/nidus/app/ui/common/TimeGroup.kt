package com.nidus.app.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter

private val GROUP_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss")
private val GROUP_DAY: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy年M月d日")

/**
 * 列表按什么单位分段。默认「时」= 不分段。
 *
 * 回收站和搜索页共用这一套 —— 分段规则、标题格式、时间行格式都一样,
 * 各写一遍迟早会不一致。
 */
enum class TimeGroup(val label: String) {
    YEAR("年"),
    MONTH("月"),
    DAY("日"),
    HOUR("时"),
}

/** 分段标题;**选「时」时不分段,返回 null。** */
fun TimeGroup.headerOf(time: LocalDateTime): String? {
    val date = time.toLocalDate()
    return when (this) {
        TimeGroup.HOUR -> null
        TimeGroup.DAY -> date.format(GROUP_DAY)
        TimeGroup.MONTH -> "${date.year}年${date.monthValue}月"
        TimeGroup.YEAR -> "${date.year}年"
    }
}

/** 排序 / 分组的键。标题相同的会排在一起。 */
fun TimeGroup.keyOf(time: LocalDateTime): String {
    val date = time.toLocalDate()
    return when (this) {
        TimeGroup.HOUR -> time.format(DateTimeFormatter.ofPattern("yyyyMMddHH"))
        TimeGroup.DAY -> date.toString()
        TimeGroup.MONTH -> YearMonth.from(date).toString()
        TimeGroup.YEAR -> date.year.toString()
    }
}

/**
 * 气泡外面那行时间。
 * 标题已经承担了"粗"的部分,这里只补"细"的部分,合起来正好是一个完整时间。
 */
fun TimeGroup.lineOf(time: LocalDateTime, suffix: String): String {
    val date = time.toLocalDate()
    val clock = time.format(GROUP_TIME)
    return when (this) {
        TimeGroup.HOUR -> "${date.format(GROUP_DAY)} $clock $suffix"
        TimeGroup.DAY -> "$clock $suffix"
        TimeGroup.MONTH -> "${date.dayOfMonth}日 $clock $suffix"
        TimeGroup.YEAR -> "${date.monthValue}月${date.dayOfMonth}日 $clock $suffix"
    }
}

/** 四个连在一起的方框:年 / 月 / 日 / 时。回收站和搜索页共用。 */
@Composable
fun TimeGroupSelector(
    selected: TimeGroup,
    onSelect: (TimeGroup) -> Unit,
    modifier: Modifier = Modifier,
) {
    val outline = MaterialTheme.colorScheme.outline
    Row(
        modifier = modifier
            .height(IntrinsicSize.Min)
            .clip(RoundedCornerShape(8.dp))
            .border(1.dp, outline, RoundedCornerShape(8.dp)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TimeGroup.entries.forEachIndexed { index, option ->
            if (index > 0) {
                Box(
                    Modifier
                        .width(1.dp)
                        .fillMaxHeight()
                        .background(outline)
                )
            }
            Box(
                modifier = Modifier
                    .background(
                        if (option == selected) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            Color.Transparent
                        }
                    )
                    .clickable { onSelect(option) }
                    .padding(horizontal = 12.dp, vertical = 5.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = option.label,
                    style = MaterialTheme.typography.labelMedium,
                )
            }
        }
    }
}
