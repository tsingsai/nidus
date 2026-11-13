package com.nidus.app.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

/**
 * 对 note / note_edit 两张表的读写入口。
 *
 * 用抽象类而不是接口:恢复备份时需要"清空 + 重写"在一个事务里完成,
 * 而带方法体的 @Transaction 方法要写在抽象类上。
 */
@Dao
abstract class NoteDao {

    /**
     * 取落在 [startMillis, endMillis) 区间内的记事,按创建时间正序。
     * 用半开区间:含起点,不含终点。这样"某一天"就是 [当天 0:00, 次日 0:00)。
     */
    @Query(
        "SELECT * FROM note " +
            "WHERE created_at >= :startMillis AND created_at < :endMillis " +
            "ORDER BY created_at ASC"
    )
    abstract fun observeBetween(startMillis: Long, endMillis: Long): Flow<List<NoteEntity>>

    /** 主键相同的记录会被覆盖,所以同一个 id 重复写入不会产生两行。 */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun upsert(note: NoteEntity)

    /** 按 id 删除。现在是真的删;以后要回收站,就改成打标记。 */
    @Query("DELETE FROM note WHERE id = :id")
    abstract suspend fun deleteById(id: String)

    /** 改正文并刷新保存时间,编辑次数 +1。 */
    @Query(
        "UPDATE note SET content = :content, saved_at = :savedAt, " +
            "edit_count = edit_count + 1 WHERE id = :id"
    )
    abstract suspend fun updateContent(id: String, content: String, savedAt: Long)

    /** 有几条记事。用来判断要不要填测试数据。 */
    @Query("SELECT COUNT(*) FROM note")
    abstract suspend fun count(): Int

    /** 全部记事。导出备份用。 */
    @Query("SELECT * FROM note ORDER BY created_at ASC")
    abstract suspend fun allNotes(): List<NoteEntity>

    /** 全部版本。导出备份用。 */
    @Query("SELECT * FROM note_edit")
    abstract suspend fun allEdits(): List<NoteEditEntity>

    // ---- 版本记录 ----

    /** 某条记事的所有版本,按保存时间正序。 */
    @Query("SELECT * FROM note_edit WHERE note_id = :noteId ORDER BY saved_at ASC")
    abstract fun observeEdits(noteId: String): Flow<List<NoteEditEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun insertEdit(edit: NoteEditEntity)

    // ---- 恢复备份用 ----

    @Query("DELETE FROM note")
    abstract suspend fun clearNotes()

    @Query("DELETE FROM note_edit")
    abstract suspend fun clearEdits()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun insertNotes(notes: List<NoteEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun insertEdits(edits: List<NoteEditEntity>)

    /**
     * 用备份的内容**整个替换**现有数据。
     * 放在事务里:中途出错就回滚,不会出现"清空了但没写进去"的半死状态。
     */
    @Transaction
    open suspend fun replaceAll(notes: List<NoteEntity>, edits: List<NoteEditEntity>) {
        clearNotes()
        clearEdits()
        insertNotes(notes)
        insertEdits(edits)
    }
}
