package com.nidus.app.data.note

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow
import com.nidus.app.data.edit.EditEntity
import com.nidus.app.data.announce.AnnounceSeenEntity
import com.nidus.app.data.memorial.MemorialEntity
import com.nidus.app.data.todo.TodoEntity

/**
 * 对 note 表、以及 edit 表里 `owner_type = 'note'` 那些行的读写入口。
 *
 * 用抽象类而不是接口:恢复备份、彻底删除都需要"多步操作在一个事务里完成",
 * 而带方法体的 @Transaction 方法要写在抽象类上。
 *
 * **删除是打标记,不是真删**:`deleted_at = 0` 表示还在,大于 0 表示在回收站。
 */
@Dao
abstract class NoteDao {

    /**
     * 取落在 [startMillis, endMillis) 区间内、且**没被删除**的记事,按创建时间正序。
     * 用半开区间:含起点,不含终点。这样"某一天"就是 [当天 0:00, 次日 0:00)。
     */
    @Query(
        "SELECT * FROM note " +
            "WHERE deleted_at = 0 " +
            "AND created_at >= :startMillis AND created_at < :endMillis " +
            "ORDER BY created_at ASC"
    )
    abstract fun observeBetween(startMillis: Long, endMillis: Long): Flow<List<NoteEntity>>

    /** 主键相同的记录会被覆盖,所以同一个 id 重复写入不会产生两行。 */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun upsert(note: NoteEntity)

    /** 改正文并刷新保存时间,编辑次数 +1。 */
    @Query(
        "UPDATE note SET content = :content, saved_at = :savedAt, " +
            "edit_count = edit_count + 1 WHERE id = :id"
    )
    abstract suspend fun updateContent(id: String, content: String, savedAt: Long)

    /** 有多少行(含回收站里的)。用来判断要不要填测试数据。 */
    @Query("SELECT COUNT(*) FROM note")
    abstract suspend fun count(): Int

    /** 全部**未删除**的记事。导出备份用 —— 回收站里的东西不跟着走。 */
    @Query("SELECT * FROM note WHERE deleted_at = 0 ORDER BY created_at ASC")
    abstract suspend fun allNotes(): List<NoteEntity>

    /** 全部记事的版本。导出备份用。 */
    @Query("SELECT * FROM edit WHERE owner_type = 'note'")
    abstract suspend fun allEdits(): List<EditEntity>

    // ---- 版本记录 ----

    /** 某条记事的所有版本,按保存时间正序。 */
    @Query(
        "SELECT * FROM edit WHERE owner_type = 'note' AND owner_id = :noteId " +
            "ORDER BY saved_at ASC"
    )
    abstract fun observeEdits(noteId: String): Flow<List<EditEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun insertEdit(edit: EditEntity)

    // ---- 回收站 ----

    /** 累加"真正花掉的时间"。每保存一版就加这一次的用时。 */
    @Query("UPDATE note SET active_seconds = active_seconds + :delta WHERE id = :id")
    abstract suspend fun addActiveSeconds(id: String, delta: Long)

    /** 回收站里的记事,最近删除的排在前面。 */
    @Query("SELECT * FROM note WHERE deleted_at > 0 ORDER BY deleted_at DESC")
    abstract fun observeTrash(): Flow<List<NoteEntity>>

    /** 回收站里的记事(一次性取)。搜索回收站用。 */
    @Query("SELECT * FROM note WHERE deleted_at > 0 ORDER BY deleted_at DESC")
    abstract suspend fun allTrashNotes(): List<NoteEntity>

    /** 移入回收站:只打标记,内容一点不动。 */
    @Query("UPDATE note SET deleted_at = :deletedAt WHERE id = :id")
    abstract suspend fun markDeleted(id: String, deletedAt: Long)

    /** 从回收站恢复。 */
    @Query("UPDATE note SET deleted_at = 0 WHERE id = :id")
    abstract suspend fun restoreFromTrash(id: String)

