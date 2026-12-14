package com.nidus.app.ui.note

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import java.time.Duration
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import com.nidus.app.ui.common.LabeledRule
import com.nidus.app.ui.common.SearchHighlightColor
import com.nidus.app.ui.model.NoteEdit

private val TIME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss")
private val DATE_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy年MM月dd日")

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
    /** 标题下面那一行补充说明(纪念用它写"这条纪念的是哪一天")。 */
    subtitle: String? = null,
    /** 搜索进来时带上的关键词:每一版正文里命中的部分也加底色,和外面的摘录一致。 */
    highlight: String? = null,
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

    // 尺寸固定,不随记录条数变 —— 和公告弹窗同一尺寸约定
    val screenHeight = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp.dp
    val cardHeight = minOf(screenHeight * 0.6f, 420.dp)

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier.height(cardHeight),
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
                // 副标题在横线**上面** —— 先说这是哪条,再往下看各版
                if (subtitle != null) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 8.dp),
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                if (edits.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "没有记录",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                    ) {
                        items(items = edits, key = { it.id }) { edit ->
                            EditRow(
                        highlight = highlight,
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
    highlight: String? = null,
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
            // 大时间(开始)和小时间(结束)之间留一点空,两行挤在一起看不清
            Spacer(Modifier.size(3.dp))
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
            text = highlighted(edit.content, highlight),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.size(10.dp))
        LabeledRule(label = edit.ruleLabel, textStyle = timeStyle)
    }
}

/**
 * 版本之间那条分割线。
 * 标签嵌进上面那条线里(见 [LabeledRule])。
 */

/** 把关键词的每一处加上底色,和搜索摘录那行用同一个颜色。 */
private fun highlighted(text: String, keyword: String?): AnnotatedString {
    if (keyword.isNullOrEmpty()) return AnnotatedString(text)
    val builder = AnnotatedString.Builder(text)
    var from = text.indexOf(keyword, ignoreCase = true)
    while (from >= 0) {
        builder.addStyle(
            SpanStyle(background = SearchHighlightColor),
            from,
            from + keyword.length,
        )
        from = text.indexOf(keyword, from + keyword.length, ignoreCase = true)
    }
    return builder.toAnnotatedString()
}
