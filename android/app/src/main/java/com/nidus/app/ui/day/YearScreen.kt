package com.nidus.app.ui.day

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.YearMonth
import com.nidus.app.data.note.NoteRepository

/**
 * 年视图。
 *
 * 只负责"看哪几个月写过东西"和"选一个月"。点击后做什么由宿主决定。
 * 有记事的月份下面有一个黑点。
 */
@Composable
fun YearScreen(
    year: Int,
    onPrevYear: () -> Unit,
    onNextYear: () -> Unit,
    onSelectMonth: (Int) -> Unit,
    onJumpToToday: () -> Unit,
) {
    val context = LocalContext.current
    val repository = remember { NoteRepository(context) }
    val monthsFlow = remember(year) { repository.observeMonthsInYear(year) }
    val markedMonths by monthsFlow.collectAsState(initial = emptySet())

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
            YearHeader(year, onPrevYear, onNextYear)

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            ) {
                for (row in 0 until 4) {
                    Row(modifier = Modifier.fillMaxWidth()) {
                        for (column in 0 until 3) {
                            val month = row * 3 + column + 1
                            MonthCell(
                                label = "${month}月",
                                marked = markedMonths.contains(YearMonth.of(year, month)),
                                onClick = { onSelectMonth(month) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun YearHeader(
    year: Int,
    onPrevYear: () -> Unit,
    onNextYear: () -> Unit,
) {
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            TextButton(onClick = onPrevYear) {
                Text(text = "‹", fontSize = 20.sp)
            }
            Text(
                text = "$year",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            TextButton(onClick = onNextYear) {
                Text(text = "›", fontSize = 20.sp)
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}

@Composable
private fun MonthCell(
    label: String,
    marked: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 22.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.size(6.dp))
        // 黑点始终占位,保证四行高度一致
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
