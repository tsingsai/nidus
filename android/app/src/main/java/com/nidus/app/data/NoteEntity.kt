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
 *   createdAt  创建时间,毫秒时间戳
 *   ownerId    归属者。现在恒为 "local";以后接入账户时改成真实用户 id,不需要改表结构。
 */
@Entity(tableName = "note")
data class NoteEntity(
    @PrimaryKey val id: String,
    val content: String,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "owner_id") val ownerId: String = "local",
)
