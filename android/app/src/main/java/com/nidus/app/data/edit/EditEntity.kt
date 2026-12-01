package com.nidus.app.data.edit

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * 一次修改的记录。**记事、待办、碑共用这一张表。**
 *
 * 一开始是每种东西各一张(note_edit / todo_edit),到第三种就明显是重复了:
 * 三张表字段几乎一样,而且都喂给同一个弹窗。所以合成一张,用 [ownerType] 区分。
 *
 * [due] / [done] 只有待办会用,别的类型留默认值 —— 宁可多两列,也不要再拆表。
 */
@Entity(
    tableName = "edit",
    indices = [Index(value = ["owner_type", "owner_id"])],
)
data class EditEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "owner_type") val ownerType: String,
    @ColumnInfo(name = "owner_id") val ownerId: String,
    val content: String,
    /** 待办的到期时刻;别的类型留 0。 */
    val due: Long = 0,
    /** 待办的完成状态;别的类型留 false。 */
    val done: Boolean = false,
    @ColumnInfo(name = "started_at") val startedAt: Long,
    @ColumnInfo(name = "saved_at") val savedAt: Long,
) {
    companion object {
        const val NOTE = "note"
        const val TODO = "todo"
        const val MEMORIAL = "memorial"
    }
}
