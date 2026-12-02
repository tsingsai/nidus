package com.nidus.app.data.announce

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * 公告的"已看过"记录。
 *
 * **公告本身不存** —— 待办和纪念都在库里,每次实时算出来。
 * 这里只记"哪一条已经看过",以及"今天的弹窗已经弹过了"。
 *
 * [key] 的形状:
 *   待办/纪念的某个提醒点   `todo:<id>:7` / `memorial:<id>:30`
 *   今天的弹窗已经弹过      `popup:2026-12-02`
 */
@Entity(tableName = "announce_seen")
data class AnnounceSeenEntity(
    @PrimaryKey val key: String,
    @ColumnInfo(name = "seen_at") val seenAt: Long,
)
