package com.nidus.app.data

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
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "saved_at") val savedAt: Long,
)

/**
 * 待办的一个版本。编辑待办时追加一行,和记事的版本记录是同一套思路。
 *
 * [startedAt] 是"打开编辑卡片"的那一刻,[savedAt] 是按下确定的时刻。
 * **第一版(创建)没有开始时间**,两个值相同 —— 弹窗据此只显示一个时间。
 */
@Entity(
    tableName = "todo_edit",
    indices = [Index(value = ["todo_id"])],
)
data class TodoEditEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "todo_id") val todoId: String,
    val text: String,
    val due: Long,
    /** 这一版的完成状态。勾掉 / 取消勾掉也记一版,所以它要跟着版本走。 */
    val done: Boolean = false,
    @ColumnInfo(name = "started_at") val startedAt: Long,
    @ColumnInfo(name = "saved_at") val savedAt: Long,
)
