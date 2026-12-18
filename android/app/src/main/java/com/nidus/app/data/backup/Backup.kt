package com.nidus.app.data.backup

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.security.SecureRandom
import java.text.Normalizer
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import com.nidus.app.data.announce.AnnounceSeenEntity
import com.nidus.app.data.db.NidusDatabase
import com.nidus.app.data.edit.EditEntity
import com.nidus.app.data.memorial.MemorialEntity
import com.nidus.app.data.note.NoteEntity
import com.nidus.app.data.todo.TodoEntity

/**
 * 导出全部数据。
 *
 * 流程:
 *   读库 → 变成 JSON(明文,只存在于内存) → 用**用户自己的口令**加密 → 写成文件
 *
 * 注意:这里**不复用** [DbKey] 的 Keystore 口令。那把钥匙和手机绑定,
 * 用它加密的文件换台手机就打不开了。备份必须用用户记得住的口令。
 *
 * 文件格式:
 *   [4 字节] "NIDS"
 *   [1 字节] 版本号
 *   [16 字节] salt(每次随机)
 *   [12 字节] IV(每次随机)
 *   [剩余]   AES-GCM 密文
 *
 * 备份的内容(v2):**全部文字记录** —— 记事、待办、纪念、所有版本记录、
 * 回收站里的东西、公告的"弹过"标记。界面上的颜色等纯显示信息不进备份。
 */
object Backup {

    private const val MAGIC = "NIDS"
    private const val FORMAT_VERSION = 2
    private const val ITERATIONS = 100_000
    private const val KEY_BYTES = 32
    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private const val TAG_BITS = 128

    private val FILE_STAMP: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmm")

    /** 建议的文件名,例如 nidus-2026-11-13-2226.nidus */
    fun suggestFileName(): String = "nidus-${LocalDateTime.now().format(FILE_STAMP)}.nidus"

    /**
     * 把整个库导出到 [uri]。
     *
     * [passphrase] 是用户当场输入的口令,只在这个方法里短暂存在,不落盘。
     */
    suspend fun export(
        context: Context,
        uri: Uri,
        passphrase: String,
        /** 终端式进度:每收到一行,就追加到进度面板里。 */
        onProgress: (String) -> Unit = {},
    ) = withContext(Dispatchers.IO) {
        val dao = NidusDatabase.get(context).noteDao()

        onProgress("读取 记事")
        val notes = dao.allNotesForBackup()
        onProgress("读取 记事        ${notes.size} 条")
        onProgress("读取 待办")
        val todos = dao.allTodosForBackup()
        onProgress("读取 待办        ${todos.size} 条")
        onProgress("读取 纪念")
        val memorials = dao.allMemorialsForBackup()
        onProgress("读取 纪念        ${memorials.size} 条")
        onProgress("读取 版本记录")
        val edits = dao.allEditsForBackup()
        onProgress("读取 版本记录    ${edits.size} 条")
        onProgress("读取 公告标记")
        val seen = dao.allAnnounceSeenForBackup()
        onProgress("读取 公告标记    ${seen.size} 条")
        val total = notes.size + todos.size + memorials.size + edits.size + seen.size
        onProgress("读取 完成        $total 条")

        // 明文 JSON 只活在内存里:不写临时文件、不进剪贴板
        val json = buildJson(notes, todos, memorials, edits, seen) { done ->
            onProgress("组装 JSON        $done/$total")
        }
        val plain = json.toByteArray(Charsets.UTF_8)

        val bytes = encrypt(plain, passphrase) { done ->
            onProgress("加密 密钥        $done/$ITERATIONS")
        }
        onProgress("加密 内容        完成")

        onProgress("写入文件")
        context.contentResolver.openOutputStream(uri)?.use { stream ->
            stream.write(bytes)
        } ?: error("无法写入所选位置")
        onProgress("写入 完成        ${bytes.size} 字节")
    }

