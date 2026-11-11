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
)
