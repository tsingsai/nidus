package com.nidus.app.ui.todo

import android.app.DatePickerDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.graphics.SolidColor
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import com.nidus.app.ui.common.BOTTOM_BUTTON_MARGIN
import com.nidus.app.ui.common.BOTTOM_BUTTON_SIZE
import com.nidus.app.ui.common.NumberWheel

/** 日期快捷项。全部是"加 N 天",不做月份运算,没有月末歧义。 */
/** 没点「确定」就退出时留下的内容。下次新建时可以选择恢复。 */
data class TodoDraft(
    val text: String,
    val date: LocalDate?,
    val hour: Int,
    val minute: Int,
    val second: Int,
)

private data class DueOption(val label: String, val days: Long)

private val DUE_OPTIONS = listOf(
    DueOption("今天", 0),
    DueOption("明天", 1),
    DueOption("7天后", 7),
    DueOption("21天后", 21),
    DueOption("30天后", 30),
    DueOption("100天后", 100),
    DueOption("365天后", 365),
)

private val SHEET_DUE: DateTimeFormatter =
    DateTimeFormatter.ofPattern("yyyy年M月d日 EEE")

/**
 * 新建 / 编辑待办的卡片。
 *
 * 日期和时间是**分开的两块**:
 *   日期 —— 快捷项(全部是加 N 天)+ 自定义
 *   时间 —— 时 / 分 / 秒 三列,默认取**打开这张卡片的时刻**,方便直接加减
 *
 * 上下两条边界都是量出来的(见调用方传进来的 [topInsetPx])。
 */