    /**
     * 从 [uri] 恢复备份,**整个替换**现有数据。
     *
     * 口令不对或文件被改过时,AES-GCM 会校验失败并抛异常 —— 这时一行数据都不会动。
     * 返回恢复了多少条记事。
     *
     * 能读两种格式:v1(只有记事)与 v2(全部文字记录)。
     */
    suspend fun restore(
        context: Context,
        uri: Uri,
        passphrase: String,
        /** 终端式进度:每收到一行,就追加到进度面板里。 */
        onProgress: (String) -> Unit = {},
    ): Int =
        withContext(Dispatchers.IO) {
            onProgress("读取文件")
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: error("读不到所选文件")
            onProgress("读取文件        ${bytes.size} 字节")

            val plain = decrypt(bytes, passphrase) { done ->
                onProgress("解密 密钥        $done/$ITERATIONS")
            }
            onProgress("解密 内容        完成")
            val root = JSONObject(String(plain, Charsets.UTF_8))
            val dao = NidusDatabase.get(context).noteDao()

            if (root.optInt("version", 1) >= 2) {
                onProgress("解析 内容")
                val notes = parseNotes(root.getJSONArray("notes"))
                onProgress("解析 记事        ${notes.size} 条")
                val todos = parseTodos(root.optJSONArray("todos"))
                onProgress("解析 待办        ${todos.size} 条")
                val memorials = parseMemorials(root.optJSONArray("memorials"))
                onProgress("解析 纪念        ${memorials.size} 条")
                val edits = parseEdits(root.optJSONArray("edits"))
                onProgress("解析 版本记录    ${edits.size} 条")
                val seen = parseAnnounceSeen(root.optJSONArray("announceSeen"))
                onProgress("解析 公告标记    ${seen.size} 条")

                onProgress("写入数据库")
                dao.replaceAllV2(notes, todos, memorials, edits, seen)
                onProgress("写入 完成")
                notes.size
            } else {
                // v1:只有记事,版本记录嵌在每条记事下面
                val notesJson = root.optJSONArray("notes") ?: error("文件内容不完整")
                val notes = ArrayList<NoteEntity>(notesJson.length())
                val edits = ArrayList<EditEntity>()

                for (i in 0 until notesJson.length()) {
                    val noteJson = notesJson.getJSONObject(i)
                    val noteId = noteJson.getString("id")
                    val editsJson = noteJson.optJSONArray("edits")

                    // 老备份里没有 activeSeconds —— 那就按每一版的时间重新累加,
                    // 否则恢复之后正面会显示"用时 0 秒"。
                    var recomputedSeconds = 0L
                    if (editsJson != null) {
                        for (j in 0 until editsJson.length()) {
                            val editJson = editsJson.getJSONObject(j)
                            val startedAt = editJson.getLong("startedAt")
                            val savedAt = editJson.getLong("savedAt")
                            recomputedSeconds += ((savedAt - startedAt) / 1000).coerceAtLeast(0)

                            edits += EditEntity(
                                id = UUID.randomUUID().toString(),
                                ownerType = EditEntity.NOTE,
                                ownerId = noteId,
                                content = editJson.getString("content"),
                                startedAt = startedAt,
                                savedAt = savedAt,
                            )
                        }
                    }

                    notes += NoteEntity(
                        id = noteId,
                        content = noteJson.getString("content"),
                        createdAt = noteJson.getLong("createdAt"),
                        savedAt = noteJson.getLong("savedAt"),
                        editCount = noteJson.optInt("editCount", 0),
                        activeSeconds = noteJson.optLong("activeSeconds", recomputedSeconds)
                            .takeIf { it > 0 } ?: recomputedSeconds,
                    )
                }

                onProgress("解析 记事        ${notes.size} 条")
                // 老备份里没有待办 / 纪念 / 弹过标记 —— 恢复时这三张表清空,
                // 和"整个替换"的语义保持一致
                onProgress("写入数据库")
                dao.replaceAllV2(
                    notes = notes,
                    todos = emptyList(),
                    memorials = emptyList(),
                    edits = edits,
                    announceSeen = emptyList(),
                )
                onProgress("写入 完成")
                notes.size
            }
        }

    // ------------------------------------------------------------ 导出:组装 JSON v2

