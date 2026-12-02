package com.nidus.app.data.memorial

import android.content.Context
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.UUID
import com.nidus.app.data.edit.EditEntity
import com.nidus.app.ui.model.Memorial
import com.nidus.app.data.db.NidusDatabase
import com.nidus.app.ui.model.SearchHit
/**
 * 碑的数据入口。
 *
 * 碑是"每年的某月某日",所以没有按天查询,只有全量(按 月、日 排好序)。
 */
class MemorialRepository(context: Context) {

    private val dao: MemorialDao = NidusDatabase.get(context).memorialDao()

    /** 当前全部纪念(不含回收站)。 */
    suspend fun all(): List<Memorial> = observeAll().first()

    fun observeAll(): Flow<List<Memorial>> =
        dao.observeAll().map { list ->
            list.map { entity ->
                entity.toMemorial(versions = dao.editCount(entity.id).coerceAtLeast(1))
            }
        }

    suspend fun byMonthDay(month: Int, day: Int): List<Memorial> =
        dao.byMonthDay(month, day).map { entity ->
            entity.toMemorial(versions = dao.editCount(entity.id).coerceAtLeast(1))
        }

    /**
     * 同一天、同一年是不是已经有一条。
     *
     * 新建之前用它拦一下 —— 直接覆盖会有歧义,让用户去编辑那一条。
     */
    suspend fun existingOn(month: Int, day: Int, year: Int): Memorial? =
        dao.byMonthDayYear(month, day, year)?.let { entity ->
            entity.toMemorial(versions = dao.editCount(entity.id).coerceAtLeast(1))
        }

    /**
     * 这一天、这一次是不是已经有一条了(新建前实时检查用)。
     *
     * [ignoreId] 是"编辑时排除自己" —— 编辑已有的那条时不该报重复。
     */
    suspend fun existsOn(month: Int, day: Int, ignoreId: String? = null): Boolean {
        val year = nextOccurrenceYear(month, day)
        val existing = dao.byMonthDayYear(month, day, year) ?: return false
        return existing.id != ignoreId
    }

    /**
     * 新建一个纪念。
     *
     * [year] 是"属于哪一年的那一次":今年这一天还没到就是今年,已经过了就是明年。
     *
     * **同一天同一年已经有的话,不新建也不覆盖** —— 返回 `false`,
     * 由界面提示"去编辑那一条"。直接覆盖会有歧义。
     */
    suspend fun create(
        month: Int,
        day: Int,
        startYear: Int,
        content: String,
    ): Boolean {
        val year = nextOccurrenceYear(month, day)
        if (dao.byMonthDayYear(month, day, year) != null) return false

        val id = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()

        dao.create(
            memorial = MemorialEntity(
                id = id,
                month = month,
                day = day,
                year = year,
                startYear = startYear,
                content = content,
                createdAt = now,
                savedAt = now,
            ),
            firstEdit = EditEntity(
                id = UUID.randomUUID().toString(),
                ownerType = EditEntity.MEMORIAL,
                ownerId = id,
                content = content,
                startedAt = now,
                savedAt = now,
            ),
        )
        return true
    }

    /** 改已有的那条。**超过一年就不让改了** —— 要写新的就新建。 */
    suspend fun update(
        id: String,
        month: Int,
        day: Int,
        startYear: Int,
        content: String,
    ) {
        val existing = dao.byId(id) ?: return
        // 可编辑窗口 = 创建时间 + 1 年
        val created = LocalDateTime.ofInstant(
            java.time.Instant.ofEpochMilli(existing.createdAt),
            java.time.ZoneId.systemDefault(),
        )
        if (!LocalDateTime.now().isBefore(created.plusYears(1))) return

        val now = System.currentTimeMillis()
        dao.edit(
            memorial = existing.copy(
                month = month,
                day = day,
                startYear = startYear,
                content = content,
                savedAt = now,
            ),
            version = EditEntity(
                id = UUID.randomUUID().toString(),
                ownerType = EditEntity.MEMORIAL,
                ownerId = id,
                content = content,
                startedAt = now,
                savedAt = now,
            ),
        )
    }

