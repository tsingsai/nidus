package com.nidus.app.ui.model

import java.time.LocalDateTime

/**
 * 一件待办。
 *
 * 和记事的关系:记事说"发生过什么",待办说"接下来做什么"。
 * [noteId] 不为空表示它是从某条记事派生出来的。
 */
data class Todo(
    val id: String,
    val noteId: String?,
    val text: String,
    /** 到期时刻;null 表示不设。 */
    val due: LocalDateTime?,
    val done: Boolean,
    val createdAt: LocalDateTime,
)
