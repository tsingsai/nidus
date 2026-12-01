package com.nidus.app.data.db

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * 数据库口令的保管处。
 *
 * 真实口令是一串 **32 字节随机数**,它本身**不落盘**。
 * 落盘的是"用 Keystore 里的密钥把它加密之后"的那串密文。
 *
 * Keystore 里的密钥**取不出原始字节**(这是它的设计),所以:
 *   - 把手机里的文件全拷走 → 只能拿到密文,解不开
 *   - 换机 / 刷机 → Keystore 密钥消失,口令也就永远解不回来
 *
 * 后一条是加密的代价,不是缺陷;备份必须另配用户自己的口令才能跨设备。
 */
object DbKey {

    private const val KEYSTORE = "AndroidKeyStore"
    private const val KEY_ALIAS = "nidus_db_key"
    private const val PREFS = "nidus_secure"
    private const val PREF_CIPHERTEXT = "db_pass_cipher"
    private const val PREF_IV = "db_pass_iv"
    private const val GCM_TAG_BITS = 128
    private const val PASSPHRASE_BYTES = 32

    /**
     * 取出口令。第一次调用时生成并保存,之后每次都取回同一个。
     */
    fun passphrase(context: Context): ByteArray {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val savedCipher = prefs.getString(PREF_CIPHERTEXT, null)
        val savedIv = prefs.getString(PREF_IV, null)

        if (savedCipher != null && savedIv != null) {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(
                Cipher.DECRYPT_MODE,
                secretKey(),
                GCMParameterSpec(GCM_TAG_BITS, Base64.decode(savedIv, Base64.NO_WRAP)),
            )
            return cipher.doFinal(Base64.decode(savedCipher, Base64.NO_WRAP))
        }

        // 第一次:生成随机口令,用 Keystore 密钥加密后保存
        val passphrase = ByteArray(PASSPHRASE_BYTES)
        SecureRandom().nextBytes(passphrase)

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val encrypted = cipher.doFinal(passphrase)

        prefs.edit()
            .putString(PREF_CIPHERTEXT, Base64.encodeToString(encrypted, Base64.NO_WRAP))
            .putString(PREF_IV, Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
            .apply()

        return passphrase
    }

    /** 取 Keystore 里那把密钥;没有就生成一把。 */
    private fun secretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        val existing = keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry
        if (existing != null) return existing.secretKey

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return generator.generateKey()
    }
}
