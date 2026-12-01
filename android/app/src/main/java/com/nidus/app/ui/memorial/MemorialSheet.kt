package com.nidus.app.ui.memorial

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import java.time.DayOfWeek
import java.time.LocalDate
import com.nidus.app.ui.common.BOTTOM_BUTTON_MARGIN
import com.nidus.app.ui.common.BOTTOM_BUTTON_SIZE
import com.nidus.app.ui.model.Memorial
import com.nidus.app.ui.common.NumberWheel

/**
 * 碑的编辑卡片。
 *
 * 两个入口共用这一张:
 *   纪念碑谷右下 `+`                → 空白
 *   日视图记事圆环的上扇区           → 预填那条记事的日期和内容
 *
 * 上下边界都是量出来的,和待办那张一样。
 */
@Composable
fun MemorialSheet(
    title: String,
    initial: Memorial?,
    /** 新建时的默认日期(从记事立碑时就是那条记事的日期)。 */
    defaultMonth: Int = LocalDate.now().monthValue,
    defaultDay: Int = LocalDate.now().dayOfMonth,
    /** 从记事立碑时预填的内容。 */
    defaultContent: String = "",
    thisYear: Int,
    topInsetPx: Float,
    /** 实时查"这一天已经有了吗"。编辑时要把自己排除掉。 */
    onCheckExists: suspend (month: Int, day: Int) -> Boolean,
    onDismiss: () -> Unit,
    onConfirm: (month: Int, day: Int, startYear: Int, content: String) -> Unit,
) {
    val density = LocalDensity.current
    val navInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val bottomGap = navInset + BOTTOM_BUTTON_SIZE + BOTTOM_BUTTON_MARGIN * 2

    var month by remember(initial) { mutableStateOf(initial?.month ?: defaultMonth) }
    var day by remember(initial) { mutableStateOf(initial?.day ?: defaultDay) }
    var startYear by remember(initial) { mutableStateOf(initial?.startYear ?: thisYear) }
    var content by remember(initial) {
        mutableStateOf(initial?.content ?: defaultContent)
    }

    // 日期一改就重查 —— 提示和"确定"按钮都跟着它走,不等按下去才拦
    var duplicate by remember { mutableStateOf(false) }
    LaunchedEffect(month, day) {
        duplicate = onCheckExists(month, day)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.35f))
            .clickable(onClick = onDismiss),
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .fillMaxHeight()
                .width(300.dp)
                .padding(top = with(density) { topInsetPx.toDp() }, bottom = bottomGap)
                .clip(RoundedCornerShape(topStart = 16.dp, bottomStart = 16.dp))
                .background(MaterialTheme.colorScheme.surface)
                .clickable(enabled = false) { }
                .padding(20.dp),
        ) {
            Text(text = title, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.size(16.dp))

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            ) {
                BasicTextField(
                    value = content,
                    onValueChange = { content = it },
                    modifier = Modifier.fillMaxWidth(),
                    textStyle = MaterialTheme.typography.bodyLarge.copy(
                        color = MaterialTheme.colorScheme.onSurface,
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    decorationBox = { inner -> inner() },
                )
            }

            Spacer(Modifier.size(16.dp))
            // 大日期在上:先选"从哪一年开始",再选月日
            Text(
                text = "从哪一年开始算（设碑那年是第 0 年）",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.size(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                NumberWheel(
                    values = (thisYear downTo 1900).toList(),
                    selected = startYear,
                    onSelect = { startYear = it },
                    modifier = Modifier.weight(1.4f),
                )
                Spacer(Modifier.size(16.dp))
                Text(
                    text = "第${(thisYear - startYear).coerceAtLeast(0)}年",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.weight(0.6f))
            }

            Spacer(Modifier.size(14.dp))
            Text(
                text = "日期",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.size(8.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                NumberWheel(
                    values = (1..12).toList(),
                    selected = month,
                    onSelect = { month = it },
                    modifier = Modifier.weight(1f),
                )
                NumberWheel(
                    values = (1..31).toList(),
                    selected = day,
                    onSelect = { day = it },
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = weekdayOf(thisYear, month, day),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
            }

            if (duplicate) {
                Spacer(Modifier.size(8.dp))
                Text(
                    text = "${month}月${day}日已经有一条纪念了，去纪念碑谷编辑它",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            Spacer(Modifier.weight(1f))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(onClick = onDismiss) { Text("取消") }
                TextButton(
                    onClick = { onConfirm(month, day, startYear, content.trim()) },
                    enabled = content.isNotBlank() && !duplicate,
                ) { Text("确定") }
            }
        }
    }
}

/** 那一天是周几。日期不存在(比如 2月30日)时返回空串。 */
private fun weekdayOf(year: Int, month: Int, day: Int): String =
    runCatching {
        WEEKDAY_CN[LocalDate.of(year, month, day).dayOfWeek] ?: ""
    }.getOrElse { "" }

private val WEEKDAY_CN = mapOf(
    DayOfWeek.MONDAY to "周一",
    DayOfWeek.TUESDAY to "周二",
    DayOfWeek.WEDNESDAY to "周三",
    DayOfWeek.THURSDAY to "周四",
    DayOfWeek.FRIDAY to "周五",
    DayOfWeek.SATURDAY to "周六",
    DayOfWeek.SUNDAY to "周日",
)

