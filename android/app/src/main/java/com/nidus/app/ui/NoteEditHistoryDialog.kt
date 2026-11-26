package com.nidus.app.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.nidus.app.ui.model.NoteEdit
import java.time.Duration
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private val TIME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss")
private val DATE_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy年M月d日")

/**
 * 编辑记录弹窗。长按气泡**背面**打开。
 *
 * 每一条记录是一个版本:
 *   第一行  开始日期  开始时间
 *   第二行  结束日期(和第一行同一天则省略,但留出等宽的空位)  结束时间  用时
 *   下面    这一版的正文,超过两行省略
 *
 * 弹窗打开时背景不可操作 —— Dialog 本身就会挡住下层。
 */
@Composable
fun NoteEditHistoryDialog(
    edits: List<NoteEdit>,
    onDismiss: () -> Unit,
    /**
     * 要不要显示"用时"。
     *
     * 记事有"开始写 → 保存"这段时间,待办没有 —— 待办只记得改动发生在哪一刻。
     * 所以待办复用这个弹窗时把它关掉。
     */
    showDuration: Boolean = true,
) {
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val labelStyle = MaterialTheme.typography.labelSmall
    // 数字开等宽,否则每一行的秒数会随数字宽度错开
    val timeStyle = remember(labelStyle) {
        labelStyle.copy(fontFeatureSettings = "tnum")
    }

    // 日期列的固定宽度:按一个真实的日期串量出来,再加一点余量。
    // 不加余量的话,取整误差会让最后一个字"日"换到下一行。
    val dateColumn: Dp = remember(textMeasurer, labelStyle, density) {
        val px = textMeasurer
            .measure(AnnotatedString("2026年11月11日"), labelStyle)
            .size.width
        with(density) { px.toDp() } + 12.dp
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            tonalElevation = 3.dp,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                Row(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "编辑记录",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onDismiss) {
                        Text(text = "✕")
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                if (edits.isEmpty()) {
                    Text(
                        text = "没有记录",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 16.dp),
                    )
                } else {
                    LazyColumn(modifier = Modifier.heightIn(max = 420.dp)) {
                        items(items = edits, key = { it.id }) { edit ->
                            EditRow(
                                edit = edit,
                                dateColumn = dateColumn,
                                timeStyle = timeStyle,
                                showDuration = showDuration,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EditRow(
    edit: NoteEdit,
    dateColumn: Dp,
    timeStyle: TextStyle,
    showDuration: Boolean,
) {
    val startDate: LocalDate = edit.startedAt.toLocalDate()
    val endDate: LocalDate = edit.savedAt.toLocalDate()
    val seconds = Duration.between(edit.startedAt, edit.savedAt).seconds
    val muted = MaterialTheme.colorScheme.onSurfaceVariant

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp),
    ) {
        // 创建那一条没有"开始编辑"的一刻,两条时间相同 —— 只写一个
        val createdOnly = edit.startedAt == edit.savedAt

        Row {
            Text(
                text = startDate.format(DATE_FORMAT),
                style = timeStyle,
                color = muted,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.width(dateColumn),
            )
            Text(
                text = edit.startedAt.format(TIME_FORMAT),
                style = timeStyle,
                color = muted,
            )
        }
        if (!createdOnly) {
            Row {
                // 同一天就不重复写日期,但要让出同样的宽度,时间才对得齐。
                // 占位必须用 Spacer:空字符串的 Text 不一定会撑满给定宽度。
                if (endDate == startDate) {
                    Spacer(Modifier.width(dateColumn))
                } else {
                    Text(
                        text = endDate.format(DATE_FORMAT),
                        style = timeStyle,
                        color = muted,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.width(dateColumn),
                    )
                }
                Text(
                    text = edit.savedAt.format(TIME_FORMAT),
                    style = timeStyle,
                    color = muted,
                )
                Spacer(Modifier.weight(1f))
                if (showDuration) {
                    Text(
                        text = "用时 $seconds 秒",
                        style = timeStyle,
                        color = muted,
                    )
                }
            }
        }
        Spacer(Modifier.size(5.dp))
        Text(
            text = edit.content,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.size(10.dp))
        VersionRule(label = edit.ruleLabel, timeStyle = timeStyle)
    }
}

/**
 * 版本之间那条分割线。
 *
 * **两条线**组成,靠得很近:
 *
 *   记事      两条普通横线
 *   待办      上面那条把到期时间嵌进线里:
 *             -------- 2027年08月02日 16:11:11 --------
 *             下面还是普通横线
 *
 * 日期用和别处时间一样的等宽字形,所以数字列是对齐的。
 */
@Composable
private fun VersionRule(label: String?, timeStyle: TextStyle) {
    Column(Modifier.fillMaxWidth()) {
        if (label == null) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                HorizontalDivider(
                    modifier = Modifier.weight(1f),
                    color = MaterialTheme.colorScheme.outlineVariant,
                )
                Text(
                    text = label,
                    style = timeStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
                HorizontalDivider(
                    modifier = Modifier.weight(1f),
                    color = MaterialTheme.colorScheme.outlineVariant,
                )
            }
        }
        // 两条线之间的缝隙:很小,只是为了看出是两条
        Spacer(Modifier.size(3.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}
