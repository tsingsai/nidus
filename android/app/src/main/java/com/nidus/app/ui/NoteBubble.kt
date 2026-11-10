package com.nidus.app.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.nidus.app.ui.model.Note
import java.time.Duration
import java.time.format.DateTimeFormatter

private val TIME_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss")

/**
 * 字数:非空白字符数。
 *
 * 用 Unicode 码点计,不是字节,也不是 UTF-16 单元 —— 这样汉字和英文都是 1 个字符。
 * 空格、换行不算。
 * 副作用:部分 emoji 由多个码点组成(如 👨‍👩‍👧),会被算成好几个字符。
 */
private fun charCount(text: String): Int {
    var count = 0
    var i = 0
    while (i < text.length) {
        val codePoint = text.codePointAt(i)
        if (!Character.isWhitespace(codePoint)) count++
        i += Character.charCount(codePoint)
    }
    return count
}

/**
 * 一条记事的气泡。
 *
 * 两种状态:
 *   背面(默认)—— 起止时间 + 字数 + 遮蔽标记,不显示正文
 *   正面        —— 用时 + 正文
 *
 * 点击整个气泡切换状态,切换时上下翻转。
 */
@Composable
fun NoteBubble(
    note: Note,
    flipped: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val rotation: Float by animateFloatAsState(
        targetValue = if (flipped) 180f else 0f,
        animationSpec = tween(durationMillis = 260),
        label = "note-flip",
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                rotationX = rotation
                cameraDistance = 16f * density
            }
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(onClick = onToggle)
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        // 0~90 度时看到背面;超过 90 度翻到正面,再把内容自身转 180 度,避免镜像
        if (rotation <= 90f) {
            BackFace(note)
        } else {
            Box(Modifier.graphicsLayer { rotationX = 180f }) {
                FrontFace(note)
            }
        }
    }
}

@Composable
private fun BackFace(note: Note) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            // 两个时间之间空四个空格
            text = note.createdAt.format(TIME_FORMATTER) +
                "    " +
                note.savedAt.format(TIME_FORMATTER),
            style = MaterialTheme.typography.labelSmall,
            color = muted,
        )
        Spacer(Modifier.weight(1f))
        Text(
            text = charCount(note.content).toString(),
            style = MaterialTheme.typography.labelSmall,
            color = muted,
        )
        Spacer(Modifier.width(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            repeat(3) {
                Box(
                    Modifier
                        .size(width = 16.dp, height = 11.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(muted.copy(alpha = 0.28f))
                )
            }
        }
    }
}

@Composable
private fun FrontFace(note: Note) {
    val seconds = Duration.between(note.createdAt, note.savedAt).seconds

    Column(Modifier.fillMaxWidth()) {
        Text(
            text = "思考已完成，用时 $seconds 秒",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.size(6.dp))
        Text(
            text = note.content,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}
