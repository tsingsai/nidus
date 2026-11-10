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

    /** 按创建时间正序(早的在前),和界面的排列规则一致。数据一变,收集方会自动收到新列表。 */
    @Query("SELECT * FROM note ORDER BY created_at ASC")
    fun observeAll(): Flow<List<NoteEntity>>

    /** 主键相同的记录会被覆盖,所以同一个 id 重复写入不会产生两行。 */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(note: NoteEntity)
}
