package com.nidus.app.data.announce

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface AnnounceSeenDao {

    @Query("SELECT * FROM announce_seen")
    fun observeAll(): Flow<List<AnnounceSeenEntity>>

    @Query("SELECT key FROM announce_seen")
    suspend fun allKeys(): List<String>

    /**
     * 记一条"看过"。同一个 key 重复标记不报错 —— 用 REPLACE,
     * 时间会被刷新,这不影响判断(只关心有没有这个 key)。
     */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun markSeen(entity: AnnounceSeenEntity)

    @Query("DELETE FROM announce_seen WHERE key LIKE 'popup:%'")
    suspend fun clearPopupMarks()
}
