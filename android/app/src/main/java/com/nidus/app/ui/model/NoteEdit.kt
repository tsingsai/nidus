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
     * 这一版的到期时间(待办用)。不为空时,版本之间那条分割线会把日期嵌进线里:
     *
     *     -------- 2027年08月02日 16:11:11 --------
     *
     * 记事的版本没有这个概念,留空即可。
     */
    val dueLabel: String? = null,
)
