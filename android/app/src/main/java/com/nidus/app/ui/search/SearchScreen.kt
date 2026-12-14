package com.nidus.app.ui.search

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import com.nidus.app.ui.memorial.MemorialBubble
import com.nidus.app.ui.note.NoteBubble
import com.nidus.app.ui.note.NoteEditHistoryDialog
import com.nidus.app.data.note.NoteRepository
import com.nidus.app.ui.common.NoteRingMenu
import com.nidus.app.ui.common.PageMetrics
import com.nidus.app.ui.common.SearchHighlightColor
import com.nidus.app.ui.common.RingEnabled
import com.nidus.app.ui.common.RingSector
import com.nidus.app.ui.common.RingSize
import com.nidus.app.ui.model.SearchHit
import com.nidus.app.ui.model.NoteEdit
import com.nidus.app.ui.model.SearchScope
import com.nidus.app.ui.common.TimeGroup
import com.nidus.app.ui.common.TimeGroupSelector
import com.nidus.app.ui.todo.TodoBubble
import com.nidus.app.data.todo.TodoRepository
import com.nidus.app.ui.common.sectorAt
import com.nidus.app.data.memorial.MemorialRepository
import com.nidus.app.ui.common.headerOf
import com.nidus.app.ui.common.keyOf
import com.nidus.app.ui.common.lineOf

/**
 * 搜索页。
 *
 * 两个范围共用这一页,但**数据互不相干**:
 *   [SearchScope.ACTIVE]  只搜还在的记事,按创建时间分段
 *   [SearchScope.TRASH]   只搜回收站里的,按删除时间分段
 *
 * 结果里的气泡和别处是同一个 [NoteBubble];区别只在圆环 —— 只有「复制」可用。
 */
