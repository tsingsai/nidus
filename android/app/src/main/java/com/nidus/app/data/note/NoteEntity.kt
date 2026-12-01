package com.nidus.app.data.note

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * 数据库里的一张表:note。
 *
 * 字段含义:
 *   id         每条记事的唯一标识(uuid)
 *   content    正文(**当前**版本,最初那版在 edit 表里也有)
 *   createdAt  **创建时间**:点 "+" 冒出气泡的那一刻。界面显示这个。
 *   savedAt    **保存时间**:最近一次落库的时刻。正面用它算"用时"。
 *   editCount  编辑过几次。背面用它显示 `×N`。
 *   deletedAt  **删除时间**。0 表示没删;大于 0 表示在回收站里。
 *              删除是打标记,不是真删 —— 恢复就是把这一列改回 0。
 *   ownerId    归属者。现在恒为 "local";以后接入账户时改成真实用户 id。
 */
@Entity(tableName = "note")
data class NoteEntity(
    @PrimaryKey val id: String,
    val content: String,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "saved_at") val savedAt: Long,
    @ColumnInfo(name = "edit_count") val editCount: Int = 0,
    /**
     * 写这条记事**真正花掉的总秒数** —— 每一版(从开始写到保存)的用时累加。
     *
     * 不是"最近保存 − 创建":那样会把中间不写东西的几小时、几天也算进去。
     */
    @ColumnInfo(name = "active_seconds") val activeSeconds: Long = 0,
    @ColumnInfo(name = "deleted_at") val deletedAt: Long = 0,
    @ColumnInfo(name = "owner_id") val ownerId: String = "local",
)
