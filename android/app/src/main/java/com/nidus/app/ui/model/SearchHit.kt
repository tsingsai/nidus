package com.nidus.app.ui.model

import java.time.LocalDateTime

/** 搜索范围。两个范围的数据完全独立,不混在一起。 */
enum class SearchScope {
    /** 日视图发起的搜索:只搜还在的记事。 */
    ACTIVE,

    /** 回收站发起的搜索:只搜回收站里的。 */
    TRASH,
}

/**
 * 一条搜索结果。
 *
 * [excerpt] 是命中位置前后截出来的一小段正文,[excerptMatchStart] / [excerptMatchLength]
 * 标出命中的那几个字在摘录里的位置,用来画高亮。
 *
 * [versionLabel] 为空表示命中在**当前正文**;否则是「第 N 版」,
 * 说明这句话只存在于某一版历史里。
 *
 * [groupTime] 用来排序和分段:普通搜索用创建时间,回收站搜索用删除时间。
 */
data class SearchHit(
    val note: Note,
    val excerpt: String,
    val excerptMatchStart: Int,
    val excerptMatchLength: Int,
    val versionLabel: String?,
    val groupTime: LocalDateTime,
)