    private fun buildJson(
        notes: List<NoteEntity>,
        todos: List<TodoEntity>,
        memorials: List<MemorialEntity>,
        edits: List<EditEntity>,
        announceSeen: List<AnnounceSeenEntity>,
        report: (Int) -> Unit = {},
    ): String {
        val total = notes.size + todos.size + memorials.size + edits.size + announceSeen.size
        val step = (total / 40).coerceAtLeast(1)
        var done = 0
        fun tick() {
            done++
            if (done % step == 0 || done == total) report(done)
        }

        val root = JSONObject()
        root.put("version", FORMAT_VERSION)
        root.put("exportedAt", System.currentTimeMillis())

        val noteArray = JSONArray()
        notes.forEach { note ->
            tick()
            noteArray.put(JSONObject().apply {
                put("id", note.id)
                put("createdAt", note.createdAt)
                put("savedAt", note.savedAt)
                put("editCount", note.editCount)
                put("activeSeconds", note.activeSeconds)
                put("deletedAt", note.deletedAt)
                put("ownerId", note.ownerId)
                put("content", note.content)
            })
        }
        root.put("notes", noteArray)

        val todoArray = JSONArray()
        todos.forEach { todo ->
            tick()
            todoArray.put(JSONObject().apply {
                put("id", todo.id)
                put("noteId", todo.noteId ?: JSONObject.NULL)
                put("text", todo.text)
                put("due", todo.due)
                put("done", todo.done)
                put("archivedAt", todo.archivedAt)
                put("deletedAt", todo.deletedAt)
                put("createdAt", todo.createdAt)
                put("savedAt", todo.savedAt)
            })
        }
        root.put("todos", todoArray)

        val memorialArray = JSONArray()
        memorials.forEach { m ->
            tick()
            memorialArray.put(JSONObject().apply {
                put("id", m.id)
                put("month", m.month)
                put("day", m.day)
                put("year", m.year)
                put("startYear", m.startYear)
                put("content", m.content)
                put("deletedAt", m.deletedAt)
                put("createdAt", m.createdAt)
                put("savedAt", m.savedAt)
            })
        }
        root.put("memorials", memorialArray)

        val editArray = JSONArray()
        edits.forEach { edit ->
            tick()
            editArray.put(JSONObject().apply {
                put("id", edit.id)
                put("ownerType", edit.ownerType)
                put("ownerId", edit.ownerId)
                put("content", edit.content)
                put("due", edit.due)
                put("done", edit.done)
                put("startedAt", edit.startedAt)
                put("savedAt", edit.savedAt)
            })
        }
        root.put("edits", editArray)

        val seenArray = JSONArray()
        announceSeen.forEach { item ->
            tick()
            seenArray.put(JSONObject().apply {
                put("key", item.key)
                put("seenAt", item.seenAt)
            })
        }
        root.put("announceSeen", seenArray)

        return root.toString()
    }

    // ------------------------------------------------------------ 恢复:解析 JSON v2

    private fun parseNotes(array: JSONArray): List<NoteEntity> {
        val out = ArrayList<NoteEntity>(array.length())
        for (i in 0 until array.length()) {
            val n = array.getJSONObject(i)
            out += NoteEntity(
                id = n.getString("id"),
                content = n.getString("content"),
                createdAt = n.getLong("createdAt"),
                savedAt = n.getLong("savedAt"),
                editCount = n.optInt("editCount", 0),
                activeSeconds = n.optLong("activeSeconds", 0),
                deletedAt = n.optLong("deletedAt", 0),
                ownerId = n.optString("ownerId", "local"),
            )
        }
        return out
    }

    private fun parseTodos(array: JSONArray?): List<TodoEntity> {
        if (array == null) return emptyList()
        val out = ArrayList<TodoEntity>(array.length())
        for (i in 0 until array.length()) {
            val t = array.getJSONObject(i)
            out += TodoEntity(
                id = t.getString("id"),
                noteId = if (t.isNull("noteId")) null else t.optString("noteId").takeIf { it.isNotEmpty() },
                text = t.getString("text"),
                due = t.optLong("due", 0),
                done = t.optBoolean("done", false),
                archivedAt = t.optLong("archivedAt", 0),
                deletedAt = t.optLong("deletedAt", 0),
                createdAt = t.getLong("createdAt"),
                savedAt = t.getLong("savedAt"),
            )
        }
        return out
    }

    private fun parseMemorials(array: JSONArray?): List<MemorialEntity> {
        if (array == null) return emptyList()
        val out = ArrayList<MemorialEntity>(array.length())
        for (i in 0 until array.length()) {
            val m = array.getJSONObject(i)
            out += MemorialEntity(
                id = m.getString("id"),
                month = m.getInt("month"),
                day = m.getInt("day"),
                year = m.getInt("year"),
                startYear = m.optInt("startYear", m.getInt("year")),
                content = m.getString("content"),
                deletedAt = m.optLong("deletedAt", 0),
                createdAt = m.getLong("createdAt"),
                savedAt = m.getLong("savedAt"),
            )
        }
        return out
    }

    private fun parseEdits(array: JSONArray?): List<EditEntity> {
        if (array == null) return emptyList()
        val out = ArrayList<EditEntity>(array.length())
        for (i in 0 until array.length()) {
            val e = array.getJSONObject(i)
            out += EditEntity(
                id = e.getString("id"),
                ownerType = e.getString("ownerType"),
                ownerId = e.getString("ownerId"),
                content = e.getString("content"),
                due = e.optLong("due", 0),
                done = e.optBoolean("done", false),
                startedAt = e.getLong("startedAt"),
                savedAt = e.getLong("savedAt"),
            )
        }
        return out
    }

