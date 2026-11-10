package com.nidus.app.data

import android.content.Context
import com.nidus.app.ui.model.Note
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.UUID

/**
 * 界面唯一的数据入口。
 *
 * 界面只说"我要今天的记事""帮我存一条",不关心底下是数据库还是别的。
 * 以后加同步、加加密,改这一层即可,界面不用动。
 */
class NoteRepository(context: Context) {

    private val dao: NoteDao = NidusDatabase.get(context).noteDao()

    /** 所有记事,按时间正序。数据变化时自动推送新列表。 */
    fun observeAll(): Flow<List<Note>> =
        dao.observeAll().map { list -> list.map { it.toNote() } }

    /** 新建一条,返回它的 id(界面用它把这一条保持正面)。 */
    suspend fun add(content: String): String {
        val entity = NoteEntity(
            id = UUID.randomUUID().toString(),
            content = content,
            createdAt = System.currentTimeMillis(),
        )
        dao.upsert(entity)
        return entity.id
    }
}

private fun NoteEntity.toNote(): Note = Note(
    id = id,
    createdAt = LocalDateTime.ofInstant(Instant.ofEpochMilli(createdAt), ZoneId.systemDefault()),
    content = content,
)
