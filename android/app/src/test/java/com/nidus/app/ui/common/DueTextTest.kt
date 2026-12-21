package com.nidus.app.ui.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime

/**
 * 倒计时文案:ui/common/DueText.kt 的 countdownText / todoCountdown / memorialCountdown。
 * 纯 java.time,不依赖 Android。
 */
class DueTextTest {

    private val now = LocalDateTime.of(2026, 12, 19, 12, 0, 0)

    // ---------- 未来的量级 ----------

    @Test
    fun future_twoYears() {
        assertEquals("还有 2 年", countdownText(now.plusDays(800), now, onTheDay = "到期"))
    }

    @Test
    fun future_fiveMonths() {
        assertEquals("还有 5 个月", countdownText(now.plusDays(150), now, onTheDay = "到期"))
    }

    @Test
    fun future_twelveDays() {
        assertEquals("还有 12 天", countdownText(now.plusDays(12), now, onTheDay = "到期"))
    }

    @Test
    fun future_hoursMinutesSeconds() {
        val target = now.plusHours(3).plusMinutes(12).plusSeconds(5)
        assertEquals("还有 3 小时 12 分 05 秒", countdownText(target, now, onTheDay = "到期"))
    }

    @Test
    fun future_oneMinuteThirtySeconds() {
        assertEquals("还有 1 分 30 秒", countdownText(now.plusSeconds(90), now, onTheDay = "到期"))
    }

    @Test
    fun future_fortyFiveSeconds() {
        assertEquals("还有 45 秒", countdownText(now.plusSeconds(45), now, onTheDay = "到期"))
    }

    // ---------- 进位边界 ----------

    @Test
    fun boundary_sixtySecondsIsOneMinute() {
        assertEquals("还有 1 分 00 秒", countdownText(now.plusSeconds(60), now, onTheDay = "到期"))
    }

    @Test
    fun boundary_oneHour() {
        assertEquals("还有 1 小时 0 分 00 秒", countdownText(now.plusHours(1), now, onTheDay = "到期"))
    }

    @Test
    fun boundary_justUnderOneDayStaysHours() {
        val target = now.plusHours(23).plusMinutes(59).plusSeconds(59)
        assertEquals("还有 23 小时 59 分 59 秒", countdownText(target, now, onTheDay = "到期"))
    }

    @Test
    fun boundary_exactlyOneDay() {
        assertEquals("还有 1 天", countdownText(now.plusDays(1), now, onTheDay = "到期"))
    }

    // ---------- 当天 / 已过 ----------

    @Test
    fun today_earlierTodayShowsCallback() {
        assertEquals("到期", countdownText(now.minusHours(2), now, onTheDay = "到期"))
        assertEquals("是日", countdownText(now.minusHours(2), now, onTheDay = "是日"))
    }

    @Test
    fun today_exactlyNowShowsCallback() {
        assertEquals("到期", countdownText(now, now, onTheDay = "到期"))
    }

    @Test
    fun past_threeDays() {
        assertEquals("逾 3 天", countdownText(now.minusDays(3), now, onTheDay = "到期"))
    }

    @Test
    fun past_hundredDaysIsMonths() {
        assertEquals("逾 3 个月", countdownText(now.minusDays(100), now, onTheDay = "到期"))
    }

    // ---------- 待办 / 纪念的包装 ----------

    @Test
    fun todo_hasNoDueDateIsNull() {
        assertNull(todoCountdown(null, now))
    }

    @Test
    fun todo_usesDueWording() {
        assertEquals("还有 2 天", todoCountdown(now.plusDays(2), now))
        assertEquals("到期", todoCountdown(now, now))
    }

    @Test
    fun memorial_usesMemorialWording() {
        assertEquals("还有 2 天", memorialCountdown(now.plusDays(2), now))
        assertEquals("是日", memorialCountdown(now, now))
    }
}
