package com.nidus.app.data

import android.content.Context
import com.nidus.app.ui.model.Note
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId
import java.util.UUID

/**
 * 界面唯一的数据入口。
 *
 * 界面只说"我要某一天的记事""帮我存一条",不关心底下是数据库还是别的。
 * 以后加同步、加加密,改这一层即可,界面不用动。
 */
class NoteRepository(context: Context) {

    private val dao: NoteDao = NidusDatabase.get(context).noteDao()

    /**
     * 某一天的记事,按时间正序。
     * 边界按"零点分界"算:[当天 0:00, 次日 0:00)。
     */
    fun observeDay(date: LocalDate): Flow<List<Note>> {
        val zone = ZoneId.systemDefault()
        val start = date.atStartOfDay(zone).toInstant().toEpochMilli()
        val end = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        return dao.observeBetween(start, end).map { list -> list.map { it.toNote() } }
    }

    /** 某个月里"有记事"的那些日期。月视图用它画黑点。 */
    fun observeDatesInMonth(month: YearMonth): Flow<Set<LocalDate>> {
        val zone = ZoneId.systemDefault()
        val start = month.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val end = month.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
        return dao.observeBetween(start, end).map { list ->
            list.map { Instant.ofEpochMilli(it.createdAt).atZone(zone).toLocalDate() }.toSet()
        }
    }

    /** 某一年里"有记事"的那些月份。年视图用它画黑点。 */
    fun observeMonthsInYear(year: Int): Flow<Set<YearMonth>> {
        val zone = ZoneId.systemDefault()
        val start = LocalDate.of(year, 1, 1).atStartOfDay(zone).toInstant().toEpochMilli()
        val end = LocalDate.of(year + 1, 1, 1).atStartOfDay(zone).toInstant().toEpochMilli()
        return dao.observeBetween(start, end).map { list ->
            list.map { Instant.ofEpochMilli(it.createdAt).atZone(zone).toLocalDate() }
                .map { YearMonth.of(it.year, it.month) }
                .toSet()
        }
    }

    /** 删除一条。现在是真删,没有回收站。 */
    suspend fun delete(id: String) {
        dao.deleteById(id)
    }

    /**
     * 新建一条。
     *
     * [createdAtMillis] 是**创建时间**(点 "+" 冒出气泡的那一刻),由界面传进来;
     * 保存时间在这里取当前时刻,两者刻意分开。
     *
     * 返回这条记事的 id(界面用它把这一条保持正面)。
     */
    suspend fun add(content: String, createdAtMillis: Long): String {
        val entity = NoteEntity(
            id = UUID.randomUUID().toString(),
            content = content,
            createdAt = createdAtMillis,
            savedAt = System.currentTimeMillis(),
        )
        dao.upsert(entity)
        return entity.id
    }
}

private fun NoteEntity.toNote(): Note {
    val zone = ZoneId.systemDefault()
    return Note(
        id = id,
        createdAt = LocalDateTime.ofInstant(Instant.ofEpochMilli(createdAt), zone),
        savedAt = LocalDateTime.ofInstant(Instant.ofEpochMilli(savedAt), zone),
        content = content,
    )
}
