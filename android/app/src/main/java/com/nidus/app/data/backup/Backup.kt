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
import com.nidus.app.data.db.DbKey
import com.nidus.app.data.edit.EditEntity
import com.nidus.app.data.db.NidusDatabase
import com.nidus.app.data.note.NoteEntity

/**
 * 导出全部记事。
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
 */
object Backup {

    private const val MAGIC = "NIDS"
    private const val FORMAT_VERSION = 1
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
    suspend fun export(context: Context, uri: Uri, passphrase: String) = withContext(Dispatchers.IO) {
        val dao = NidusDatabase.get(context).noteDao()
        val notes = dao.allNotes()
        val edits = dao.allEdits()

        // 明文 JSON 只活在内存里:不写临时文件、不进剪贴板
        val plain = buildJson(notes, edits).toByteArray(Charsets.UTF_8)
        val bytes = encrypt(plain, passphrase)

        context.contentResolver.openOutputStream(uri)?.use { stream ->
            stream.write(bytes)
        } ?: error("无法写入所选位置")
    }

    /**
     * 从 [uri] 恢复备份,**整个替换**现有数据。
     *
     * 口令不对或文件被改过时,AES-GCM 会校验失败并抛异常 —— 这时一行数据都不会动。
     * 返回恢复了多少条记事。
     */
    suspend fun restore(context: Context, uri: Uri, passphrase: String): Int =
        withContext(Dispatchers.IO) {
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: error("读不到所选文件")

            val plain = decrypt(bytes, passphrase)
            val root = JSONObject(String(plain, Charsets.UTF_8))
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

            NidusDatabase.get(context).noteDao().replaceAll(notes, edits)
            notes.size
        }

    private fun buildJson(notes: List<NoteEntity>, edits: List<EditEntity>): String {
        val editsByNote = edits.groupBy { it.ownerId }
        val noteArray = JSONArray()

        notes.forEach { note ->
            val noteJson = JSONObject()
            noteJson.put("id", note.id)
            noteJson.put("createdAt", note.createdAt)
            noteJson.put("savedAt", note.savedAt)
            noteJson.put("editCount", note.editCount)
            noteJson.put("activeSeconds", note.activeSeconds)
            noteJson.put("content", note.content)

            val versionArray = JSONArray()
            editsByNote[note.id]?.sortedBy { it.savedAt }?.forEach { edit ->
                val editJson = JSONObject()
                editJson.put("startedAt", edit.startedAt)
                editJson.put("savedAt", edit.savedAt)
                editJson.put("content", edit.content)
                versionArray.put(editJson)
            }
            noteJson.put("edits", versionArray)
            noteArray.put(noteJson)
        }

        val root = JSONObject()
        root.put("version", FORMAT_VERSION)
        root.put("exportedAt", System.currentTimeMillis())
        root.put("notes", noteArray)
        return root.toString()
    }

    private fun encrypt(plain: ByteArray, passphrase: String): ByteArray {
        val salt = ByteArray(SALT_BYTES).also { SecureRandom().nextBytes(it) }
        val iv = ByteArray(IV_BYTES).also { SecureRandom().nextBytes(it) }
        val key = deriveKey(passphrase, salt)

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

    private fun decrypt(bytes: ByteArray, passphrase: String): ByteArray {
        val headerSize = MAGIC.length + 1
        require(bytes.size > headerSize + SALT_BYTES + IV_BYTES) { "文件不完整" }

        val magic = String(bytes, 0, MAGIC.length, Charsets.US_ASCII)
        require(magic == MAGIC) { "这不是 Nidus 的备份文件" }

        val version = bytes[MAGIC.length].toInt()
        require(version == FORMAT_VERSION) { "备份文件版本不支持：$version" }

        val salt = bytes.copyOfRange(headerSize, headerSize + SALT_BYTES)
        val iv = bytes.copyOfRange(headerSize + SALT_BYTES, headerSize + SALT_BYTES + IV_BYTES)
        val body = bytes.copyOfRange(headerSize + SALT_BYTES + IV_BYTES, bytes.size)

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, deriveKey(passphrase, salt), GCMParameterSpec(TAG_BITS, iv))
        // 口令错 / 文件被改 → 这里抛 AEADBadTagException
        return cipher.doFinal(body)
    }

    private fun deriveKey(passphrase: String, salt: ByteArray): SecretKeySpec {
        // 先做 NFC 规范化再取 UTF-8 字节:
        // 保证"看起来一样"的口令在任何设备上都得到同一串字节。
        val normalized = Normalizer.normalize(passphrase, Normalizer.Form.NFC)
        return SecretKeySpec(pbkdf2(normalized.toByteArray(Charsets.UTF_8), salt), "AES")
    }

    /**
     * PBKDF2-HMAC-SHA256。
     *
     * 自己实现而不是用 SecretKeyFactory:不同平台对"口令字符怎么转字节"的处理并不统一,
     * 自己转 UTF-8 才能保证备份文件在任何设备上都解得开。
     */
    private fun pbkdf2(password: ByteArray, salt: ByteArray): ByteArray {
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
            }
            val length = minOf(t.size, KEY_BYTES - offset)
            System.arraycopy(t, 0, result, offset, length)
            offset += length
            blockIndex++
        }
        return result
    }
}
