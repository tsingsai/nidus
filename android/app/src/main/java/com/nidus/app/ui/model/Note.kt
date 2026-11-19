package com.nidus.app.ui.model

import java.time.LocalDateTime

/**
 * 界面用的一条记事。
 *
 * createdAt  开始写这条的时刻(点 "+" 那一刻,编辑后不变)
 * savedAt    最近一次保存的时刻(编辑后会刷新)
 * editCount  编辑过几次;背面用它显示 `×N`
 */
data class Note(
    val id: String,
    val createdAt: LocalDateTime,
    val savedAt: LocalDateTime,
    val editCount: Int,
    val content: String,
    /** 写这条记事真正花掉的秒数:每一版用时的累加。 */
    val activeSeconds: Long = 0,
)
