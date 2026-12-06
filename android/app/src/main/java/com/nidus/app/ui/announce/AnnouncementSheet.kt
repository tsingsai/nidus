package com.nidus.app.ui.announce

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.nidus.app.ui.common.PageMetrics
import com.nidus.app.ui.memorial.MemorialBubble
import com.nidus.app.ui.model.Announcement
import com.nidus.app.ui.todo.TodoBubble
import java.time.LocalDate

/**
 * 「告」单击时弹出来的这一层。
 *
 * 里面只放**这次的条目**:
 *   - 自动弹时是"新进入窗口的"
 *   - 手点时是"7 天内全部"
 *
 * 条目用的是**真的气泡**(待办气泡 / 纪念气泡),点一下照样翻面。
 * 长按暂时不响应 —— 公告里不做圆环。
 */
@Composable
fun AnnouncementSheet(
    announcements: List<Announcement>,
    /** 自动弹的标题写「有新的事」,手点的写「7 天内」。 */
    title: String,
    onOpenAll: () -> Unit,
    onDismiss: () -> Unit,
) {
    // 记的是"已经翻到背面"的那些 —— 默认显示正面
    val backSet = remember { mutableStateOf<Set<String>>(emptySet()) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(16.dp), tonalElevation = 3.dp) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(title, style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = "✕",
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                            .then(Modifier),
                    )
                }
                Spacer(Modifier.size(8.dp))

                if (announcements.isEmpty()) {
                    Text(
                        text = "近七天没有要来的",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.heightIn(max = 420.dp),
                        verticalArrangement = Arrangement.spacedBy(PageMetrics.ItemGap),
                    ) {
                        items(items = announcements, key = { it.key }) { item ->
                            AnnouncementBubble(
                                item = item,
                                flipped = !backSet.value.contains(item.key),
                                onToggleFlip = {
                                    backSet.value = if (backSet.value.contains(item.key)) {
                                        backSet.value - item.key
                                    } else {
                                        backSet.value + item.key
                                    }
                                },
                            )
                        }
                    }
                }

                Spacer(Modifier.size(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onOpenAll) { Text("查看全部") }
                    TextButton(onClick = onDismiss) { Text("知道了") }
                }
            }
        }
    }
}

/** 一条公告:待办用待办气泡,纪念用纪念气泡。 */
@Composable
fun AnnouncementBubble(
    item: Announcement,
    flipped: Boolean,
    onToggleFlip: () -> Unit,
) {
    val todo = item.todo
    val memorial = item.memorial
    Column(Modifier.fillMaxWidth()) {
        // 两类气泡共用同一套外壳,外面标一个类型才分得清
        Text(
            text = if (todo != null) "待办" else "纪念",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.size(2.dp))
    if (todo != null) {
        TodoBubble(
            todo = todo,
            flipped = flipped,
            highlighted = false,
            dimmed = false,
            onToggleFlip = onToggleFlip,
            onLongPressBack = { },
            onRingStart = { },
            onRingMove = { },
            onRingEnd = { },
            onRingCancel = { },
        )
    } else if (memorial != null) {
        MemorialBubble(
            memorial = memorial,
            thisYear = LocalDate.now().year,
            showDateOnFront = true,
            flipped = flipped,
            highlighted = false,
            dimmed = false,
            onToggleFlip = onToggleFlip,
            onLongPressBack = { },
            onRingStart = { },
            onRingMove = { },
            onRingEnd = { },
            onRingCancel = { },
        )
    }
    }
}