    @Query("DELETE FROM edit WHERE owner_type = 'note' AND owner_id = :noteId")
    abstract suspend fun deleteEditsFor(noteId: String)

    @Query("DELETE FROM note WHERE id = :id")
    abstract suspend fun deleteNoteById(id: String)

    /**
     * 彻底删除一条:正文、版本记录一起清掉。
     * 放在事务里,不会只删一半。
     */
    @Transaction
    open suspend fun purge(id: String) {
        deleteEditsFor(id)
        deleteNoteById(id)
    }

    /**
     * 清空回收站。先删版本记录再删记事 —— 顺序反了子查询就查不到东西了。
     */
    @Transaction
    open suspend fun purgeAllTrash() {
        deleteTrashEdits()
        deleteTrashNotes()
    }

    @Query(
        "DELETE FROM edit WHERE owner_type = 'note' AND owner_id IN " +
            "(SELECT id FROM note WHERE deleted_at > 0)"
    )
    abstract suspend fun deleteTrashEdits()

    @Query("DELETE FROM note WHERE deleted_at > 0")
    abstract suspend fun deleteTrashNotes()

    // ---- 恢复备份用 ----

    @Query("DELETE FROM note")
    abstract suspend fun clearNotes()

    @Query("DELETE FROM edit WHERE owner_type = 'note'")
    abstract suspend fun clearEdits()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun insertNotes(notes: List<NoteEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun insertEdits(edits: List<EditEntity>)

    /**
     * 用备份的内容**整个替换**现有记事(回收站也一起清掉)。
     * 放在事务里:中途出错就回滚,不会出现"清空了但没写进去"的半死状态。
     */
    @Transaction
    open suspend fun replaceAll(notes: List<NoteEntity>, edits: List<EditEntity>) {
        clearNotes()
        clearEdits()
        insertNotes(notes)
        insertEdits(edits)
    }
    // ---- 恢复备份用(格式 v2:全部文字数据) ----

    @Query("SELECT * FROM note ORDER BY created_at ASC")
    abstract suspend fun allNotesForBackup(): List<NoteEntity>

    @Query("SELECT * FROM edit")
    abstract suspend fun allEditsForBackup(): List<EditEntity>

    @Query("SELECT * FROM todo ORDER BY created_at ASC")
    abstract suspend fun allTodosForBackup(): List<TodoEntity>

    @Query("SELECT * FROM memorial ORDER BY month ASC, day ASC")
    abstract suspend fun allMemorialsForBackup(): List<MemorialEntity>

    @Query("SELECT * FROM announce_seen")
    abstract suspend fun allAnnounceSeenForBackup(): List<AnnounceSeenEntity>

    @Query("DELETE FROM edit")
    abstract suspend fun clearAllEdits()

    @Query("DELETE FROM todo")
    abstract suspend fun clearTodos()

    @Query("DELETE FROM memorial")
    abstract suspend fun clearMemorials()

    @Query("DELETE FROM announce_seen")
    abstract suspend fun clearAnnounceSeen()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun insertTodos(todos: List<TodoEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun insertMemorials(memorials: List<MemorialEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun insertAllEdits(edits: List<EditEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun insertAnnounceSeen(items: List<AnnounceSeenEntity>)

    /**
     * 用备份的内容**整个替换**全部数据:记事、待办、纪念、所有版本记录、公告的弹过标记。
     * 放在一个事务里 —— 中途出错就回滚,不会出现"清空了但没写进去"的半死状态。
     */
    @Transaction
    open suspend fun replaceAllV2(
        notes: List<NoteEntity>,
        todos: List<TodoEntity>,
        memorials: List<MemorialEntity>,
        edits: List<EditEntity>,
        announceSeen: List<AnnounceSeenEntity>,
    ) {
        clearNotes()
        clearAllEdits()
        clearTodos()
        clearMemorials()
        clearAnnounceSeen()
        insertNotes(notes)
        insertTodos(todos)
        insertMemorials(memorials)
        insertAllEdits(edits)
        insertAnnounceSeen(announceSeen)
    }
}
