package com.nidus.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp
import com.nidus.app.ui.model.Todo
import kotlinx.coroutines.delay
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter

private val TODO_STAMP: DateTimeFormatter = DateTimeFormatter.ofPattern("M月d日 HH:mm:ss")
private val DUE_DATE_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy年M月d日 HH:mm:ss")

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
        back = { TodoBack(todo, now) },
        front = { TodoFront(todo) },
    )
}

@Composable
private fun TodoBack(todo: Todo, now: LocalDateTime) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 背面看的是**到期那一刻**,不是创建时间 —— 创建时间属于编辑历史
        Text(
            text = todo.due?.let { dueLabel(it) } ?: "不设日期",
            style = MaterialTheme.typography.labelSmall,
            color = muted,
        )
        // 已完成之后,"还剩多久"没有意义了 —— 这一格换成状态
        val status = if (todo.done) "已完成" else dueText(todo.due, now)
        if (status != null) {
            Spacer(Modifier.size(10.dp))
            Text(
                text = status,
                style = MaterialTheme.typography.labelSmall,
                color = muted,
            )
        }
        Spacer(Modifier.weight(1f))
        if (todo.noteId != null) {
            // 回形针:表示它来自某一天的那条记事。点了暂时不响应。
            Text(
                text = "📎",
                style = MaterialTheme.typography.labelSmall,
                color = muted,
            )
        }
    }
}

/**
 * 到期那一刻怎么写。
 *
 * 一律写到秒 —— 选日期时定的是当天 23:59:59,那就老老实实显示出来,
 * 不替用户做"这其实是整天"的解释。
 */
private fun dueLabel(due: LocalDateTime): String = due.format(DUE_DATE_TIME)

@Composable
private fun TodoFront(todo: Todo) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 暂时不显示完成状态:已完成的整套逻辑还没定
        Text(
            text = todo.text,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
    }
}
