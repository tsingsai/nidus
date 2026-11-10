package com.nidus.app.ui.model

import java.time.LocalDateTime

/**
 * 界面用的一条记事。
 *
 * 和数据库里的 [com.nidus.app.data.NoteEntity] 一一对应,但字段类型更适合显示:
 * 时间用 LocalDateTime,而不是毫秒数。转换在 NoteRepository 里做。
 */
data class Note(
    val id: String,
    val createdAt: LocalDateTime,
    val content: String,
)
