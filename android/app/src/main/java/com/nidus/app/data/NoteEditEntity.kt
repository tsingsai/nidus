package com.nidus.app.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * 一条记事的**一个版本**。每次保存(包括第一次)都写一行。
 *
 * 这样「编辑记录」弹窗里看到的,是这条记事从头到尾的完整样子,
 * 而不是只看到"后来改了什么"。
 *
 *   startedAt  这一版开始写的时刻
 *   savedAt    这一版被存下来的时刻
 *   content    这一版的内容
 */
@Entity(
    tableName = "note_edit",
    indices = [Index(value = ["note_id"])],
)
data class NoteEditEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "note_id") val noteId: String,
    val content: String,
    @ColumnInfo(name = "started_at") val startedAt: Long,
    @ColumnInfo(name = "saved_at") val savedAt: Long,
)
