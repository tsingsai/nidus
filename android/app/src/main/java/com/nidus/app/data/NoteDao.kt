package com.nidus.app.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/**
 * 对 note 表的读写入口。
 *
 * 只声明"要什么",不写怎么实现 —— 具体代码由 Room 在编译时生成。
 */
@Dao
interface NoteDao {

    /**
     * 取落在 [startMillis, endMillis) 区间内的记事,按创建时间正序。
     * 用半开区间:含起点,不含终点。这样"某一天"就是 [当天 0:00, 次日 0:00)。
     */
    @Query(
        "SELECT * FROM note " +
            "WHERE created_at >= :startMillis AND created_at < :endMillis " +
            "ORDER BY created_at ASC"
    )
    fun observeBetween(startMillis: Long, endMillis: Long): Flow<List<NoteEntity>>

    /** 主键相同的记录会被覆盖,所以同一个 id 重复写入不会产生两行。 */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(note: NoteEntity)

    /** 按 id 删除。现在是真的删;以后要回收站,就改成打标记。 */
    @Query("DELETE FROM note WHERE id = :id")
    suspend fun deleteById(id: String)
}
