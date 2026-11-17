package com.nidus.app.ui.model

import java.time.LocalDateTime

/**
 * 回收站里的一条记事。
 *
 * 和 [Note] 的区别只在多了一个 [deletedAt]:知道它是什么时候被删的。
 */
data class TrashItem(
    val id: String,
    val createdAt: LocalDateTime,
    val savedAt: LocalDateTime,
    val deletedAt: LocalDateTime,
    val editCount: Int,
    val content: String,
)
