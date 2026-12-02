package com.nidus.app.data.todo

import android.content.Context
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.UUID
import com.nidus.app.data.edit.EditEntity
import com.nidus.app.data.db.NidusDatabase
import com.nidus.app.ui.model.NoteEdit
import com.nidus.app.ui.model.SearchHit
import com.nidus.app.ui.model.Todo

private val VERSION_DUE: DateTimeFormatter =
    DateTimeFormatter.ofPattern("yyyy年MM月dd日 HH:mm:ss")

/**
 * 待办的数据入口。
 *
 * 待办不属于某一天,它是"接下来要做什么",所以没有按天查询,只有全量。
 */
class TodoRepository(context: Context) {

    private val dao: TodoDao = NidusDatabase.get(context).todoDao()
    private val appContext = context.applicationContext

    /**
     * 每天零点之后第一次进来,把已完成的自动归档。
     *
     * 用 SharedPreferences 记"上次自动归档是哪一天" —— 这是一次性的日子标记,
     * 不是业务数据,不值得为它加一张表。
     *
     * 返回这次是否真的归档了。
     */
    suspend fun autoArchiveIfNewDay(): Boolean {
        val prefs = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val today = java.time.LocalDate.now().toString()
        if (prefs.getString(KEY_LAST_AUTO_ARCHIVE, null) == today) return false

        // 先写标记再归档:万一中间崩了,也不会每次进来都重跑一遍
        prefs.edit().putString(KEY_LAST_AUTO_ARCHIVE, today).apply()
        if (dao.archivableCount() == 0) return false
        dao.archiveDone(System.currentTimeMillis())
        return true
    }

    private companion object {
        const val PREFS = "nidus_prefs"
        const val KEY_LAST_AUTO_ARCHIVE = "last_auto_archive_day"
    }

    /** 当前全部待办(不含回收站)。公告要算一遍,所以给一个挂起版本。 */
    suspend fun all(): List<Todo> = observeAll().first()

    fun observeAll(): Flow<List<Todo>> =
        dao.observeAll().map { list ->
            list.map { entity ->
                entity.toTodo(versions = dao.editCount(entity.id).coerceAtLeast(1))
            }
        }

    /**
     * 一条待办的修改记录。
     *
     * 复用了记事的版本弹窗,所以这里转成 [NoteEdit] 的形状;
     * 待办没有"开始写"那一刻,所以 startedAt 和 savedAt 取同一个值。
     */
    fun observeVersions(todoId: String): Flow<List<NoteEdit>> =
        dao.observeEdits(todoId).map { list ->
            list.mapIndexed { index, edit ->
                val moment = LocalDateTime.ofInstant(
                    Instant.ofEpochMilli(edit.savedAt),
                    ZoneId.systemDefault(),
                )
                val due = if (edit.due == 0L) {
                    null
                } else {
                    LocalDateTime.ofInstant(Instant.ofEpochMilli(edit.due), ZoneId.systemDefault())
                }
                // 只有一个时间、又不是第一条 —— 那是"勾掉/取消勾掉",线里写状态
                val isStatusVersion = index > 0 && edit.startedAt == edit.savedAt
                NoteEdit(
                    id = edit.id,
                    startedAt = LocalDateTime.ofInstant(
                        Instant.ofEpochMilli(edit.startedAt),
                        ZoneId.systemDefault(),
                    ),
                    savedAt = moment,
                    content = edit.content,
                    ruleLabel = if (isStatusVersion) {
                        if (edit.done) "已完成" else "取消完成"
                    } else {
                        due?.format(VERSION_DUE)
                    },
                )
            }
        }

    /** 新建。[noteId] 为空表示手动添加;不为空表示从那条记事派生。 */
    suspend fun create(text: String, due: LocalDateTime?, noteId: String?): String {
        val id = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        val dueMillis = due?.toMillis() ?: 0L
        dao.create(
            todo = TodoEntity(
                id = id,
                noteId = noteId,
                text = text,
                due = dueMillis,
                done = false,
                createdAt = now,
                savedAt = now,
            ),
            firstEdit = EditEntity(
                id = UUID.randomUUID().toString(),
                ownerType = EditEntity.TODO,
                ownerId = id,
                content = text,
                due = dueMillis,
                // 创建没有"开始编辑"这一刻,两个时间相同
                startedAt = now,
                savedAt = now,
            ),
        )
        return id
    }

