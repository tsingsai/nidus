package com.nidus.app.data.todo

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * 一件待办。
 *
 * 它不是"记事身上的一个标记",而是从记事**派生**出来的一件小事:
 * 记事说的是发生过什么,待办说的是接下来要做什么。所以它有**自己的文字**。
 *
 *   noteId     来自哪条记事;手动添加的为 null
 *   text       待办自己的那句话("再吃一次面")
 *   due        到期时刻(毫秒);0 表示不设
 *   done       完成没有
 */
@Entity(
    tableName = "todo",
    indices = [Index(value = ["note_id"])],
)
data class TodoEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "note_id") val noteId: String?,
    val text: String,
    val due: Long = 0,
    val done: Boolean = false,
    /** 0 = 没归档;大于 0 = 已归档,值就是归档时刻。归档 ≠ 删除,不进回收站。 */
    @ColumnInfo(name = "archived_at") val archivedAt: Long = 0,
    /** 0 = 还在;大于 0 = 在回收站,值就是删除时刻。 */
    @ColumnInfo(name = "deleted_at") val deletedAt: Long = 0,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "saved_at") val savedAt: Long,
)
