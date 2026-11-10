package com.nidus.app.ui.model

import java.time.LocalDateTime

/**
 * 界面用的一条记事。
 *
 * 和数据库里的 [com.nidus.app.data.NoteEntity] 一一对应,但字段类型更适合显示。
 *
 * createdAt  开始写这条的时刻(点 "+" 那一刻)
 * savedAt    点「完成」/"+"/返回,把它存下来的时刻
 *
 * 两者之差就是"用时",背面显示起止时间,正面显示用时。
 */
data class Note(
    val id: String,
    val createdAt: LocalDateTime,
    val savedAt: LocalDateTime,
    val content: String,
)
