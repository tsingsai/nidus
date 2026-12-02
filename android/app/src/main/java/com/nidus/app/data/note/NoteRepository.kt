package com.nidus.app.data.note

import android.content.Context
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId
import java.util.UUID
import com.nidus.app.data.db.NidusDatabase
import com.nidus.app.ui.model.Note
import com.nidus.app.ui.model.NoteEdit
import com.nidus.app.ui.model.SearchHit
import com.nidus.app.ui.model.SearchScope
import com.nidus.app.ui.model.TrashItem
import com.nidus.app.data.edit.EditEntity

/**
 * 界面唯一的数据入口。
 *
 * 界面只说"我要某一天的记事""帮我存一条""帮我改一条",不关心底下是数据库还是别的。
 * 以后加同步、加加密,改这一层即可,界面不用动。
 */
class NoteRepository(context: Context) {

    private val database: NidusDatabase = NidusDatabase.get(context)
    private val dao: NoteDao = database.noteDao()

    /**
     * 某一天的记事,按时间正序。
     * 边界按"零点分界"算:[当天 0:00, 次日 0:00)。
     */
    fun observeDay(date: LocalDate): Flow<List<Note>> {
        val zone = ZoneId.systemDefault()
        val start = date.atStartOfDay(zone).toInstant().toEpochMilli()
        val end = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        return dao.observeBetween(start, end).map { list -> list.map { it.toNote() } }
    }

    /** 某个月里"有记事"的那些日期。月视图用它画黑点。 */
    fun observeDatesInMonth(month: YearMonth): Flow<Set<LocalDate>> {
        val zone = ZoneId.systemDefault()
        val start = month.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val end = month.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
        return dao.observeBetween(start, end).map { list ->
            list.map { Instant.ofEpochMilli(it.createdAt).atZone(zone).toLocalDate() }.toSet()
        }
    }

    /** 某一年里"有记事"的那些月份。年视图用它画黑点。 */
    fun observeMonthsInYear(year: Int): Flow<Set<YearMonth>> {
        val zone = ZoneId.systemDefault()
        val start = LocalDate.of(year, 1, 1).atStartOfDay(zone).toInstant().toEpochMilli()
        val end = LocalDate.of(year + 1, 1, 1).atStartOfDay(zone).toInstant().toEpochMilli()
        return dao.observeBetween(start, end).map { list ->
            list.map { Instant.ofEpochMilli(it.createdAt).atZone(zone).toLocalDate() }
                .map { YearMonth.of(it.year, it.month) }
                .toSet()
        }
    }

    /** 某条记事的所有版本,给「编辑记录」弹窗用。 */
    fun observeEdits(noteId: String): Flow<List<NoteEdit>> =
        dao.observeEdits(noteId).map { list -> list.map { it.toNoteEdit() } }

    /**
     * 搜索。
     *
     * 两个范围的数据**互不相干**:[SearchScope.ACTIVE] 只搜还在的,
     * [SearchScope.TRASH] 只搜回收站里的。
     *
     * 当前正文没命中、但某一版历史里有,也算命中 —— 那种结果会带「第 N 版」标记。
     * 数据量是个人级(**几百条**),直接全量读出来在内存里筛,不必写复杂 SQL。
     */
    suspend fun search(query: String, scope: SearchScope): List<SearchHit> {
        val keyword = query.trim()
        if (keyword.isEmpty()) return emptyList()

        val zone = ZoneId.systemDefault()
        val notes = when (scope) {
            SearchScope.ACTIVE -> dao.allNotes()
            SearchScope.TRASH -> dao.allTrashNotes()
            // 待办、归档、纪念各走各的仓库,这里只处理记事
            SearchScope.TODO, SearchScope.ARCHIVED, SearchScope.MEMORIAL -> emptyList()
        }
        val editsByNote = dao.allEdits().groupBy { it.ownerId }

        val hits = ArrayList<SearchHit>()
        notes.forEach { entity ->
            val noteTime = when (scope) {
                SearchScope.ACTIVE -> LocalDateTime.ofInstant(Instant.ofEpochMilli(entity.createdAt), zone)
                SearchScope.TRASH -> LocalDateTime.ofInstant(Instant.ofEpochMilli(entity.deletedAt), zone)
                SearchScope.TODO, SearchScope.ARCHIVED, SearchScope.MEMORIAL -> LocalDateTime.now()
            }
            val note = entity.toNote()

            val inCurrent = entity.content.indexOf(keyword, ignoreCase = true)
            if (inCurrent >= 0) {
                val (excerpt, start) = excerptOf(entity.content, inCurrent, keyword.length)
                val versions = editsByNote[entity.id].orEmpty()
                hits += SearchHit(
                    id = note.id,
                    text = note.content,
                    excerpt = excerpt,
                    excerptMatchStart = start,
                    excerptMatchLength = keyword.length,
                    versionLabel = null,
                    // 当前内容算一版,历史里命中的再累加
                    // **排除和当前正文相同的那一版**,否则会多数一版:
                    // 版本表里最后一版就是当前内容,算 1 + 它 会把同一条数两遍
                    matchVersionCount = 1 +
                        versions.count {
                            it.content != entity.content &&
                                it.content.contains(keyword, ignoreCase = true)
                        },
                    groupTime = noteTime,
                    note = note,
                )
                return@forEach
            }

            // 当前正文没有,看历史版本(取最后一版命中)
            val versions = editsByNote[entity.id].orEmpty().sortedBy { it.savedAt }
            val hitIndex = versions.indexOfLast { it.content.contains(keyword, ignoreCase = true) }
            if (hitIndex < 0) return@forEach

            val version = versions[hitIndex]
            val inVersion = version.content.indexOf(keyword, ignoreCase = true)
            val (excerpt, start) = excerptOf(version.content, inVersion, keyword.length)
            hits += SearchHit(
                id = note.id,
                text = version.content,
                excerpt = excerpt,
                excerptMatchStart = start,
                excerptMatchLength = keyword.length,
                versionLabel = "第 ${hitIndex + 1} 版",
                matchVersionCount = versions.count { it.content.contains(keyword, ignoreCase = true) },
                groupTime = noteTime,
                note = note,
            )
        }

        return hits.sortedByDescending { it.groupTime }
    }

