package com.nidus.app.ui.announce

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.nidus.app.ui.common.NoteRingMenu
import com.nidus.app.ui.common.PageMetrics
import com.nidus.app.ui.common.RingEnabled
import com.nidus.app.ui.common.RingSector
import com.nidus.app.ui.common.RingSize
import com.nidus.app.ui.common.sectorAt
import com.nidus.app.ui.memorial.MemorialBubble
import com.nidus.app.ui.model.Announcement
import com.nidus.app.ui.todo.TodoBubble
import java.time.LocalDate

/** 公告里的三个选项卡。 */
enum class AnnounceTab(val label: String) {
    TODO("待办"),
    MEMORIAL("纪念"),
    ABOUT("关于"),
}

/**
 * 公告。
 *
 * **条目直接用现成气泡** —— 待办用 [TodoBubble],纪念用 [MemorialBubble],
 * 和主界面同一个组件,点击翻面的行为也一样。
 *
 * 长按出的圆环里只留三项:复制、以及那一格「设置」(占位,以后放提醒时间)、
 * 编辑和删除是灰的 —— 公告是"看一眼就走"的地方,不该在这里改数据。
 */
@Composable
fun AnnouncementDialog(
    announcements: List<Announcement>,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val clipboard = remember { context.getSystemService(ClipboardManager::class.java) }

    var tab by remember {
        mutableStateOf(
            when {
                announcements.any { it.kind == Announcement.Kind.TODO } -> AnnounceTab.TODO
                announcements.any { it.kind == Announcement.Kind.MEMORIAL } -> AnnounceTab.MEMORIAL
                else -> AnnounceTab.TODO
            }
        )
    }

    val shown = announcements.filter {
        when (tab) {
            AnnounceTab.TODO -> it.kind == Announcement.Kind.TODO
            AnnounceTab.MEMORIAL -> it.kind == Announcement.Kind.MEMORIAL
            AnnounceTab.ABOUT -> false
        }
    }

    val flipped = remember { mutableStateOf<Set<String>>(emptySet()) }

    var ringKey by remember { mutableStateOf<String?>(null) }
    var ringCenter by remember { mutableStateOf(Offset.Zero) }
    var ringSector by remember { mutableStateOf<RingSector?>(null) }
    var ringUpgraded by remember { mutableStateOf(false) }
    val density = LocalDensity.current
    val innerPx = with(density) { RingSize.innerRadius.toPx() }
    val outerPx = with(density) { RingSize.outerRadius.toPx() }

    fun closeRing() {
        ringKey = null
        ringSector = null
        ringUpgraded = false
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            tonalElevation = 3.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Box {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("公告", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.size(16.dp))
                        TabRow(tab) { tab = it }
                        Spacer(Modifier.weight(1f))
                        Text(
                            text = "✕",
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable { onDismiss() }
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                    Spacer(Modifier.size(10.dp))

                    if (tab == AnnounceTab.ABOUT) {
                        Text(
                            text = "这里以后放一句对这个 App 的说明。",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else if (shown.isEmpty()) {
                        Text(
                            text = "没有消息",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier.heightIn(max = 420.dp),
                            verticalArrangement = Arrangement.spacedBy(PageMetrics.ItemGap),
                        ) {
                            items(items = shown, key = { it.key }) { item ->
                                val isFlipped = flipped.value.contains(item.key)
                                val onToggle = {
                                    flipped.value = if (isFlipped) {
                                        flipped.value - item.key
                                    } else {
                                        flipped.value + item.key
                                    }
                                }
                                val start = { p: Offset ->
                                    ringKey = item.key
                                    ringCenter = p
                                    ringSector = null
                                    ringUpgraded = false
                                }
                                val move = { p: Offset ->
                                    if (ringKey == item.key) {
                                        val next = sectorAt(p, ringCenter, innerPx, outerPx)
                                        if (next != ringSector) {
                                            ringSector = next
                                            ringUpgraded = false
                                        }
                                    }
                                }

                                val todo = item.todo
                                val memorial = item.memorial
                                if (todo != null) {
                                    TodoBubble(
                                        todo = todo,
                                        flipped = isFlipped,
                                        highlighted = ringKey == item.key,
                                        dimmed = ringKey != null && ringKey != item.key,
                                        onToggleFlip = onToggle,
                                        onLongPressBack = {},
                                        onRingStart = start,
                                        onRingMove = move,
                                        onRingEnd = {
                                            val sector = ringSector
                                            closeRing()
                                            if (sector == RingSector.COPY) {
                                                clipboard?.setPrimaryClip(
                                                    ClipData.newPlainText("nidus", item.text)
                                                )
                                            }
                                        },
                                        onRingCancel = { closeRing() },
                                    )
                                } else if (memorial != null) {
                                    MemorialBubble(
                                        memorial = memorial,
                                        thisYear = LocalDate.now().year,
                                        showDateOnFront = true,
                                        flipped = isFlipped,
                                        highlighted = ringKey == item.key,
                                        dimmed = ringKey != null && ringKey != item.key,
                                        onToggleFlip = onToggle,
                                        onLongPressBack = {},
                                        onRingStart = start,
                                        onRingMove = move,
                                        onRingEnd = {
                                            val sector = ringSector
                                            closeRing()
                                            if (sector == RingSector.COPY) {
                                                clipboard?.setPrimaryClip(
                                                    ClipData.newPlainText("nidus", item.text)
                                                )
                                            }
                                        },
                                        onRingCancel = { closeRing() },
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.size(10.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        Text(
                            text = "知道了",
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { onDismiss() }
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                        )
                    }
                }

                if (ringKey != null) {
                    val kindIsTodo = shown.firstOrNull { it.key == ringKey }?.todo != null
                    NoteRingMenu(
                        center = ringCenter,
                        selected = ringSector,
                        upgraded = ringUpgraded,
                        enabled = RingEnabled(
                            copy = true,
                            export = false,
                            edit = false,
                            delete = false,
                            todo = kindIsTodo,
                            todoLabel = "待办设置",
                            up = !kindIsTodo,
                            upLabel = "纪念设置",
                        ),
                    )
                }
            }
        }
    }
}

/** 三个选项卡,连成一排。 */
@Composable
private fun TabRow(selected: AnnounceTab, onSelect: (AnnounceTab) -> Unit) {
    val outline = MaterialTheme.colorScheme.outline
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surface),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AnnounceTab.entries.forEachIndexed { index, value ->
            if (index > 0) {
                Box(
                    Modifier
                        .size(width = 1.dp, height = 20.dp)
                        .background(outline)
                )
            }
            Box(
                modifier = Modifier
                    .background(
                        if (value == selected) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            androidx.compose.ui.graphics.Color.Transparent
                        }
                    )
                    .clickable { onSelect(value) }
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(value.label, style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}