    private fun parseAnnounceSeen(array: JSONArray?): List<AnnounceSeenEntity> {
        if (array == null) return emptyList()
        val out = ArrayList<AnnounceSeenEntity>(array.length())
        for (i in 0 until array.length()) {
            val s = array.getJSONObject(i)
            out += AnnounceSeenEntity(
                key = s.getString("key"),
                seenAt = s.optLong("seenAt", 0),
            )
        }
        return out
    }

    private fun encrypt(
        plain: ByteArray,
        passphrase: String,
        onKeyStep: (Int) -> Unit = {},
    ): ByteArray {
        val salt = ByteArray(SALT_BYTES).also { SecureRandom().nextBytes(it) }
        val iv = ByteArray(IV_BYTES).also { SecureRandom().nextBytes(it) }
        val key = deriveKey(passphrase, salt, onKeyStep)

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
        val body = cipher.doFinal(plain)

        val out = ByteArrayOutputStream()
        out.write(MAGIC.toByteArray(Charsets.US_ASCII))
        out.write(FORMAT_VERSION)
        out.write(salt)
        out.write(iv)
        out.write(body)
        return out.toByteArray()
    }

    private fun decrypt(
        bytes: ByteArray,
        passphrase: String,
        onKeyStep: (Int) -> Unit = {},
    ): ByteArray {
        val headerSize = MAGIC.length + 1
        require(bytes.size > headerSize + SALT_BYTES + IV_BYTES) { "文件不完整" }

        val magic = String(bytes, 0, MAGIC.length, Charsets.US_ASCII)
        require(magic == MAGIC) { "这不是 Nidus 的备份文件" }

        val version = bytes[MAGIC.length].toInt()
        // v1 的文件也要能读 —— 旧备份不能因为格式升级就打不开
        require(version in 1..FORMAT_VERSION) { "备份文件版本不支持:$version" }

        val salt = bytes.copyOfRange(headerSize, headerSize + SALT_BYTES)
        val iv = bytes.copyOfRange(headerSize + SALT_BYTES, headerSize + SALT_BYTES + IV_BYTES)
        val body = bytes.copyOfRange(headerSize + SALT_BYTES + IV_BYTES, bytes.size)

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.DECRYPT_MODE,
            deriveKey(passphrase, salt, onKeyStep),
            GCMParameterSpec(TAG_BITS, iv),
        )
        // 口令错 / 文件被改 → 这里抛 AEADBadTagException
        return cipher.doFinal(body)
    }

    private fun deriveKey(
        passphrase: String,
        salt: ByteArray,
        onKeyStep: (Int) -> Unit = {},
    ): SecretKeySpec {
        // 先做 NFC 规范化再取 UTF-8 字节:
        // 保证"看起来一样"的口令在任何设备上都得到同一串字节。
        val normalized = Normalizer.normalize(passphrase, Normalizer.Form.NFC)
        return SecretKeySpec(pbkdf2(normalized.toByteArray(Charsets.UTF_8), salt, onKeyStep), "AES")
    }

    /**
     * PBKDF2-HMAC-SHA256。
     *
     * 自己实现而不是用 SecretKeyFactory:不同平台对"口令字符怎么转字节"的处理并不统一,
     * 自己转 UTF-8 才能保证备份文件在任何设备上都解得开。
     */
    private fun pbkdf2(
        password: ByteArray,
        salt: ByteArray,
        onKeyStep: (Int) -> Unit = {},
    ): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(password, "HmacSHA256"))

        val result = ByteArray(KEY_BYTES)
        var offset = 0
        var blockIndex = 1

        while (offset < KEY_BYTES) {
            mac.update(salt)
            mac.update(
                byteArrayOf(
                    (blockIndex ushr 24).toByte(),
                    (blockIndex ushr 16).toByte(),
                    (blockIndex ushr 8).toByte(),
                    blockIndex.toByte(),
                )
            )
            var u = mac.doFinal()
            val t = u.copyOf()
            for (round in 1 until ITERATIONS) {
                u = mac.doFinal(u)
                for (i in t.indices) {
                    t[i] = (t[i].toInt() xor u[i].toInt()).toByte()
                }
                if (round % 5000 == 0) onKeyStep(round)
            }
            onKeyStep(ITERATIONS)
            val length = minOf(t.size, KEY_BYTES - offset)
            System.arraycopy(t, 0, result, offset, length)
            offset += length
            blockIndex++
        }
        return result
    }
}