    /**
     * 勾掉 / 取消勾掉。
     *
     * **也记一版**:文字和日期都没变,变的是状态,所以这一版只有一个时间,
     * 与"创建"那一条同形。
     */
    suspend fun setDone(id: String, done: Boolean) {
        val current = dao.byId(id) ?: return
        val now = System.currentTimeMillis()
        dao.setDoneWithVersion(
            id = id,
            done = done,
            savedAt = now,
            edit = EditEntity(
                id = UUID.randomUUID().toString(),
                ownerType = EditEntity.TODO,
                ownerId = id,
                content = current.text,
                due = current.due,
                done = done,
                // 一瞬间的动作,没有"开始改、保存"两段
                startedAt = now,
                savedAt = now,
            ),
        )
    }

    /**
     * 改文字 / 日期。会追加一版。
     *
     * [startedAt] 是打开编辑卡片的时刻 —— 用来算这一版改了多少秒。
     */
    suspend fun update(id: String, text: String, due: LocalDateTime?, startedAt: LocalDateTime) {
        val now = System.currentTimeMillis()
        val dueMillis = due?.toMillis() ?: 0L
        dao.edit(
            id = id,
            text = text,
            due = dueMillis,
            startedAt = startedAt.toMillis(),
            savedAt = now,
            edit = EditEntity(
                id = UUID.randomUUID().toString(),
                ownerType = EditEntity.TODO,
                ownerId = id,
                content = text,
                due = dueMillis,
                startedAt = startedAt.toMillis(),
                savedAt = now,
            ),
        )
    }

    /**
     * 搜待办。和记事那边的规则一致:当前内容没命中、但某一版历史里有,也算命中。
     *
     * 分段和排序用**到期时间**;没设日期的用创建时间,统一落在最后。
     */
    suspend fun search(query: String): List<SearchHit> {
        val keyword = query.trim()
        if (keyword.isEmpty()) return emptyList()

        val todos = dao.observeAll().first()
        val hits = ArrayList<SearchHit>()

        todos.forEach { entity ->
            val todo = entity.toTodo(versions = dao.editCount(entity.id).coerceAtLeast(1))
            // 先看当前内容;没命中再翻历史版本
            val versions = if (entity.text.contains(keyword, ignoreCase = true)) {
                emptyList()
            } else {
                dao.observeEdits(entity.id).first()
            }
            val hitIndex = versions.indexOfLast { it.content.contains(keyword, ignoreCase = true) }

            val source = when {
                entity.text.contains(keyword, ignoreCase = true) -> entity.text
                hitIndex >= 0 -> versions[hitIndex].content
                else -> return@forEach
            }
            val at = source.indexOf(keyword, ignoreCase = true)
            if (at < 0) return@forEach

            val (excerpt, start) = excerptOf(source, at, keyword.length)
            hits += SearchHit(
                id = todo.id,
                text = todo.text,
                excerpt = excerpt,
                excerptMatchStart = start,
                excerptMatchLength = keyword.length,
                versionLabel = if (hitIndex >= 0) "第 ${hitIndex + 1} 版" else null,
                // 当前内容算一版,历史里命中的再累加 —— 用来显示"共 N 版命中"
                matchVersionCount = 1 +
                    versions.count {
                        it.content != entity.text &&
                            it.content.contains(keyword, ignoreCase = true)
                    },
                // 待办按到期时间排序;没设日期的用创建时间,自然落在最后
                groupTime = todo.due ?: todo.createdAt,
                todo = todo,
            )
        }

        return hits.sortedByDescending { it.groupTime }
    }

