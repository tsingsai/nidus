package com.nidus.app.ui.common

import java.time.Duration
import java.time.LocalDateTime
import kotlin.math.abs

/**
 * 距离到期还有多久 / 过了多久。按量级换单位:
 *
 *   超过一年   → 2 年
 *   超过一个月 → 3 个月
 *   超过一天   → 5 天
 *   一天之内   → 3 小时 12 分 05 秒
 *
 * 到期之后前面加「逾」:逾 3 天。
 */
fun dueText(due: LocalDateTime?, now: LocalDateTime = LocalDateTime.now()): String? {
    if (due == null) return null

    val seconds = Duration.between(now, due).seconds
    val past = seconds < 0
    val total = abs(seconds)
    val prefix = if (past) "逾 " else ""

    val body = when {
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

    return prefix + body
}