@Composable
fun TodoSheet(
    title: String,
    initialText: String,
    initialDue: LocalDateTime?,
    /** 卡片上沿的 y 坐标(px),由调用方量出来。 */
    topInsetPx: Float,
    /** 编辑已有的待办时为 true —— 已经逾期的东西要允许改。 */
    isEdit: Boolean = false,
    onDismiss: () -> Unit,
    onConfirm: (text: String, due: LocalDateTime?) -> Unit,
    /** 上次误触退出时留下的草稿;没有就是 null。 */
    draft: TodoDraft? = null,
    /** 不点「确定」就退出时把当前内容交出去。 */
    onSaveDraft: (TodoDraft) -> Unit = {},
) {
    val density = LocalDensity.current
    val navInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val bottomGap = navInset + BOTTOM_BUTTON_SIZE + BOTTOM_BUTTON_MARGIN * 2

    val context = LocalContext.current
    var text by remember(initialText) { mutableStateOf(initialText) }
    var date by remember(initialDue) { mutableStateOf(initialDue?.toLocalDate()) }
    val openedAt = remember { LocalDateTime.now() }
    var hour by remember(initialDue) { mutableStateOf(initialDue?.hour ?: openedAt.hour) }
    var minute by remember(initialDue) { mutableStateOf(initialDue?.minute ?: openedAt.minute) }
    var second by remember(initialDue) { mutableStateOf(initialDue?.second ?: 0) }
    // 这个日期是不是用日历挑的(不在快捷项里)—— 决定「自定义」那个按钮高不高亮
    var exactPicked by remember(initialDue) {
        mutableStateOf(
            initialDue != null && DUE_OPTIONS.none { option ->
                LocalDate.now().plusDays(option.days) == initialDue.toLocalDate()
            }
        )
    }

    val due: LocalDateTime? = date?.atTime(LocalTime.of(hour, minute, second))

    /** 不点「确定」就算误触:关之前把当前内容和设置留下(点遮罩、取消、返回都走这里)。 */
    fun dismissSavingDraft() {
        onSaveDraft(TodoDraft(text, date, hour, minute, second))
        onDismiss()
    }

    // 每秒重算一次"现在" —— 停在卡片里不动,时间照样往前走,
    // 本来还没过的时间点会慢慢变成过去,提示要自己冒出来。
    val now by produceState(initialValue = LocalDateTime.now()) {
        while (true) {
            delay(1000)
            value = LocalDateTime.now()
        }
    }
    val overdue = due != null && due.isBefore(now)

    fun pickExactDate() {
        val base = date ?: LocalDate.now()
        DatePickerDialog(
            context,
            { _, year, month, day ->
                date = LocalDate.of(year, month + 1, day)
                exactPicked = true
            },
            base.year,
            base.monthValue - 1,
            base.dayOfMonth,
        ).show()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.35f))
            .clickable(onClick = { dismissSavingDraft() }),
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

            // 待办自己的那句话
            Box(
                modifier = Modifier
                    // 吃满剩余高度:整个卡片高度固定,输入框占用「其余设置之外」的全部空间,
                    // 写完为止都在框里滚 —— 取消/确定永远在底部露着
                    .weight(1f)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            ) {
                BasicTextField(
                    value = text,
                    onValueChange = { text = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .fillMaxHeight()
                        .verticalScroll(rememberScrollState()),
                    textStyle = MaterialTheme.typography.bodyLarge.copy(
                        color = MaterialTheme.colorScheme.onSurface,
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    decorationBox = { inner ->
                        if (text.isEmpty()) {
                            Text(
                                text = "接下来要做什么…",
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        inner()
                    },
                )
            }

            // 字数贴在输入框右下角,不额外占一行
            Text(
                text = "${text.length} 字",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .align(Alignment.End)
                    .padding(top = 4.dp),
            )

            // ---- 日期 ----
            Spacer(Modifier.size(18.dp))
            SectionLabel("日期")
            Spacer(Modifier.size(8.dp))

            DUE_OPTIONS.chunked(3).forEach { row ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    row.forEach { option ->
                        val target = LocalDate.now().plusDays(option.days)
                        DueChip(
                            label = option.label,
                            selected = date == target && !exactPicked,
                            onClick = {
                                exactPicked = false
                                date = target
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                }
                Spacer(Modifier.size(8.dp))
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                DueChip(
                    label = "自定义",
                    selected = exactPicked && date != null,
                    onClick = { pickExactDate() },
                    modifier = Modifier.weight(1f),
                )
                DueChip(
                    label = "无",
                    selected = date == null,
                    onClick = {
                        exactPicked = false
                        date = null
                    },
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.weight(1f))
            }

            Spacer(Modifier.size(10.dp))
            Text(
                // 周几后面再补一句"还有几天" —— 挑日子时最想知道的是远近
                text = date?.let { d ->
                    val days = java.time.temporal.ChronoUnit.DAYS.between(
                        LocalDate.now(),
                        d,
                    )
                    val tail = when {
                        days > 0 -> " · $days 天后"
                        days == 0L -> " · 今天"
                        else -> " · 已过 ${-days} 天"
                    }
                    d.format(SHEET_DUE) + tail
                } ?: "不设日期",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
            )

            // ---- 时间 ----
            Spacer(Modifier.size(18.dp))
            SectionLabel("时间", enabled = date != null)
            Spacer(Modifier.size(8.dp))

            // 没选日期时这一行整块灰掉:时间要挂在某一天上才有意义
            val timeEnabled = date != null
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .alpha(if (timeEnabled) 1f else 0.35f),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                NumberWheel(
                    values = (0..23).toList(),
                    selected = hour,
                    enabled = timeEnabled,
                    onSelect = { hour = it },
                    modifier = Modifier.weight(1f),
                )
                Text(":", style = MaterialTheme.typography.bodyLarge)
                NumberWheel(
                    values = (0..59).toList(),
                    selected = minute,
                    enabled = timeEnabled,
                    onSelect = { minute = it },
                    modifier = Modifier.weight(1f),
                )
                Text(":", style = MaterialTheme.typography.bodyLarge)
                NumberWheel(
                    values = (0..59).toList(),
                    selected = second,
                    enabled = timeEnabled,
                    onSelect = { second = it },
                    modifier = Modifier.weight(1f),
                )
            }

            if (overdue) {
                Spacer(Modifier.size(8.dp))
                Text(
                    text = "这个时间已经过去了",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            Spacer(Modifier.size(12.dp))

            // 上次没点确定就退出 → 提示一句,并给一个恢复入口
            if (draft != null) {
                Text(
                    text = "上次有未完成的内容",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.size(4.dp))
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // 左下:恢复
                if (draft != null) {
                    TextButton(onClick = {
                        text = draft.text
                        date = draft.date
                        hour = draft.hour
                        minute = draft.minute
                        second = draft.second
                    }) { Text("恢复") }
                }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = {
                    // 不点「确定」就算误触:关之前把当前内容留下
                    onSaveDraft(TodoDraft(text, date, hour, minute, second))
                    onDismiss()
                }) { Text("取消") }
                TextButton(
                    onClick = { onConfirm(text.trim(), due) },
                    // 新建时不让设过去的时间;编辑时允许,否则逾期的条目就再也改不了了
                    enabled = text.isNotBlank() && (isEdit || !overdue),
                ) { Text("确定") }
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String, enabled: Boolean = true) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = if (enabled) {
            MaterialTheme.colorScheme.onSurfaceVariant
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
        },
    )
}


@Composable
private fun DueChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(
                if (selected) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceVariant
                }
            )
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
        )
    }
}
