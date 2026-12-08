package com.nidus.app.ui.announce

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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nidus.app.data.announce.AnnouncementRepository
import com.nidus.app.ui.common.BOTTOM_BUTTON_MARGIN
import com.nidus.app.ui.common.BottomCircleButton
import com.nidus.app.ui.common.PageMetrics
import com.nidus.app.ui.model.Announcement

/** 公告页的筛选:按**剩余时间**分档,不按年月日时。 */
private enum class AnnounceFilter(val label: String) {
    ALL("全部"),
    WEEK("7 天内"),
    THREE_WEEKS("21 天内"),
    LATER("更远"),
}

/**
 * 公告页。长按「告」进来。
 *
 * 默认停在「7 天内」—— 和单击「告」看到的范围一致,不会一进来就换了个世界。
 * 待办和纪念混排,不分选项卡:消息本来就不多,分栏反而要来回切。
 */
@Composable
fun AnnouncementScreen(
    /** 关闭,回到进来之前那一层 */
    onClose: () -> Unit,
    /** 右下「今」:关掉公告页,并回到今天 */
    onJumpToToday: () -> Unit,
) {
    val context = LocalContext.current
    val repository = remember { AnnouncementRepository(context) }
    val vibrator = remember { context.getSystemService(android.os.Vibrator::class.java) }

    var filter by remember { mutableStateOf(AnnounceFilter.WEEK) }
    var all by remember { mutableStateOf(emptyList<Announcement>()) }

    LaunchedEffect(Unit) {
        all = repository.all()
    }

    val shown = remember(all, filter) {
        when (filter) {
            AnnounceFilter.ALL -> all
            AnnounceFilter.WEEK -> all.filter { it.daysLeft <= 7 }
            AnnounceFilter.THREE_WEEKS -> all.filter { it.daysLeft in 8..21 }
            AnnounceFilter.LATER -> all.filter { it.daysLeft > 21 }
        }
    }

    // 记的是"已经翻到背面"的那些 —— 默认显示正面
    val backSet = remember { mutableStateOf<Set<String>>(emptySet()) }
    val listState = rememberLazyListState()

    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = PageMetrics.HeaderMin)
                    .padding(horizontal = PageMetrics.HeaderH, vertical = PageMetrics.HeaderV),
            ) {
                Text(
                    text = "公告",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.align(Alignment.CenterStart),
                )
                FilterRow(
                    selected = filter,
                    onSelect = { filter = it },
                    modifier = Modifier.align(Alignment.Center),
                )
                Text(
                    text = "✕",
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .clip(RoundedCornerShape(6.dp))
                        .clickable { onClose() }
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            if (shown.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = "这个范围里没有",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                        start = PageMetrics.ListH,
                        top = PageMetrics.ListTop,
                        end = PageMetrics.ListH,
                        bottom = PageMetrics.ListBottom,
                    ),
                    verticalArrangement = Arrangement.spacedBy(PageMetrics.ItemGap),
                ) {
                    items(items = shown, key = { it.key }) { item ->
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
        }

        // 「今」盖在整页上(位置和别的页面一致)。
        // 不能放进上面的 Column —— fillMaxSize 会把列表挤成 0 高度。
        BottomCircleButton(
            text = "今",
            fontSize = 18.sp,
            dimmed = false,
            onClick = { onJumpToToday() },
            onLongPress = {
                // 和别的页面一致:长按先震一下,表示"按对了"
                vibrator?.vibrate(android.os.VibrationEffect.createOneShot(80, 255))
                val ids = shown.map { it.key }
                val allFront = ids.isNotEmpty() && ids.all { !backSet.value.contains(it) }
                backSet.value = if (allFront) ids.toSet() else emptySet()
            },
            // 所有翻页按钮同一套:按住不放会连续翻
            repeatWhileHeld = true,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(BOTTOM_BUTTON_MARGIN),
        )
    }
}

/** 四档筛选,连成一排。 */
@Composable
private fun FilterRow(
    selected: AnnounceFilter,
    onSelect: (AnnounceFilter) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        AnnounceFilter.entries.forEach { option ->
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(
                        if (option == selected) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            Color.Transparent
                        }
                    )
                    .clickable { onSelect(option) }
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(option.label, style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}
