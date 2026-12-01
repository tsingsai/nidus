package com.nidus.app.ui.model

import java.time.LocalDate
import java.time.LocalDateTime

/**
 * 一个碑。
 *
 * 它不属于某一年 —— [month] / [day] 说的是**每年的这一天**。
 * [startYear] 是"从哪年开始算",设碑那年是第 0 年,次年才是第 1 年。
 */
data class Memorial(
    val id: String,
    val month: Int,
    val day: Int,
    /** 这一条属于哪一年的那一次。 */
    val year: Int,
    val startYear: Int,
    val content: String,
    /** 这一条自己改过几版(含创建那一版)。 */
    val versions: Int = 1,
    /** 创建时刻。同一天有多条时,按它从旧到新排。 */
    val createdAt: LocalDateTime = LocalDateTime.now(),
    /** 在回收站里时的删除时刻;还在列表里就是 null。 */
    val deletedAt: LocalDateTime? = null,
) {
    /** 到 [thisYear] 是第几周年。建的那年是第 0 年。 */
    fun anniversary(thisYear: Int): Int = (thisYear - startYear).coerceAtLeast(0)

    /** 那一次的日子(在 [year] 这一年里)。 */
    val date: LocalDate
        get() = runCatching { LocalDate.of(year, month, day) }
            .getOrElse { LocalDate.of(year, month, 1) }

    /**
     * 还能不能编辑。
     *
     * **按创建时间算一年**,不是按那一天算 —— 今天设一个国庆,到明年今天之前都能改。
     * 一年之后要写新的,就新建一条。
     */
    fun isEditable(now: LocalDateTime): Boolean = now.isBefore(createdAt.plusYears(1))
}