    /** 删除一条。现在是**移入回收站**,不是真删。 */
    suspend fun delete(id: String) {
        dao.markDeleted(id, System.currentTimeMillis())
    }

    /** 回收站里的记事,最近删除的在前。 */
    fun observeTrash(): Flow<List<TrashItem>> =
        dao.observeTrash().map { list -> list.map { it.toTrashItem() } }

    /** 从回收站恢复。 */
    suspend fun restore(id: String) {
        dao.restoreFromTrash(id)
    }

    /** 彻底删除一条 —— 正文和版本记录一起清掉,不可恢复。 */
    suspend fun purge(id: String) {
        // 从这条记事派生的待办要保留,只断开来源
        database.todoDao().detachFromNote(id)
        dao.purge(id)
    }

    /** 清空回收站。 */
    suspend fun purgeAllTrash() {
        dao.purgeAllTrash()
    }

    /**
     * 新建一条。
     *
     * [createdAtMillis] 是**创建时间**(点 "+" 冒出气泡的那一刻),由界面传进来;
     * 保存时间在这里取当前时刻,两者刻意分开。
     * 同时写入第一版记录 —— 编辑记录弹窗里,第一页就是最初的样子。
     *
     * 返回这条记事的 id(界面用它把这一条保持正面)。
     */
    suspend fun add(content: String, createdAtMillis: Long): String {
        val id = UUID.randomUUID().toString()
        val savedAt = System.currentTimeMillis()
        dao.upsert(
            NoteEntity(
                id = id,
                content = content,
                createdAt = createdAtMillis,
                savedAt = savedAt,
                editCount = 0,
                // 这一版从"开始写"到"保存"
                activeSeconds = ((savedAt - createdAtMillis) / 1000).coerceAtLeast(0),
            )
        )
        dao.insertEdit(
            EditEntity(
                id = UUID.randomUUID().toString(),
                ownerType = EditEntity.NOTE,
                ownerId = id,
                content = content,
                startedAt = createdAtMillis,
                savedAt = savedAt,
            )
        )
        return id
    }

    /**
     * 改一条已保存的记事。
     *
     * [startedAtMillis] 是**这一次编辑开始**的时刻,由界面传进来;
     * 保存时间在这里取当前时刻。同时追加一个版本。
     */
    suspend fun update(id: String, content: String, startedAtMillis: Long) {
        val savedAt = System.currentTimeMillis()
        dao.updateContent(id = id, content = content, savedAt = savedAt)
        // 只把这**一次**写的时间加进去,不是"首尾相减"
        dao.addActiveSeconds(id, ((savedAt - startedAtMillis) / 1000).coerceAtLeast(0))
        dao.insertEdit(
            EditEntity(
                id = UUID.randomUUID().toString(),
                ownerType = EditEntity.NOTE,
                ownerId = id,
                content = content,
                startedAt = startedAtMillis,
                savedAt = savedAt,
            )
        )
    }
}

private fun NoteEntity.toNote(): Note {
    val zone = ZoneId.systemDefault()
    return Note(
        id = id,
        createdAt = LocalDateTime.ofInstant(Instant.ofEpochMilli(createdAt), zone),
        savedAt = LocalDateTime.ofInstant(Instant.ofEpochMilli(savedAt), zone),
        editCount = editCount,
        content = content,
        activeSeconds = activeSeconds,
    )
}

private fun EditEntity.toNoteEdit(): NoteEdit {
    val zone = ZoneId.systemDefault()
    return NoteEdit(
        id = id,
        startedAt = LocalDateTime.ofInstant(Instant.ofEpochMilli(startedAt), zone),
        savedAt = LocalDateTime.ofInstant(Instant.ofEpochMilli(savedAt), zone),
        content = content,
    )
}

private fun NoteEntity.toTrashItem(): TrashItem {
    val zone = ZoneId.systemDefault()
    return TrashItem(
        id = id,
        createdAt = LocalDateTime.ofInstant(Instant.ofEpochMilli(createdAt), zone),
        savedAt = LocalDateTime.ofInstant(Instant.ofEpochMilli(savedAt), zone),
        deletedAt = LocalDateTime.ofInstant(Instant.ofEpochMilli(deletedAt), zone),
        editCount = editCount,
        content = content,
    )
}

/** 命中位置前后各取若干个字,首尾被截断的地方加省略号。 */
private const val EXCERPT_CONTEXT = 12

private fun excerptOf(text: String, index: Int, length: Int): Pair<String, Int> {
    val start = (index - EXCERPT_CONTEXT).coerceAtLeast(0)
    val end = (index + length + EXCERPT_CONTEXT).coerceAtMost(text.length)
    val prefix = if (start > 0) "…" else ""
    val suffix = if (end < text.length) "…" else ""
    val excerpt = prefix + text.substring(start, end) + suffix
    return excerpt to (prefix.length + (index - start))
}
