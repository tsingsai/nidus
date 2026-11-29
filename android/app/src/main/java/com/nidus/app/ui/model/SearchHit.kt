package com.nidus.app.ui.model

import java.time.LocalDateTime

/** 搜索范围。三个范围的数据互不相干,不混在一起。 */
enum class SearchScope {
    /** 日视图发起的搜索:只搜还在的记事。 */
    ACTIVE,

    /** 回收站发起的搜索:只搜回收站里的。 */
    TRASH,

    /** 待办页发起的搜索:只搜待办。 */
    TODO,

    /** 纪念碑谷发起的搜索:只搜纪念。 */
    MEMORIAL,
}

/**
 * 一条搜索结果。
 *
 * [excerpt] 是命中位置前后截出来的一小段文字,[excerptMatchStart] / [excerptMatchLength]
 * 标出命中的那几个字在摘录里的位置,用来画高亮。
 *
 * [text] 是完整正文(复制时用)。
 *
 * [versionLabel] 为空表示命中在**当前内容**;否则是「第 N 版」,
 * 说明这句话只存在于某一版历史里。
 *
 * [groupTime] 用来排序和分段:记事搜索用创建时间,回收站用删除时间,待办用到期时间。
 *
 * 命中的到底是记事还是待办,由 [note] / [todo] 哪个非空决定 —— 两边用不同的气泡渲染。
 */
data class SearchHit(
    val id: String,
    val text: String,
    val excerpt: String,
    val excerptMatchStart: Int,
    val excerptMatchLength: Int,
    val versionLabel: String?,
    val groupTime: LocalDateTime,
    val note: Note? = null,
    val todo: Todo? = null,
    val memorial: Memorial? = null,
)
