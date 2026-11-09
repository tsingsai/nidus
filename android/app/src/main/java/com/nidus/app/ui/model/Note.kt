package com.nidus.app.ui.model

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/**
 * 一条记事。
 *
 * 现在只是界面上用的假数据形状。接入数据库时,这三个字段会成为数据库的三列:
 *   id        -> 主键
 *   createdAt -> 时间戳
 *   content   -> 正文
 */
data class Note(
    val id: String,
    val createdAt: LocalDateTime,
    val content: String,
)

/**
 * 临时:三条假数据,用于在没有数据库时先看界面。
 * 接入数据库后删除本函数。
 */
fun sampleNotes(): List<Note> {
    val today: LocalDate = LocalDate.now()
    return listOf(
        Note(
            id = "sample-1",
            createdAt = LocalDateTime.of(today, LocalTime.of(9, 5)),
            content = "早上出门前想起昨天会上说的那件事,得问一下老师。",
        ),
        Note(
            id = "sample-2",
            createdAt = LocalDateTime.of(today, LocalTime.of(11, 30)),
            content = "中午和老师聊了论文方向,他说先做同步这块。",
        ),
        Note(
            id = "sample-3",
            createdAt = LocalDateTime.of(today, LocalTime.of(14, 20)),
            content = "今天去修了车,排了两小时队,师傅说变速箱油该换了,顺便检查了刹车,说还能跑两万公里。",
        ),
    )
}
