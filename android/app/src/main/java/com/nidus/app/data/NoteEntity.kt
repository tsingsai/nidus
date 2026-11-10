package com.nidus.app.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * 数据库里的一张表:note。
 *
 * 字段含义:
 *   id         每条记事的唯一标识(uuid)
 *   content    正文
 *   createdAt  **创建时间**:点 "+" 冒出气泡的那一刻,也就是这件事发生/被想起的时刻。界面显示这个。
 *   savedAt    **保存时间**:点「完成」或 "+" 收尾的那一刻。现在不显示,留着以后用。
 *   ownerId    归属者。现在恒为 "local";以后接入账户时改成真实用户 id,不需要改表结构。
 */
@Entity(tableName = "note")
data class NoteEntity(
    @PrimaryKey val id: String,
    val content: String,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "saved_at") val savedAt: Long,
    @ColumnInfo(name = "owner_id") val ownerId: String = "local",
)
