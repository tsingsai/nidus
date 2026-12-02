package com.nidus.app.data.announce

import android.content.Context
import com.nidus.app.data.db.NidusDatabase
import com.nidus.app.data.memorial.MemorialRepository
import com.nidus.app.data.todo.TodoRepository
import com.nidus.app.ui.model.Announcement
import kotlinx.coroutines.flow.first
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * 公告的计算。
 *
 * **不存公告本身** —— 每次从待办和纪念实时算:
 *
 *   待办   到期前 30 / 21 / 7 / 1 天提醒;**已逾期、已完成、没设日期的不提醒**
 *   纪念   距那一天 30 / 7 / 1 天提醒
 *
 * **档位是区间**:剩余天数 ≤ 30 归「30 档」,≤ 7 归「7 档」,取满足的最严一档。
 * 这样"白天才刚变成 7 天"的消息,第二天仍在这一档里,不会因为错过那一天而消失。
 */
class AnnouncementRepository(context: Context) {

    private val db = NidusDatabase.get(context)
    private val dao = db.announceSeenDao()
    private val todoRepository = TodoRepository(context)
    private val memorialRepository = MemorialRepository(context)

    /**
     * 算出现在所有的公告,不管看没看过。
     *
     * 排序:天数少的在前(1 天比 30 天急);同一天数时待办在前。
     */
    suspend fun all(today: LocalDate = LocalDate.now()): List<Announcement> {
        val result = ArrayList<Announcement>()

        todoRepository.all().forEach { todo ->
            if (todo.done) return@forEach
            val due = todo.due ?: return@forEach
            val days = ChronoUnit.DAYS.between(today, due.toLocalDate()).toInt()
            if (days < 0) return@forEach
            // 按**区间**分档:6 天仍然算「7 天档」。白天才刚落入某一档的消息,
            // 第二天还在这一档里,不会因为早上那次弹窗没带上它而丢掉。
            //
            // 例外:**「1 天档」按真实时间算**。30/21/7 这种长档位对时刻不敏感,
            // 但"还剩不到一天"必须准 —— 差几个小时是两回事。
            val hoursLeft = java.time.Duration.between(
                java.time.LocalDateTime.now(),
                due,
            ).toHours()
            val milestone = when {
                hoursLeft in 0..24 -> 1
                else -> TODO_MILESTONES.firstOrNull { days <= it } ?: return@forEach
            }
            result += Announcement(
                key = "todo:${todo.id}:$milestone",
                kind = Announcement.Kind.TODO,
                daysLeft = days,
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
                memorial = memorial,
            )
        }

        return result.sortedWith(compareBy({ it.daysLeft }, { it.kind.ordinal }))
    }

    /** 今天还没看过的那几条。 */
    suspend fun unseen(today: LocalDate = LocalDate.now()): List<Announcement> {
        val seen = dao.allKeys().toHashSet()
        return all(today).filter { it.key !in seen }
    }

    suspend fun markSeen(items: List<Announcement>) {
        val now = System.currentTimeMillis()
        items.forEach { dao.markSeen(AnnounceSeenEntity(it.key, now)) }
    }

    /** 今天的弹窗弹过没有。 */
    suspend fun popupShownToday(today: LocalDate = LocalDate.now()): Boolean =
        ("popup:$today") in dao.allKeys()

    suspend fun markPopupShown(today: LocalDate = LocalDate.now()) {
        dao.markSeen(AnnounceSeenEntity("popup:$today", System.currentTimeMillis()))
    }

    /** 清掉历史的"弹过"记录,免得表一直长。 */
    suspend fun clearOldPopupMarks() = dao.clearPopupMarks()

    companion object {
        val TODO_MILESTONES = setOf(30, 21, 7, 1)
        val MEMORIAL_MILESTONES = setOf(30, 7, 1)
    }
}
