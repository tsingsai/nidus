package com.nidus.app.data.announce

/**
 * 公告档位的纯计算 —— 不依赖 Android,可在 JVM 单元测试里直接跑
 * (见 AnnouncementRulesTest)。
 *
 * 档位 **21 / 7 / 1**:
 *
 *   21 档   剩余 ≤ 21 天          不弹,只在公告页可见
 *   7 档    剩余 ≤ 7 天           弹
 *   1 档    剩余 ≤ 24 小时且未到期  弹(按真实时间)
 *
 * 取"刚好够的**最小**档位"。区间语义:剩 6 天仍算 7 档。
 * 已逾期 / 超出 21 天 → null(不提醒)。
 */
object AnnouncementRules {

    /** 待办与纪念共用同一组档位。 */
    val TODO_MILESTONES = listOf(1, 7, 21)
    val MEMORIAL_MILESTONES = listOf(1, 7, 21)

    /**
     * 待办档位。
     *
     * @param days 到期日 - 今天(按日期,整天数;负数 = 已逾期)
     * @param hoursLeft 到期时刻 - 现在 的整小时数(Duration.toHours() 的结果)
     */
    fun todoMilestone(days: Int, hoursLeft: Long): Int? {
        if (days < 0) return null
        // 1 档按真实时间:只剩 24 小时以内
        if (hoursLeft in 0..24) return 1
        return when {
            days <= 7 -> 7
            days <= 21 -> 21
            else -> null
        }
    }

    /**
     * 纪念档位:只看日期(下一年/今年那一天的 00:00)。
     *
     * @param days 下一次那天的日期 - 今天(整天数;负数 = 已过)
     */
    fun memorialMilestone(days: Int): Int? = when {
        days < 0 -> null
        days <= 1 -> 1
        days <= 7 -> 7
        days <= 21 -> 21
        else -> null
    }
}