    /**
     * 搜纪念。和记事、待办一样:当前内容没命中、但某一版历史里有,也算命中。
     *
     * 排序用**那一天的日期**(月日 + 它属于的那一年)。
     */
    suspend fun search(query: String): List<SearchHit> {
        val keyword = query.trim()
        if (keyword.isEmpty()) return emptyList()

        val all = dao.observeAll().first()
        val hits = ArrayList<SearchHit>()

        all.forEach { entity ->
            val memorial = entity.toMemorial(versions = dao.editCount(entity.id).coerceAtLeast(1))

            val versions = if (entity.content.contains(keyword, ignoreCase = true)) {
                emptyList()
            } else {
                dao.observeEdits(entity.id).first()
            }
            val hitIndex = versions.indexOfLast { it.content.contains(keyword, ignoreCase = true) }

            val source = when {
                entity.content.contains(keyword, ignoreCase = true) -> entity.content
                hitIndex >= 0 -> versions[hitIndex].content
                else -> return@forEach
            }
            val at = source.indexOf(keyword, ignoreCase = true)
            if (at < 0) return@forEach

            val start = (at - 12).coerceAtLeast(0)
            val end = (at + keyword.length + 12).coerceAtMost(source.length)
            val prefix = if (start > 0) "…" else ""
            val suffix = if (end < source.length) "…" else ""
            val excerpt = prefix + source.substring(start, end) + suffix

            hits += SearchHit(
                id = memorial.id,
                text = memorial.content,
                excerpt = excerpt,
                excerptMatchStart = prefix.length + (at - start),
                excerptMatchLength = keyword.length,
                versionLabel = if (hitIndex >= 0) "第 ${hitIndex + 1} 版" else null,
                // 当前内容算一版,历史里命中的再累加;和当前正文相同的那一版**不重复计**
                matchVersionCount = 1 +
                    versions.count {
                        it.content != entity.content &&
                            it.content.contains(keyword, ignoreCase = true)
                    },
                groupTime = runCatching { LocalDate.of(memorial.year, memorial.month, memorial.day) }
                    .getOrElse { LocalDate.of(memorial.year, 1, 1) }
                    .atStartOfDay(),
                memorial = memorial,
            )
        }

        return hits.sortedByDescending { it.groupTime }
    }

    /** 移入回收站(不是真删)。 */
    suspend fun moveToTrash(id: String) {
        dao.markDeleted(id, System.currentTimeMillis())
    }

    fun observeTrash(): Flow<List<Memorial>> =
        dao.observeTrash().map { list ->
            list.map { entity ->
                entity.toMemorial(
                    versions = dao.editCount(entity.id).coerceAtLeast(1),
                    deletedAt = LocalDateTime.ofInstant(
                        java.time.Instant.ofEpochMilli(entity.deletedAt),
                        java.time.ZoneId.systemDefault(),
                    ),
                )
            }
        }

    suspend fun restore(id: String) = dao.restoreFromTrash(id)

    suspend fun purgeAllTrash() = dao.purgeAllTrashWithEdits()

    suspend fun purge(id: String) {
        dao.purge(id)
    }

    fun observeVersions(memorialId: String): Flow<List<EditEntity>> =
        dao.observeEdits(memorialId)
}

private fun MemorialEntity.toMemorial(
    versions: Int = 1,
    deletedAt: LocalDateTime? = null,
): Memorial = Memorial(
    id = id,
    month = month,
    day = day,
    year = year,
    startYear = startYear,
    content = content,
    versions = versions,
    deletedAt = deletedAt,
    createdAt = LocalDateTime.ofInstant(
        java.time.Instant.ofEpochMilli(createdAt),
        java.time.ZoneId.systemDefault(),
    ),
)

/** 创建时"下一次"这个日子的年份:今年还没到就是今年,已经过了就是明年。 */
private fun nextOccurrenceYear(month: Int, day: Int, today: LocalDate = LocalDate.now()): Int {
    val thisYear = runCatching { LocalDate.of(today.year, month, day) }.getOrNull()
    return if (thisYear != null && !thisYear.isBefore(today)) today.year else today.year + 1
}

/** 某个纪念的日子在指定年份里的实际日历日;2 月 29 日遇到平年返回 null。 */
fun Memorial.dateIn(year: Int): LocalDate? = runCatching {
    LocalDate.of(year, month, day)
}.getOrNull()
