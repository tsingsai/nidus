package com.nidus.app.ui.model

import java.time.LocalDateTime

/**
 * 一条记事的一个版本,给「编辑记录」弹窗用。
 *
 * 第一个版本就是最初写下的那一次;之后每编辑保存一次,多一个。
 */
data class NoteEdit(
    val id: String,
    val startedAt: LocalDateTime,
    val savedAt: LocalDateTime,
    val content: String,
    /**
     * 版本之间那条分割线里写什么。**永远写"这一版的关键属性"**:
     *
     *   内容版本、创建版本   →  到期时间   -------- 2027年08月02日 16:11:11 --------
     *   勾掉 / 取消勾掉     →  状态       -------- 已完成 --------
     *
     * 记事没有这两个概念,留空即可(分割线退化成两条普通横线)。
     */
    val ruleLabel: String? = null,
)
