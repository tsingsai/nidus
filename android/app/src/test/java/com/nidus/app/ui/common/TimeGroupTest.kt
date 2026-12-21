package com.nidus.app.ui.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime

/**
 * 列表分段:ui/common/TimeGroup.kt 的 headerOf / keyOf / lineOf。
 * 只测纯函数,不碰 Compose。
 */
class TimeGroupTest {

    private val t = LocalDateTime.of(2026, 12, 21, 9, 5, 3)

    // ---------- headerOf:分段标题 ----------

    @Test
    fun header_hourHasNoHeader() {
        assertNull(TimeGroup.HOUR.headerOf(t))
    }

    @Test
    fun header_day() {
        assertEquals("2026年12月21日", TimeGroup.DAY.headerOf(t))
    }

    @Test
    fun header_month() {
        assertEquals("2026年12月", TimeGroup.MONTH.headerOf(t))
    }

    @Test
    fun header_year() {
        assertEquals("2026年", TimeGroup.YEAR.headerOf(t))
    }

    // ---------- keyOf:排序 / 分组键 ----------

    @Test
    fun key_hour() {
        assertEquals("2026122109", TimeGroup.HOUR.keyOf(t))
    }

    @Test
    fun key_day() {
        assertEquals("2026-12-21", TimeGroup.DAY.keyOf(t))
    }

    @Test
    fun key_month() {
        assertEquals("2026-12", TimeGroup.MONTH.keyOf(t))
    }

    @Test
    fun key_year() {
        assertEquals("2026", TimeGroup.YEAR.keyOf(t))
    }

    @Test
    fun key_sameMonthDifferentDaysAreEqual() {
        val other = LocalDateTime.of(2026, 12, 1, 0, 0, 0)
        assertEquals(TimeGroup.MONTH.keyOf(t), TimeGroup.MONTH.keyOf(other))
    }

    @Test
    fun key_differentYearsDiffer() {
        val lastYear = LocalDateTime.of(2025, 12, 21, 9, 5, 3)
        assertEquals(false, TimeGroup.YEAR.keyOf(t) == TimeGroup.YEAR.keyOf(lastYear))
    }

    // ---------- lineOf:气泡外面的那行时间 ----------

    @Test
    fun line_hour() {
        assertEquals("2026年12月21日 09:05:03 后", TimeGroup.HOUR.lineOf(t, "后"))
    }

    @Test
    fun line_day() {
        assertEquals("09:05:03 后", TimeGroup.DAY.lineOf(t, "后"))
    }

    @Test
    fun line_month() {
        assertEquals("21日 09:05:03 后", TimeGroup.MONTH.lineOf(t, "后"))
    }

    @Test
    fun line_year() {
        assertEquals("12月21日 09:05:03 后", TimeGroup.YEAR.lineOf(t, "后"))
    }
}
