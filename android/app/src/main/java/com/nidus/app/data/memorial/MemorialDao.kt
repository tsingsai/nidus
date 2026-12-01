package com.nidus.app.data.memorial

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow
import com.nidus.app.data.edit.EditEntity

/**
 * 碑的读写入口。
 *
 * 顺序固定按**月、日**排 —— 碑是一年的日历,从 1 月 1 日走到 12 月 31 日。
 * 2 月 29 日也可以存在,它自然排在 2 月 28 日之后。
 */
@Dao
abstract class MemorialDao {

    @Query("SELECT * FROM memorial WHERE deleted_at = 0 ORDER BY month ASC, day ASC")
    abstract fun observeAll(): Flow<List<MemorialEntity>>

    /** 回收站里的纪念,最近删的在前。 */
    @Query("SELECT * FROM memorial WHERE deleted_at > 0 ORDER BY deleted_at DESC")
    abstract fun observeTrash(): Flow<List<MemorialEntity>>

    /** 移入回收站:只打标记。 */
    @Query("UPDATE memorial SET deleted_at = :deletedAt WHERE id = :id")
    abstract suspend fun markDeleted(id: String, deletedAt: Long)

    /** 从回收站恢复。 */
    @Query("UPDATE memorial SET deleted_at = 0 WHERE id = :id")
    abstract suspend fun restoreFromTrash(id: String)

    @Query("DELETE FROM memorial WHERE deleted_at > 0")
    abstract suspend fun purgeAllTrash()

    /** 清空回收站:先删版本再删本体。 */
    @Transaction
    open suspend fun purgeAllTrashWithEdits() {
        deleteTrashEdits()
        purgeAllTrash()
    }

    @Query(
        "DELETE FROM edit WHERE owner_type = 'memorial' AND owner_id IN " +
            "(SELECT id FROM memorial WHERE deleted_at > 0)"
    )
    abstract suspend fun deleteTrashEdits()

    @Query("SELECT * FROM memorial WHERE id = :id")
    abstract suspend fun byId(id: String): MemorialEntity?

    @Query("SELECT * FROM memorial WHERE month = :month AND day = :day")
    abstract suspend fun byMonthDay(month: Int, day: Int): List<MemorialEntity>

    /** 同一天、同一年是不是已经有一条了 —— 新建时要拦。 */
    @Query("SELECT * FROM memorial WHERE month = :month AND day = :day AND year = :year")
    abstract suspend fun byMonthDayYear(month: Int, day: Int, year: Int): MemorialEntity?

    @Query("SELECT COUNT(*) FROM memorial")
    abstract suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun upsert(memorial: MemorialEntity)

    @Query("DELETE FROM memorial WHERE id = :id")
    abstract suspend fun deleteById(id: String)

    // ---- 版本(和记事、待办共用 edit 表) ----

    @Query(
        "SELECT * FROM edit WHERE owner_type = 'memorial' AND owner_id = :memorialId " +
            "ORDER BY saved_at ASC"
    )
    abstract fun observeEdits(memorialId: String): Flow<List<EditEntity>>

    @Query("SELECT COUNT(*) FROM edit WHERE owner_type = 'memorial' AND owner_id = :memorialId")
    abstract suspend fun editCount(memorialId: String): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun insertEdit(edit: EditEntity)

    /** 新建:写本体 + 第一版。 */
    @Transaction
    open suspend fun create(memorial: MemorialEntity, firstEdit: EditEntity) {
        upsert(memorial)
        insertEdit(firstEdit)
    }

    /** 编辑:改本体 + 追加一版。 */
    @Transaction
    open suspend fun edit(memorial: MemorialEntity, version: EditEntity) {
        upsert(memorial)
        insertEdit(version)
    }

    /** 彻底删除:本体和版本一起清掉。 */
    @Transaction
    open suspend fun purge(id: String) {
        deleteEdits(id)
        deleteById(id)
    }

    @Query("DELETE FROM edit WHERE owner_type = 'memorial' AND owner_id = :memorialId")
    abstract suspend fun deleteEdits(memorialId: String)
}