@Composable
fun SearchScreen(
    scope: SearchScope,
    query: String,
    onQueryChange: (String) -> Unit,
    group: TimeGroup,
    onGroupChange: (TimeGroup) -> Unit,
    hits: List<SearchHit>,
    onHitsChange: (List<SearchHit>) -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val repository = remember { NoteRepository(context) }

    // 分段一变就换一个新的列表状态,它天然从顶部开始(避免先画旧位置再跳)
    val listState = remember(group) { LazyListState() }

    // 进来就聚焦并弹键盘 —— 这一页除了输入框没别的可做
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
        keyboard?.show()
    }

    val flippedIds = remember { mutableStateOf<Set<String>>(emptySet()) }
    val expandedIds = remember { mutableStateOf<Set<String>>(emptySet()) }

    // 圆环
    var ringNoteId by remember { mutableStateOf<String?>(null) }
    var ringCenter by remember { mutableStateOf(Offset.Zero) }
    var ringSector by remember { mutableStateOf<RingSector?>(null) }
    var ringUpgraded by remember { mutableStateOf(false) }
    val density = LocalDensity.current
    val innerPx = with(density) { RingSize.innerRadius.toPx() }
    val outerPx = with(density) { RingSize.outerRadius.toPx() }
    val clipboard = remember { context.getSystemService(ClipboardManager::class.java) }

    // 待办搜索走另一个仓库 —— 四个范围的数据互不相干
    val todoRepository = remember { TodoRepository(context) }
    val memorialRepository = remember { MemorialRepository(context) }

    // 编辑记录:记事 / 待办 / 纪念各取各的版本记录,共用一个弹窗。
    // 之前只有记事接了,待办和纪念长按背面没反应。
    var historyHit by remember { mutableStateOf<SearchHit?>(null) }
    val historyEdits by remember(historyHit) {
        val hit = historyHit
        when {
            hit == null -> flowOf(emptyList())
            hit.note != null -> repository.observeEdits(hit.id)
            hit.todo != null -> todoRepository.observeVersions(hit.id)
            hit.memorial != null -> memorialRepository.observeVersions(hit.id)
                .map { list -> list.map { it.toNoteEditOf() } }
            else -> flowOf(emptyList())
        }
    }.collectAsState(initial = emptyList())

    // 输入停顿一下再查,免得每敲一个字都全量扫一遍
    LaunchedEffect(query, scope) {
        if (query.isBlank()) {
            onHitsChange(emptyList())
            return@LaunchedEffect
        }
        delay(180)
        onHitsChange(
            when (scope) {
                SearchScope.TODO -> todoRepository.search(query)
                SearchScope.ARCHIVED -> todoRepository.searchArchived(query)
                SearchScope.MEMORIAL -> memorialRepository.search(query)
                else -> repository.search(query, scope)
            }
        )
    }

    fun closeRing() {
        ringNoteId = null
        ringSector = null
        ringUpgraded = false
    }

    fun commitRing() {
        val id = ringNoteId
        val sector = ringSector
        val upgraded = ringUpgraded
        closeRing()
        if (id == null || sector == null) return
        if (sector == RingSector.COPY && !upgraded) {
            val target = hits.firstOrNull { it.id == id } ?: return
            clipboard?.setPrimaryClip(ClipData.newPlainText("nidus", target.text))
        }
    }

    val sections = remember(hits, group) { buildHitSections(hits, group) }

    // 盖在别的页面上的一层,自己要有底色 —— 否则底下的内容会透上来
    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding(),
        ) {
            // 顶部分段
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = PageMetrics.HeaderMin)
                    .padding(horizontal = PageMetrics.HeaderH, vertical = PageMetrics.HeaderV),
            ) {
                // 左上角写明"在搜什么" —— 范围不对是搜索最容易白费力气的地方
                Text(
                    text = scope.label,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.align(Alignment.CenterStart),
                )
                TimeGroupSelector(
                    selected = group,
                    onSelect = { onGroupChange(it) },
                    modifier = Modifier.align(Alignment.Center),
                )
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            if (hits.isEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    if (query.isNotBlank()) {
                        Text(
                            text = "没有找到",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        // 空查询时给一句提示,否则这一页看起来像坏了
                        Text(
                            text = "输入关键词开始搜索",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                        )
                    }
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(PageMetrics.ListH),
                    verticalArrangement = Arrangement.spacedBy(PageMetrics.ItemGap),
                ) {
                    sections.forEach { section ->
                        val header = section.first
                        if (header != null) {
                            item(key = "header-$header") {
                                // 标题后面接一条横线,纵向对齐标题的中线 ——
                                // 标题只当分隔,右边剩下的地方用线补满
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = header,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Spacer(Modifier.size(10.dp))
                                    HorizontalDivider(
                                        modifier = Modifier.weight(1f),
                                        color = MaterialTheme.colorScheme.outlineVariant,
                                    )
                                }
                            }
                        }
                        items(items = section.second, key = { it.id }) { hit ->
                            Column(Modifier.fillMaxWidth()) {
                                Text(
                                    text = group.lineOf(hit.groupTime, ""),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                // 同一个词在多版里都出现过时,只出一条结果 ——
                                // 但把"一共几版命中"说清楚。
                                // 当前内容也命中时 versionLabel 是空的,所以这一行要独立判断。
                                if (hit.versionLabel != null || hit.matchVersionCount > 1) {
                                    val extra = if (hit.matchVersionCount > 1) {
                                        "共 ${hit.matchVersionCount} 版命中"
                                    } else {
                                        ""
                                    }
                                    val label = listOfNotNull(hit.versionLabel, extra.ifEmpty { null })
                                        .joinToString(" · ")
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                                Spacer(Modifier.size(4.dp))
                                Text(
                                    text = highlighted(hit),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Spacer(Modifier.size(6.dp))

                                val memorial = hit.memorial
                                val todo = hit.todo
                                if (memorial != null) {
                                    MemorialBubble(
                                        memorial = memorial,
                                        thisYear = java.time.LocalDate.now().year,
                                        showDateOnFront = true,
                                        flipped = flippedIds.value.contains(memorial.id),
                                        highlighted = ringNoteId == memorial.id,
                                        dimmed = ringNoteId != null && ringNoteId != memorial.id,
                                        onToggleFlip = {
                                            if (ringNoteId == null) {
                                                expandedIds.value = expandedIds.value - memorial.id
                                                flippedIds.value =
                                                    if (flippedIds.value.contains(memorial.id)) {
                                                        flippedIds.value - memorial.id
                                                    } else {
                                                        flippedIds.value + memorial.id
                                                    }
                                            } else {
                                                closeRing()
                                            }
                                        },
                                        onLongPressBack = { if (ringNoteId == null) historyHit = hit },
                                        onRingStart = { position ->
                                            ringNoteId = memorial.id
                                            ringCenter = position
                                            ringSector = null
                                            ringUpgraded = false
                                        },
                                        onRingMove = { position ->
                                            if (ringNoteId == memorial.id) {
                                                val next = sectorAt(position, ringCenter, innerPx, outerPx)
                                                if (next != ringSector) {
                                                    ringSector = next
                                                    if (next != RingSector.COPY) ringUpgraded = false
                                                }
                                            }
                                        },
                                        onRingEnd = { commitRing() },
                                        onRingCancel = { closeRing() },
                                    )
                                } else if (todo != null) {
                                    // 待办命中的结果也用待办气泡,圆环和记事搜索一样只留「复制」
                                    TodoBubble(
                                        todo = todo,
                                        flipped = flippedIds.value.contains(todo.id),
                                        highlighted = ringNoteId == todo.id,
                                        dimmed = ringNoteId != null && ringNoteId != todo.id,
                                        onToggleFlip = {
                                            if (ringNoteId == null) {
                                                expandedIds.value = expandedIds.value - todo.id
                                                flippedIds.value =
                                                    if (flippedIds.value.contains(todo.id)) {
                                                        flippedIds.value - todo.id
                                                    } else {
                                                        flippedIds.value + todo.id
                                                    }
                                            } else {
                                                closeRing()
                                            }
                                        },
                                        onLongPressBack = { if (ringNoteId == null) historyHit = hit },
                                        onRingStart = { position ->
                                            ringNoteId = todo.id
                                            ringCenter = position
                                            ringSector = null
                                            ringUpgraded = false
                                        },
                                        onRingMove = { position ->
                                            if (ringNoteId == todo.id) {
                                                val next = sectorAt(position, ringCenter, innerPx, outerPx)
                                                if (next != ringSector) {
                                                    ringSector = next
                                                    if (next != RingSector.COPY) ringUpgraded = false
                                                }
                                            }
                                        },
                                        onRingEnd = { commitRing() },
                                        onRingCancel = { closeRing() },
                                    )
                                } else {
                                    val note = hit.note ?: return@items
                                    NoteBubble(
                                        note = note,
                                        flipped = flippedIds.value.contains(note.id),
                                        highlighted = false,
                                        dimmed = ringNoteId != null && ringNoteId != note.id,
                                        onToggle = {
                                            if (ringNoteId == null) {
                                                expandedIds.value = expandedIds.value - note.id
                                                flippedIds.value =
                                                    if (flippedIds.value.contains(note.id)) {
                                                        flippedIds.value - note.id
                                                    } else {
                                                        flippedIds.value + note.id
                                                    }
                                            } else {
                                                closeRing()
                                            }
                                        },
                                        onRingStart = { position ->
                                            ringNoteId = note.id
                                            ringCenter = position
                                            ringSector = null
                                            ringUpgraded = false
                                        },
                                        onRingMove = { position ->
                                            if (ringNoteId == note.id) {
                                                val next = sectorAt(position, ringCenter, innerPx, outerPx)
                                                if (next != ringSector) {
                                                    ringSector = next
                                                    if (next != RingSector.COPY) ringUpgraded = false
                                                }
                                            }
                                        },
                                        onRingEnd = { commitRing() },
                                        onRingCancel = { closeRing() },
                                        onLongPressBack = {
                                            if (ringNoteId == null) historyHit = hit
                                        },
                                        expanded = expandedIds.value.contains(note.id),
                                        onToggleExpand = {
                                            expandedIds.value =
                                                if (expandedIds.value.contains(note.id)) {
                                                    expandedIds.value - note.id
                                                } else {
                                                    expandedIds.value + note.id
                                                }
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 底部输入框
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(24.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "⌕",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.size(8.dp))
                    Box(Modifier.weight(1f)) {
                        BasicTextField(
                            value = query,
                            onValueChange = { onQueryChange(it) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(focusRequester),
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyLarge.copy(
                                color = MaterialTheme.colorScheme.onSurface,
                            ),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            decorationBox = { inner ->
                                if (query.isEmpty()) {
                                    Text(
                                        text = "搜索…",
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                inner()
                            },
                        )
                    }
                    if (query.isNotEmpty()) {
                        Text(
                            text = "✕",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .clickable { onQueryChange("") }
                                .padding(start = 8.dp),
                        )
                    }
                }
                Spacer(Modifier.size(10.dp))
                Text(
                    text = "关闭",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onClose)
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                )
            }
        }

        if (ringNoteId != null) {
            NoteRingMenu(
                center = ringCenter,
                selected = ringSector,
                upgraded = ringUpgraded,
                enabled = RingEnabled(
                    copy = true,
                    export = false,
                    edit = false,
                    delete = false,
                ),
            )
        }

        val shownHistory = historyHit
        if (shownHistory != null) {
            NoteEditHistoryDialog(
                edits = historyEdits,
                onDismiss = { historyHit = null },
                // 打开的是哪一条,就把搜索词带上 —— 记录里每一版命中的地方也加底色
                highlight = query.takeIf { it.isNotBlank() },
            )
        }
    }
}

private fun highlighted(hit: SearchHit): AnnotatedString = buildAnnotatedString {
    append(hit.excerpt)
    val start = hit.excerptMatchStart.coerceIn(0, length)
    val end = (hit.excerptMatchStart + hit.excerptMatchLength).coerceIn(start, length)
    if (end > start) {
        addStyle(
            SpanStyle(background = SearchHighlightColor),
            start,
            end,
        )
    }
}

private fun buildHitSections(
    hits: List<SearchHit>,
    group: TimeGroup,
): List<Pair<String?, List<SearchHit>>> = when (group) {
    TimeGroup.HOUR -> listOf(null to hits)
    else -> hits
        .groupBy { group.keyOf(it.groupTime) }
        .map { (_, list) -> group.headerOf(list.first().groupTime) to list }
}

/** 纪念的版本记录 → 编辑记录用的形状(带「改于 N 周年」那一行留给纪念页,这里只要时间)。 */
private fun com.nidus.app.data.edit.EditEntity.toNoteEditOf(): NoteEdit {
    val zone = java.time.ZoneId.systemDefault()
    return NoteEdit(
        id = id,
        startedAt = java.time.LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(startedAt), zone),
        savedAt = java.time.LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(savedAt), zone),
        content = content,
    )
}
