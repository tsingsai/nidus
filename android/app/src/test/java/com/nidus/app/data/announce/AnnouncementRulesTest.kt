package com.nidus.app.data.announce

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 公告档位:data/announce/AnnouncementRules.kt。
 *
 * 规格 §5.19:21 档 = 剩余 ≤21 天(不弹);7 档 = 剩余 ≤7 天(弹);
 * 1 档 = 剩余 ≤24 小时且未到期(弹,按真实时间)。取刚好够的最小档位。
 */
class AnnouncementRulesTest {

    // ---------- 待办 ----------

    @Test
    fun todo_21daysIsBand21() {
        assertEquals(21, AnnouncementRules.todoMilestone(days = 21, hoursLeft = 500))
    }

    @Test
    fun todo_8daysIsBand21() {
        assertEquals(21, AnnouncementRules.todoMilestone(days = 8, hoursLeft = 190))
    }

    @Test
    fun todo_7daysIsBand7() {
        assertEquals(7, AnnouncementRules.todoMilestone(days = 7, hoursLeft = 160))
    }

    @Test
    fun todo_2daysIsBand7() {
        assertEquals(7, AnnouncementRules.todoMilestone(days = 2, hoursLeft = 50))
    }

    @Test
    fun todo_25hoursIsBand7() {
        // 还不够 24 小时,按真实时间不算 1 档
        assertEquals(7, AnnouncementRules.todoMilestone(days = 1, hoursLeft = 25))
    }

    @Test
    fun todo_24hoursIsBand1() {
        assertEquals(1, AnnouncementRules.todoMilestone(days = 1, hoursLeft = 24))
    }

    @Test
    fun todo_5hoursIsBand1() {
        assertEquals(1, AnnouncementRules.todoMilestone(days = 0, hoursLeft = 5))
    }

    @Test
    fun todo_0hoursIsBand1() {
        assertEquals(1, AnnouncementRules.todoMilestone(days = 0, hoursLeft = 0))
    }

    @Test
    fun todo_overdueIsNull() {
        assertNull(AnnouncementRules.todoMilestone(days = -1, hoursLeft = 5))
    }

    @Test
    fun todo_beyond21DaysIsNull() {
        assertNull(AnnouncementRules.todoMilestone(days = 22, hoursLeft = 520))
    }

    // ---------- 纪念 ----------

    @Test
    fun memorial_21daysIsBand21() {
        assertEquals(21, AnnouncementRules.memorialMilestone(21))
    }

    @Test
    fun memorial_8daysIsBand21() {
        assertEquals(21, AnnouncementRules.memorialMilestone(8))
    }

    @Test
    fun memorial_7daysIsBand7() {
        assertEquals(7, AnnouncementRules.memorialMilestone(7))
    }

    @Test
    fun memorial_2daysIsBand7() {
        assertEquals(7, AnnouncementRules.memorialMilestone(2))
    }

    @Test
    fun memorial_tomorrowIsBand1() {
        // 明天 00:00 距今 ≤24 小时
        assertEquals(1, AnnouncementRules.memorialMilestone(1))
    }

    @Test
    fun memorial_todayIsBand1() {
        assertEquals(1, AnnouncementRules.memorialMilestone(0))
    }

    @Test
    fun memorial_overdueIsNull() {
        assertNull(AnnouncementRules.memorialMilestone(-1))
    }

    @Test
    fun memorial_beyond21DaysIsNull() {
        assertNull(AnnouncementRules.memorialMilestone(22))
    }
}
