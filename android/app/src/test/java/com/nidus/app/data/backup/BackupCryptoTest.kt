package com.nidus.app.data.backup

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test
import javax.crypto.AEADBadTagException

/**
 * 备份文件加解密:data/backup/BackupCrypto.kt(不依赖 Android,可在 JVM 上跑)。
 *
 * 覆盖:往返一致、文件头、随机性、错口令、篡改、截断、版本检查、口令 NFC 规范化、
 * PBKDF2 进度回调。
 */
class BackupCryptoTest {

    private val pass = "正确的口令-1234"

    @Test
    fun roundTrip() {
        val plain = "你好,Nidus!\n第二行".toByteArray(Charsets.UTF_8)
        val encrypted = BackupCrypto.encrypt(plain, pass)
        assertArrayEquals(plain, BackupCrypto.decrypt(encrypted, pass))
    }

    @Test
    fun roundTrip_emptyPlain() {
        val plain = ByteArray(0)
        val encrypted = BackupCrypto.encrypt(plain, pass)
        assertArrayEquals(plain, BackupCrypto.decrypt(encrypted, pass))
    }

    @Test
    fun format_headerAndSize() {
        val plain = byteArrayOf(1, 2, 3)
        val encrypted = BackupCrypto.encrypt(plain, pass)

        assertEquals("NIDS", String(encrypted, 0, 4, Charsets.US_ASCII))
        assertEquals(2, encrypted[4].toInt())
        // 4 魔数 + 1 版本 + 16 salt + 12 IV + (明文 3 + GCM 标签 16)
        assertEquals(4 + 1 + 16 + 12 + 3 + 16, encrypted.size)
    }

    @Test
    fun encrypt_twiceGivesDifferentBytes() {
        val plain = "同一段明文".toByteArray(Charsets.UTF_8)
        val a = BackupCrypto.encrypt(plain, pass)
        val b = BackupCrypto.encrypt(plain, pass)
        assertFalse(a.contentEquals(b))
        // 但都能用同一口令解开
        assertArrayEquals(plain, BackupCrypto.decrypt(a, pass))
        assertArrayEquals(plain, BackupCrypto.decrypt(b, pass))
    }

    @Test
    fun wrongPassphrase_fails() {
        val encrypted = BackupCrypto.encrypt("内容".toByteArray(), pass)
        assertThrows(AEADBadTagException::class.java) {
            BackupCrypto.decrypt(encrypted, "错的口令")
        }
    }

    @Test
    fun tamperedCiphertext_fails() {
        val encrypted = BackupCrypto.encrypt("内容".toByteArray(), pass)
        val bad = encrypted.copyOf()
        bad[bad.lastIndex] = (bad[bad.lastIndex].toInt() xor 0x01).toByte()
        assertThrows(AEADBadTagException::class.java) {
            BackupCrypto.decrypt(bad, pass)
        }
    }

    @Test
    fun tamperedIv_fails() {
        val encrypted = BackupCrypto.encrypt("内容".toByteArray(), pass)
        val bad = encrypted.copyOf()
        // IV 从偏移 4+1+16=21 开始
        bad[21] = (bad[21].toInt() xor 0x01).toByte()
        assertThrows(AEADBadTagException::class.java) {
            BackupCrypto.decrypt(bad, pass)
        }
    }

    @Test
    fun truncated_fails() {
        val encrypted = BackupCrypto.encrypt("内容".toByteArray(), pass)
        assertThrows(IllegalArgumentException::class.java) {
            BackupCrypto.decrypt(encrypted.copyOf(20), pass)
        }
    }

    @Test
    fun badMagic_fails() {
        val encrypted = BackupCrypto.encrypt("内容".toByteArray(), pass)
        val bad = encrypted.copyOf()
        bad[0] = 'X'.code.toByte()
        assertThrows(IllegalArgumentException::class.java) {
            BackupCrypto.decrypt(bad, pass)
        }
    }

    @Test
    fun unsupportedVersion_fails() {
        val encrypted = BackupCrypto.encrypt("内容".toByteArray(), pass)
        val bad = encrypted.copyOf()
        bad[4] = 99
        assertThrows(IllegalArgumentException::class.java) {
            BackupCrypto.decrypt(bad, pass)
        }
    }

    @Test
    fun passphrase_nfcNormalized() {
        // "café" 的两种写法:预组合 U+00E9 vs e + U+0301;应视作同一口令
        val composed = "caf\u00E9口令-1234"
        val decomposed = "cafe\u0301口令-1234"
        val plain = "同一段内容".toByteArray(Charsets.UTF_8)
        val encrypted = BackupCrypto.encrypt(plain, composed)
        assertArrayEquals(plain, BackupCrypto.decrypt(encrypted, decomposed))
    }

    @Test
    fun progressReportsEvery5000Iterations() {
        val steps = ArrayList<Int>()
        BackupCrypto.encrypt("x".toByteArray(), pass) { steps += it }
        assertEquals(5000, steps.first())
        assertEquals(100_000, steps.last())
        assertEquals(20, steps.size)
        assertEquals(listOf(5000, 10_000, 15_000), steps.take(3))
    }
}
