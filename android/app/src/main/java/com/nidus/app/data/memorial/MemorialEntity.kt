package com.nidus.app.data.memorial

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * 一个纪念:给**每年的某一天**赋予意义(生日、节日、纪念日)。
 *
 * 存的是**月 + 日**,不含具体的年 —— 因为纪念每年都成立。
 * [startYear] 是"从哪年开始算",用来算第几周年。
 *
 * [year] 是**这一条属于哪一年的那一次**:
 *   2025 年建的 12月10日 纪念 → year = 2025,它管 2025-12-10 那一次
 *   2026 年再建同一天      → year = 2026,这是另一条,两条各自每年都有效
 *
 * **同一天、同一年算同一条**(再建就覆盖);**同一天不同年**才是两条。
 */
@Entity(
    tableName = "memorial",
    indices = [Index(value = ["month", "day", "year"], unique = true)],
)
data class MemorialEntity(
    @PrimaryKey val id: String,
    val month: Int,
    val day: Int,
    /** 属于哪一年的那一次。 */
    val year: Int,
    /** 从哪一年开始算。建的那年是第 0 年,次年才是第 1 年。 */
    @ColumnInfo(name = "start_year") val startYear: Int,
    val content: String,
    /** 0 = 还在;大于 0 = 在回收站,值就是删除时刻。 */
    @ColumnInfo(name = "deleted_at") val deletedAt: Long = 0,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "saved_at") val savedAt: Long,
)
