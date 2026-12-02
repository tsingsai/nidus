package com.nidus.app.ui.model

import java.time.LocalDateTime

/**
 * 搜索范围。各个范围的数据互不相干,不混在一起。
 *
 * [label] 会显示在两处:输入框的占位提示、页面左上角的标签 ——
 * 让人一眼知道"我在搜什么",而不是搜了半天发现范围不对。
 */
enum class SearchScope(val label: String) {
    /** 日视图发起的搜索:只搜还在的记事。 */
    ACTIVE("记事搜索"),

    /** 回收站发起的搜索:只搜回收站里的。 */
    TRASH("回收站搜索"),

    /** 待办页发起的搜索:只搜待办。 */
    TODO("待办搜索"),

    /** 归档态发起的搜索:只搜已归档的待办。 */
    ARCHIVED("归档搜索"),

    /** 纪念碑谷发起的搜索:只搜纪念。 */
    MEMORIAL("纪念碑搜索"),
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
    /** 这一条一共有几版命中(含当前内容)。用来显示"共 N 版命中"。 */
    val matchVersionCount: Int = 1,
    val groupTime: LocalDateTime,
    val note: Note? = null,
    val todo: Todo? = null,
    val memorial: Memorial? = null,
)
