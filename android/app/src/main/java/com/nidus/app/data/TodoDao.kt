package com.nidus.app.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

/**
 * 待办表。
 *
 * 排序是**一条时间轴**:有到期日期的按到期时间从旧到新,
 * 没日期的排在最后(按创建时间从新到旧)。
 * **不按完成状态重排** —— 已完成的东西留在它原来的位置上,靠正反面区分。
 */
@Dao
abstract class TodoDao {

    @Query(
        "SELECT * FROM todo ORDER BY " +
            "CASE WHEN due = 0 THEN 1 ELSE 0 END ASC, " +
            "due ASC, " +
            "created_at DESC"
    )
    abstract fun observeAll(): Flow<List<TodoEntity>>

    @Query("SELECT * FROM todo WHERE id = :id")
    abstract suspend fun byId(id: String): TodoEntity?

    @Query("SELECT COUNT(*) FROM todo")
    abstract suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun upsert(todo: TodoEntity)

    /** 只改完成状态,不产生新版本 —— 勾一下不是"编辑"。 */
    @Query("UPDATE todo SET done = :done, saved_at = :savedAt WHERE id = :id")
    abstract suspend fun setDone(id: String, done: Boolean, savedAt: Long)

    /** 勾掉 / 取消勾掉:改状态 + **追加一版**(和编辑一样留记录)。 */
    @Transaction
    open suspend fun setDoneWithVersion(
        id: String,
        done: Boolean,
        savedAt: Long,
        edit: EditEntity,
    ) {
        setDone(id, done, savedAt)
        insertEdit(edit)
    }

    /** 改文字 / 日期。 */
    @Query("UPDATE todo SET text = :text, due = :due, saved_at = :savedAt WHERE id = :id")
    abstract suspend fun updateContent(id: String, text: String, due: Long, savedAt: Long)

    @Query("DELETE FROM todo WHERE id = :id")
    abstract suspend fun deleteById(id: String)

    /** 来源记事被彻底删除时,待办保留,但断开来源。 */
    @Query("UPDATE todo SET note_id = NULL WHERE note_id = :noteId")
    abstract suspend fun detachFromNote(noteId: String)

    // ---- 版本 ----

    @Query(
        "SELECT * FROM edit WHERE owner_type = 'todo' AND owner_id = :todoId " +
            "ORDER BY saved_at ASC"
    )
    abstract fun observeEdits(todoId: String): Flow<List<EditEntity>>

    @Query("SELECT COUNT(*) FROM edit WHERE owner_type = 'todo' AND owner_id = :todoId")
    abstract suspend fun editCount(todoId: String): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun insertEdit(edit: EditEntity)

    @Query("DELETE FROM edit WHERE owner_type = 'todo' AND owner_id = :todoId")
    abstract suspend fun deleteEdits(todoId: String)

    /** 新建待办:写本体 + 写第一版。 */
    @Transaction
    open suspend fun create(todo: TodoEntity, firstEdit: EditEntity) {
        upsert(todo)
        insertEdit(firstEdit)
    }

    /** 编辑待办:改本体 + 追加一版。 */
    @Transaction
    open suspend fun edit(
        id: String,
        text: String,
        due: Long,
        startedAt: Long,
        savedAt: Long,
        edit: EditEntity,
    ) {
        updateContent(id, text, due, savedAt)
        insertEdit(edit)
    }

    /** 彻底删除待办:本体和版本一起清掉。 */
    @Transaction
    open suspend fun purge(id: String) {
        deleteEdits(id)
        deleteById(id)
    }
}
