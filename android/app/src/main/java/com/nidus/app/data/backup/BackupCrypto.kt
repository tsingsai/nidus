package com.nidus.app.data.backup

import java.io.ByteArrayOutputStream
import java.security.SecureRandom
import java.text.Normalizer
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * `.nidus` 备份文件的加解密。
 *
 * 不依赖 Android 框架,可在 JVM 单元测试里直接跑(见 BackupCryptoTest)。
 * 文件格式:
 *   [4 字节 "NIDS"] [1 字节 版本号] [16 字节 salt] [12 字节 IV] [AES-GCM 密文]
 *
 * 口令先做 NFC 规范化再取 UTF-8 字节;PBKDF2-HMAC-SHA256,100000 次迭代出密钥。
 */
object BackupCrypto {

    const val MAGIC = "NIDS"
    const val FORMAT_VERSION = 2
    const val ITERATIONS = 100_000
    const val KEY_BYTES = 32
    const val SALT_BYTES = 16
    const val IV_BYTES = 12
    const val TAG_BITS = 128

    /** 加密。[onKeyStep] 用来报告 PBKDF2 的进度(每 5000 次一次)。 */
    fun encrypt(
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

    /**
     * 解密。口令不对 / 文件被改 → AES-GCM 校验失败抛 AEADBadTagException。
     * 文件头不对 / 太短 / 版本不支持 → IllegalArgumentException。
     */
    fun decrypt(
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