    /**
     * 搜**归档**里的待办。
     *
     * 和待办搜索一样,**历史版本也搜** —— 一条待办归档前改过几版,
     * 那几版里的字同样应该搜得到。
     *
     * 排序用归档时间 —— 归档是往回看,和待办页的"到期时间"不是一回事。
     */
    suspend fun searchArchived(query: String): List<SearchHit> {
        val keyword = query.trim()
        if (keyword.isEmpty()) return emptyList()

        val hits = ArrayList<SearchHit>()
        dao.observeArchived().first().forEach { entity ->
            val versions = if (entity.text.contains(keyword, ignoreCase = true)) {
                emptyList()
            } else {
                dao.observeEdits(entity.id).first()
            }
            val hitIndex = versions.indexOfLast { it.content.contains(keyword, ignoreCase = true) }

            val source = when {
                entity.text.contains(keyword, ignoreCase = true) -> entity.text
                hitIndex >= 0 -> versions[hitIndex].content
                else -> return@forEach
            }
            val at = source.indexOf(keyword, ignoreCase = true)
            if (at < 0) return@forEach

            val (excerpt, start) = excerptOf(source, at, keyword.length)
            val archivedAt = LocalDateTime.ofInstant(
                Instant.ofEpochMilli(entity.archivedAt),
                ZoneId.systemDefault(),
            )
            hits += SearchHit(
                id = entity.id,
                text = entity.text,
                excerpt = excerpt,
                excerptMatchStart = start,
                excerptMatchLength = keyword.length,
                versionLabel = if (hitIndex >= 0) "第 ${hitIndex + 1} 版" else null,
                // 当前内容算一版,历史里命中的再累加 —— 用来显示"共 N 版命中"
                matchVersionCount = 1 +
                    versions.count {
                        it.content != entity.text &&
                            it.content.contains(keyword, ignoreCase = true)
                    },
                groupTime = archivedAt,
                todo = entity.toTodo(
                    versions = dao.editCount(entity.id).coerceAtLeast(1),
                    archivedAt = archivedAt,
                ),
            )
        }
        return hits.sortedByDescending { it.groupTime }
    }

    /** 命中位置前后各取若干个字,首尾被截断的地方加省略号。 */
    private fun excerptOf(text: String, index: Int, length: Int): Pair<String, Int> {
        val start = (index - 12).coerceAtLeast(0)
        val end = (index + length + 12).coerceAtMost(text.length)
        val prefix = if (start > 0) "…" else ""
        val suffix = if (end < text.length) "…" else ""
        return (prefix + text.substring(start, end) + suffix) to
            (prefix.length + (index - start))
    }

    /** 把已完成的全部归档。 */
    suspend fun archiveDone() = dao.archiveDone(System.currentTimeMillis())

    suspend fun archivableCount(): Int = dao.archivableCount()

    suspend fun unarchive(id: String) = dao.unarchive(id)

    /** 归档记录:只读,按归档时间倒序。 */
    fun observeArchived(): Flow<List<Todo>> = dao.observeArchived().map { list ->
        list.map { entity ->
            entity.toTodo(
                versions = dao.editCount(entity.id).coerceAtLeast(1),
                archivedAt = LocalDateTime.ofInstant(
                    Instant.ofEpochMilli(entity.archivedAt),
                    ZoneId.systemDefault(),
                ),
            )
        }
    }

    /** 移入回收站(不是真删)。 */
    suspend fun moveToTrash(id: String) {
        dao.markDeleted(id, System.currentTimeMillis())
    }

    fun observeTrash(): Flow<List<Todo>> =
        dao.observeTrash().map { list ->
            list.map { entity ->
                entity.toTodo(
                    versions = dao.editCount(entity.id).coerceAtLeast(1),
                    deletedAt = LocalDateTime.ofInstant(
                        Instant.ofEpochMilli(entity.deletedAt),
                        ZoneId.systemDefault(),
                    ),
                )
            }
        }

    suspend fun restore(id: String) = dao.restoreFromTrash(id)

    /** 彻底删除。 */
    suspend fun purge(id: String) {
        dao.purge(id)
    }

    suspend fun purgeAllTrash() = dao.purgeAllTrashWithEdits()

    /** 来源记事被彻底删除时调用:待办保留,只是不再挂着来源。 */
    suspend fun detachFromNote(noteId: String) {
        dao.detachFromNote(noteId)
    }
}

private fun LocalDateTime.toMillis(): Long =
    atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

private fun TodoEntity.toTodo(
    versions: Int = 1,
    deletedAt: LocalDateTime? = null,
    archivedAt: LocalDateTime? = null,
): Todo {
    val zone = ZoneId.systemDefault()
    return Todo(
        id = id,
        noteId = noteId,
        text = text,
        due = if (due == 0L) {
            null
        } else {
            LocalDateTime.ofInstant(Instant.ofEpochMilli(due), zone)
        },
        done = done,
        createdAt = LocalDateTime.ofInstant(Instant.ofEpochMilli(createdAt), zone),
        versions = versions,
        deletedAt = deletedAt,
        archivedAt = archivedAt,
    )
}
