package com.nidus.app.ui.day

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.YearMonth
import com.nidus.app.data.note.NoteRepository

/** 中文习惯:一周从周日开始。 */
private val WEEK_HEADER = listOf("日", "一", "二", "三", "四", "五", "六")

/**
 * 月视图。
 *
 * 只负责"看哪几天写过东西"和"选一天"。点击某天后做什么,由宿主决定。
 * 有记事的日期下面有一个黑点。
 */
@Composable
fun MonthScreen(
    month: YearMonth,
    onPrevMonth: () -> Unit,
    onNextMonth: () -> Unit,
    onOpenYear: () -> Unit,
    onSelectDay: (LocalDate) -> Unit,
    onJumpToToday: () -> Unit,
) {
    val context = LocalContext.current
    val repository = remember { NoteRepository(context) }
    val datesFlow = remember(month) { repository.observeDatesInMonth(month) }
    val markedDates by datesFlow.collectAsState(initial = emptySet())

    val today = LocalDate.now()
    // 这个月 1 号是周几。DayOfWeek 里 MONDAY=1…SUNDAY=7,取模后周日变成 0,正好对上周日开头。
    val leadingBlanks = month.atDay(1).dayOfWeek.value % 7
    val cellCount = leadingBlanks + month.lengthOfMonth()

    Scaffold(
        floatingActionButton = {
            FloatingActionButton(onClick = onJumpToToday) {
                Text(text = "今", fontSize = 16.sp)
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            MonthHeader(month, onPrevMonth, onNextMonth, onOpenYear)
            WeekHeader()
            LazyVerticalGrid(
                columns = GridCells.Fixed(7),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
            ) {
                items(cellCount) { index ->
                    if (index < leadingBlanks) {
                        Spacer(Modifier.aspectRatio(1f))
                    } else {
                        val day = month.atDay(index - leadingBlanks + 1)
                        DayCell(
                            day = day,
                            marked = markedDates.contains(day),
                            isToday = day == today,
                            onClick = { onSelectDay(day) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MonthHeader(
    month: YearMonth,
    onPrevMonth: () -> Unit,
    onNextMonth: () -> Unit,
    onOpenYear: () -> Unit,
) {
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            TextButton(onClick = onPrevMonth) {
                Text(text = "‹", fontSize = 20.sp)
            }
            Text(
                text = "${month.year}年${month.monthValue}月",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onOpenYear)
                    .padding(horizontal = 16.dp, vertical = 4.dp),
            )
            TextButton(onClick = onNextMonth) {
                Text(text = "›", fontSize = 20.sp)
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}

@Composable
private fun WeekHeader() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 6.dp),
    ) {
        WEEK_HEADER.forEach { label ->
            Text(
                text = label,
                modifier = Modifier.weight(1f),
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun DayCell(
    day: LocalDate,
    marked: Boolean,
    isToday: Boolean,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .aspectRatio(1f)
            .padding(2.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = day.dayOfMonth.toString(),
            style = MaterialTheme.typography.bodyMedium,
            color = if (isToday) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurface
            },
        )
        Spacer(Modifier.size(3.dp))
        // 黑点始终占位,保证每行高度一致
        Box(
            Modifier
                .size(5.dp)
                .clip(CircleShape)
                .background(
                    if (marked) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        Color.Transparent
                    }
                )
        )
    }
}
