package com.nidus.app.data

import android.content.Context
import com.nidus.app.ui.model.NoteEdit
import com.nidus.app.ui.model.Todo
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.UUID

private val VERSION_DUE: DateTimeFormatter =
    DateTimeFormatter.ofPattern("yyyy年M月d日 HH:mm:ss")

/**
 * 待办的数据入口。
 *
 * 待办不属于某一天,它是"接下来要做什么",所以没有按天查询,只有全量。
 */
class TodoRepository(context: Context) {

    private val dao: TodoDao = NidusDatabase.get(context).todoDao()

    fun observeAll(): Flow<List<Todo>> =
        dao.observeAll().map { list -> list.map { it.toTodo() } }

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
                    content = edit.text,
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
            firstEdit = TodoEditEntity(
                id = UUID.randomUUID().toString(),
                todoId = id,
                text = text,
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
            edit = TodoEditEntity(
                id = UUID.randomUUID().toString(),
                todoId = id,
                text = current.text,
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
            edit = TodoEditEntity(
                id = UUID.randomUUID().toString(),
                todoId = id,
                text = text,
                due = dueMillis,
                startedAt = startedAt.toMillis(),
                savedAt = now,
            ),
        )
    }

    /** 彻底删除。 */
    suspend fun purge(id: String) {
        dao.purge(id)
    }

    /** 来源记事被彻底删除时调用:待办保留,只是不再挂着来源。 */
    suspend fun detachFromNote(noteId: String) {
        dao.detachFromNote(noteId)
    }
}

private fun LocalDateTime.toMillis(): Long =
    atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

private fun TodoEntity.toTodo(): Todo {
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
    )
}
