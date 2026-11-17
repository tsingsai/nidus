package com.nidus.app.data

import android.content.Context
import com.nidus.app.ui.model.Note
import com.nidus.app.ui.model.NoteEdit
import com.nidus.app.ui.model.TrashItem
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
 * 界面只说"我要某一天的记事""帮我存一条""帮我改一条",不关心底下是数据库还是别的。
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

    /** 某条记事的所有版本,给「编辑记录」弹窗用。 */
    fun observeEdits(noteId: String): Flow<List<NoteEdit>> =
        dao.observeEdits(noteId).map { list -> list.map { it.toNoteEdit() } }

    /** 删除一条。现在是**移入回收站**,不是真删。 */
    suspend fun delete(id: String) {
        dao.markDeleted(id, System.currentTimeMillis())
    }

    /** 回收站里的记事,最近删除的在前。 */
    fun observeTrash(): Flow<List<TrashItem>> =
        dao.observeTrash().map { list -> list.map { it.toTrashItem() } }

    /** 从回收站恢复。 */
    suspend fun restore(id: String) {
        dao.restoreFromTrash(id)
    }

    /** 彻底删除一条 —— 正文和版本记录一起清掉,不可恢复。 */
    suspend fun purge(id: String) {
        dao.purge(id)
    }

    /** 清空回收站。 */
    suspend fun purgeAllTrash() {
        dao.purgeAllTrash()
    }

    /**
     * 新建一条。
     *
     * [createdAtMillis] 是**创建时间**(点 "+" 冒出气泡的那一刻),由界面传进来;
     * 保存时间在这里取当前时刻,两者刻意分开。
     * 同时写入第一版记录 —— 编辑记录弹窗里,第一页就是最初的样子。
     *
     * 返回这条记事的 id(界面用它把这一条保持正面)。
     */
    suspend fun add(content: String, createdAtMillis: Long): String {
        val id = UUID.randomUUID().toString()
        val savedAt = System.currentTimeMillis()
        dao.upsert(
            NoteEntity(
                id = id,
                content = content,
                createdAt = createdAtMillis,
                savedAt = savedAt,
                editCount = 0,
            )
        )
        dao.insertEdit(
            NoteEditEntity(
                id = UUID.randomUUID().toString(),
                noteId = id,
                content = content,
                startedAt = createdAtMillis,
                savedAt = savedAt,
            )
        )
        return id
    }

    /**
     * 改一条已保存的记事。
     *
     * [startedAtMillis] 是**这一次编辑开始**的时刻,由界面传进来;
     * 保存时间在这里取当前时刻。同时追加一个版本。
     */
    suspend fun update(id: String, content: String, startedAtMillis: Long) {
        val savedAt = System.currentTimeMillis()
        dao.updateContent(id = id, content = content, savedAt = savedAt)
        dao.insertEdit(
            NoteEditEntity(
                id = UUID.randomUUID().toString(),
                noteId = id,
                content = content,
                startedAt = startedAtMillis,
                savedAt = savedAt,
            )
        )
    }
}

private fun NoteEntity.toNote(): Note {
    val zone = ZoneId.systemDefault()
    return Note(
        id = id,
        createdAt = LocalDateTime.ofInstant(Instant.ofEpochMilli(createdAt), zone),
        savedAt = LocalDateTime.ofInstant(Instant.ofEpochMilli(savedAt), zone),
        editCount = editCount,
        content = content,
    )
}

private fun NoteEditEntity.toNoteEdit(): NoteEdit {
    val zone = ZoneId.systemDefault()
    return NoteEdit(
        id = id,
        startedAt = LocalDateTime.ofInstant(Instant.ofEpochMilli(startedAt), zone),
        savedAt = LocalDateTime.ofInstant(Instant.ofEpochMilli(savedAt), zone),
        content = content,
    )
}

private fun NoteEntity.toTrashItem(): TrashItem {
    val zone = ZoneId.systemDefault()
    return TrashItem(
        id = id,
        createdAt = LocalDateTime.ofInstant(Instant.ofEpochMilli(createdAt), zone),
        savedAt = LocalDateTime.ofInstant(Instant.ofEpochMilli(savedAt), zone),
        deletedAt = LocalDateTime.ofInstant(Instant.ofEpochMilli(deletedAt), zone),
        editCount = editCount,
        content = content,
    )
}
