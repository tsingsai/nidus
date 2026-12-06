package com.nidus.app.data.announce

import android.content.Context
import com.nidus.app.data.db.NidusDatabase
import com.nidus.app.data.memorial.MemorialRepository
import com.nidus.app.data.todo.TodoRepository
import com.nidus.app.ui.model.Announcement
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

/**
 * 公告的计算。
 *
 * **公告本身不落库** —— 每次从待办和纪念实时算。
 * 库里只记"哪一条已经弹过",避免同一条反复弹。
 *
 * 档位 **21 / 7 / 1**:
 *
 *   21 档   剩余 ≤ 21 天 —— 只在公告页里能看到,不弹
 *   7 档    剩余 ≤ 7 天  —— 弹
 *   1 档    剩余 ≤ 24 小时且未到期 —— 弹(按真实时间,不是按天)
 *
 * **档位是区间**:剩 6 天仍算 7 档。这样"白天才刚落入某一档"的消息,
 * 第二天还在这一档里,不会因为当天弹过就消失。
 *
 * 不提醒:已完成、已逾期、没设日期。
 */
class AnnouncementRepository(context: Context) {

    private val dao = NidusDatabase.get(context).announceSeenDao()
    private val todoRepository = TodoRepository(context)
    private val memorialRepository = MemorialRepository(context)

    /**
     * 现在处于 21 / 7 / 1 档的全部条目。
     *
     * 排序:天数少的在前;同一天数时待办在前。
     */
    suspend fun all(now: LocalDateTime = LocalDateTime.now()): List<Announcement> {
        val today = now.toLocalDate()
        val result = ArrayList<Announcement>()

        todoRepository.all().forEach { todo ->
            if (todo.done) return@forEach
            val due = todo.due ?: return@forEach
            val days = ChronoUnit.DAYS.between(today, due.toLocalDate()).toInt()
            // 逾期不提醒
            if (days < 0) return@forEach

            val hoursLeft = Duration.between(now, due).toHours()
            val milestone = when {
                // 1 档按真实时间:还剩不到一天
                hoursLeft in 0..24 -> 1
                else -> TODO_MILESTONES.firstOrNull { days <= it } ?: return@forEach
            }
            result += Announcement(
                key = "todo:${todo.id}:$milestone",
                kind = Announcement.Kind.TODO,
                daysLeft = days,
                milestone = milestone,
                todo = todo,
            )
        }

        memorialRepository.all().forEach { memorial ->
            val date = runCatching { LocalDate.of(today.year, memorial.month, memorial.day) }
                .getOrNull() ?: return@forEach
            val next = if (date.isBefore(today)) date.plusYears(1) else date
            val days = ChronoUnit.DAYS.between(today, next).toInt()
            val milestone = MEMORIAL_MILESTONES.firstOrNull { days <= it } ?: return@forEach
            result += Announcement(
                key = "memorial:${memorial.id}:$milestone",
                kind = Announcement.Kind.MEMORIAL,
                daysLeft = days,
                milestone = milestone,
                memorial = memorial,
            )
        }

        return result.sortedWith(compareBy({ it.daysLeft }, { it.kind.ordinal }))
    }

    /** 7 天内要到来的 —— 单击「告」和公告页的默认视图都用这一份。 */
    suspend fun within7(now: LocalDateTime = LocalDateTime.now()): List<Announcement> =
        all(now).filter { it.daysLeft <= 7 }

    /**
     * 这次该弹的:7 档和 1 档里**还没弹过**的。
     *
     * 21 档不弹,只在公告页里看。
     */
    suspend fun newlyPopped(now: LocalDateTime = LocalDateTime.now()): List<Announcement> {
        val popped = dao.allKeys().toHashSet()
        return all(now)
            .filter { it.milestone != 21 && it.key !in popped }
            .sortedWith(compareBy({ it.daysLeft }, { it.kind.ordinal }))
    }

    /** 记下"这些已经弹过"。 */
    suspend fun markPopped(items: List<Announcement>) {
        val at = System.currentTimeMillis()
        items.forEach { dao.markSeen(AnnounceSeenEntity(it.key, at)) }
    }

    /**
     * 「告」按钮上的红点数字,跟着待办的变化实时更新。
     *
     * 只数**7 天内、未完成、有日期**的待办;纪念不计入。
     */
    fun observeRedDot(now: LocalDateTime = LocalDateTime.now()): Flow<Int> {
        val today = now.toLocalDate()
        return todoRepository.observeAll().map { list ->
            list.count { todo ->
                val due = todo.due
                !todo.done && due != null &&
                    ChronoUnit.DAYS.between(today, due.toLocalDate()).toInt() in 0..7
            }
        }
    }

    /**
     * 「告」按钮上的红点数字:同一件事的挂起版本(一次性算)。
     */
    suspend fun redDotCount(now: LocalDateTime = LocalDateTime.now()): Int {
        val today = now.toLocalDate()
        return todoRepository.all().count { todo ->
            val due = todo.due
            !todo.done && due != null &&
                ChronoUnit.DAYS.between(today, due.toLocalDate()).toInt() in 0..7
        }
    }

    companion object {
        /** 待办与纪念共用同一组档位。 */
        val TODO_MILESTONES = listOf(21, 7, 1)
        val MEMORIAL_MILESTONES = listOf(21, 7, 1)
    }
}
