package com.nidus.app.ui.model

/**
 * 公告里的一条。
 *
 * 不落库 —— [todo] / [memorial] 直接是那条数据本身,
 * 所以公告里的气泡和主界面用的是同一个组件。
 */
data class Announcement(
    /** `todo:<id>:7` 这种形状,用来记"看过"。 */
    val key: String,
    val kind: Kind,
    /** 还有几天到那个提醒点。 */
    val daysLeft: Int,
    /** 落在哪一档:21 / 7 / 1。21 档只进公告页,不弹。 */
    val milestone: Int = 21,
    val todo: Todo? = null,
    val memorial: Memorial? = null,
) {
    enum class Kind { TODO, MEMORIAL }

    /** 拿来复制 / 显示的文字。 */
    val text: String get() = todo?.text ?: memorial?.content.orEmpty()
}
