package com.nidus.app.ui

import android.app.DatePickerDialog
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.graphics.SolidColor
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/** 日期快捷项。选中的高亮。 */
private data class DueOption(val label: String, val days: Long?)

private val DUE_OPTIONS = listOf(
    DueOption("今天", 0),
    DueOption("明天", 1),
    DueOption("一周后", 7),
    DueOption("一个月后", 30),
    DueOption("100天", 100),
    DueOption("一年后", 365),
)

/** 到期日定在当天 23:59:59 —— 这样"今天到期"一整天都算没到期。 */
private fun LocalDate.endOfDay(): LocalDateTime = atTime(LocalTime.of(23, 59, 59))

private val SHEET_DUE: DateTimeFormatter =
    DateTimeFormatter.ofPattern("yyyy年M月d日 EEE")

/**
 * 新建 / 编辑待办的卡片。
 *
 * 上下两条边界**都是量出来的**,不写死:
 *   上沿 = 调用方量到的分隔线位置 [topInsetPx]
 *   下沿 = 系统导航栏 + 底部圆按钮的高度与内边距
 */
@Composable
fun TodoSheet(
    title: String,
    initialText: String,
    initialDue: LocalDateTime?,
    /** 卡片上沿的 y 坐标(px),由调用方量出来。 */
    topInsetPx: Float,
    onDismiss: () -> Unit,
    onConfirm: (text: String, due: LocalDateTime?) -> Unit,
) {
    val density = LocalDensity.current
    // 下沿让出:系统导航栏 + 圆按钮 + 它的内边距 + 一点缝。
    // 全部从实际组件和实际系统栏推出来,不写死。
    val navInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val bottomGap = navInset + BOTTOM_BUTTON_SIZE + BOTTOM_BUTTON_MARGIN * 2

    val context = LocalContext.current
    var text by remember(initialText) { mutableStateOf(initialText) }
    var due by remember(initialDue) { mutableStateOf(initialDue) }
    // 这个日期是不是用日历挑的(不在快捷项里)—— 决定「选日期」那个按钮高不高亮
    var exactPicked by remember(initialDue) {
        mutableStateOf(
            initialDue != null && DUE_OPTIONS.none { option ->
                option.days?.let { LocalDate.now().plusDays(it).endOfDay() } == initialDue
            }
        )
    }

    // 点「选日期」时用系统日历;其余都是快捷项
    fun pickExactDate() {
        val base = due?.toLocalDate() ?: LocalDate.now()
        DatePickerDialog(
            context,
            { _, year, month, day ->
                due = LocalDate.of(year, month + 1, day).endOfDay()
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
            .clickable(onClick = onDismiss),
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .fillMaxHeight()
                .width(300.dp)
                // 上沿从分隔线下方开始,下沿停在圆按钮上方
                .padding(
                    top = with(density) { topInsetPx.toDp() },
                    bottom = bottomGap,
                )
                .clip(RoundedCornerShape(topStart = 16.dp, bottomStart = 16.dp))
                .background(MaterialTheme.colorScheme.surface)
                .clickable(enabled = false) { }
                .padding(20.dp),
            verticalArrangement = Arrangement.Top,
        ) {
            Text(text = title, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.size(16.dp))

            // 待办自己的那句话
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            ) {
                BasicTextField(
                    value = text,
                    onValueChange = { text = it },
                    modifier = Modifier.fillMaxWidth(),
                    textStyle = MaterialTheme.typography.bodyLarge.copy(
                        color = MaterialTheme.colorScheme.onSurface,
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                        imeAction = ImeAction.Done,
                    ),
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

            Spacer(Modifier.size(20.dp))
            Text(
                text = "日期",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.size(10.dp))

            // 三列一行,列完为止 —— 不做横向滚动,免得划半天找不到
            DUE_OPTIONS.chunked(3).forEach { row ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    row.forEach { option ->
                        val target = option.days?.let { LocalDate.now().plusDays(it).endOfDay() }
                        DueChip(
                            label = option.label,
                            selected = target != null && due == target && !exactPicked,
                            onClick = {
                                exactPicked = false
                                due = target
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
                    label = "选日期",
                    // 用日历挑出来的日期不在快捷项里,这时高亮「选日期」
                    selected = exactPicked && due != null,
                    onClick = { pickExactDate() },
                    modifier = Modifier.weight(1f),
                )
                DueChip(
                    label = "不设",
                    selected = due == null,
                    onClick = {
                        exactPicked = false
                        due = null
                    },
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.weight(1f))
            }

            Spacer(Modifier.size(12.dp))
            // 当前选中的到底是哪天 —— 用快捷项还是用日历,这里都会更新
            Text(
                text = due?.format(SHEET_DUE) ?: "不设日期",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
            )

            Spacer(Modifier.weight(1f))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(onClick = onDismiss) { Text("取消") }
                TextButton(
                    onClick = { onConfirm(text.trim(), due) },
                    enabled = text.isNotBlank(),
                ) { Text("确定") }
            }
        }
    }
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
