package com.nidus.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nidus.app.ui.model.Note
import com.nidus.app.ui.model.sampleNotes
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime

private val WEEKDAY_CN: Map<DayOfWeek, String> = mapOf(
    DayOfWeek.MONDAY to "周一",
    DayOfWeek.TUESDAY to "周二",
    DayOfWeek.WEDNESDAY to "周三",
    DayOfWeek.THURSDAY to "周四",
    DayOfWeek.FRIDAY to "周五",
    DayOfWeek.SATURDAY to "周六",
    DayOfWeek.SUNDAY to "周日",
)

/**
 * 日视图(今天)。
 *
 * 当前是假数据版本:数据来自 [sampleNotes],不落盘。
 * 右下角 "+" 暂时只往列表末尾插一条占位记事,还不能打字。
 *
 * [flipResetSignal] 每次变化时,所有气泡回到背面。由宿主在 App 切到后台时递增。
 */
@Composable
fun DayScreen(flipResetSignal: Int) {
    val notes = remember { mutableStateListOf<Note>().also { it.addAll(sampleNotes()) } }
    val flippedIds = remember(flipResetSignal) { mutableStateOf<Set<String>>(emptySet()) }

    val toggle: (Note) -> Unit = { note ->
        flippedIds.value = if (flippedIds.value.contains(note.id)) {
            flippedIds.value - note.id
        } else {
            flippedIds.value + note.id
        }
    }

    Scaffold(
        floatingActionButton = {
            FloatingActionButton(
                onClick = {
                    val note = Note(
                        id = "new-" + System.nanoTime(),
                        createdAt = LocalDateTime.now(),
                        content = "新记事",
                    )
                    notes.add(note)
                    // 刚写的那条保持正面
                    flippedIds.value = flippedIds.value + note.id
                },
            ) {
                Text(text = "+", fontSize = 26.sp)
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            DayHeader()
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 20.dp,
                    top = 10.dp,
                    end = 20.dp,
                    bottom = 96.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(items = notes, key = { it.id }) { note ->
                    NoteBubble(
                        note = note,
                        flipped = flippedIds.value.contains(note.id),
                        onToggle = { toggle(note) },
                    )
                }
            }
        }
    }
}

@Composable
private fun DayHeader() {
    val today: LocalDate = LocalDate.now()
    val label = buildString {
        append(today.monthValue)
        append("月")
        append(today.dayOfMonth)
        append("日 ")
        append(WEEKDAY_CN[today.dayOfWeek] ?: "")
    }

    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.titleMedium,
            )
            Spacer(Modifier.weight(1f))
            Text(
                text = "···",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}
