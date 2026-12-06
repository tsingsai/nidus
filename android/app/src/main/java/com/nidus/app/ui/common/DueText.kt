package com.nidus.app.ui.common

import java.time.Duration
import java.time.LocalDateTime
import kotlin.math.abs

/**
 * 距离某个时刻还有多久 / 过了多久。**待办和纪念共用这一个函数。**
 *
 * 单位按量级换:
 *
 *   超过一年   → 2 年
 *   超过一个月 → 3 个月
 *   超过一天   → 5 天
 *   一天之内   → 3 小时 12 分 05 秒
 *
 * **到点当天的说法由调用方给**:
 *
 *   待办 → 到期(事到点了)
 *   纪念 → 是日(日子到了)
 *
 * 过了那天之后一律写「逾 N 天」。
 */
fun countdownText(
    target: LocalDateTime,
    now: LocalDateTime = LocalDateTime.now(),
    /** 到点那一天显示什么。待办传「到期」,纪念传「是日」。 */
    onTheDay: String,
): String {
    val seconds = Duration.between(now, target).seconds

    // 未来加「还有」,过去加「逾」—— 两头都有方向词,才不会只看到一串数字
    if (seconds > 0) return "还有 " + ladder(abs(seconds))

    // 已到点或已过:当天说 onTheDay,之后说"逾"
    return if (target.toLocalDate() == now.toLocalDate()) {
        onTheDay
    } else {
        "逾 " + ladder(abs(seconds))
    }
}

/** 按量级挑单位。 */
private fun ladder(total: Long): String = when {
    total >= 365L * 24 * 3600 -> "${total / (365L * 24 * 3600)} 年"
    total >= 30L * 24 * 3600 -> "${total / (30L * 24 * 3600)} 个月"
    total >= 24 * 3600 -> "${total / (24 * 3600)} 天"
    total >= 3600 -> {
        val h = total / 3600
        val m = (total % 3600) / 60
        val s = total % 60
        "$h 小时 $m 分 ${s.toString().padStart(2, '0')} 秒"
    }
    total >= 60 -> "${total / 60} 分 ${(total % 60).toString().padStart(2, '0')} 秒"
    else -> "$total 秒"
}

/** 待办用:到点那天写「到期」。 */
fun todoCountdown(due: LocalDateTime?, now: LocalDateTime = LocalDateTime.now()): String? =
    due?.let { countdownText(it, now, onTheDay = "到期") }

/** 纪念用:那一天写「是日」。目标取"下一次"的那一天 00:00。 */
fun memorialCountdown(next: LocalDateTime, now: LocalDateTime = LocalDateTime.now()): String =
    countdownText(next, now, onTheDay = "是日")
