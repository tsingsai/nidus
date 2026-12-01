package com.nidus.app.ui.common

import android.content.Context
import android.content.ContextWrapper
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity

/**
 * 从任意 Context 里找出宿主 Activity。
 * Compose 的 LocalContext 有时是包装过的,不能直接强转。
 */
fun Context.findFragmentActivity(): FragmentActivity? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is FragmentActivity) return current
        current = current.baseContext
    }
    return current as? FragmentActivity
}

/**
 * 设备上有没有可用的强生物识别(指纹)。
 *
 * 不把"密码 / 图案"算进来 —— 现在只认指纹。
 */
fun canUseBiometric(context: Context): Boolean =
    BiometricManager.from(context)
        .canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) ==
        BiometricManager.BIOMETRIC_SUCCESS

/**
 * 弹一次系统指纹验证。
 *
 * [onSuccess] 验证通过;[onFail] 用户取消或验证出错 —— 停在哪儿由调用方决定。
 *
 * 单次指纹对不上(into onAuthenticationFailed)不算失败,系统会让用户重试,
 * 只有取消 / 锁死 / 出错才走 [onFail]。
 */
fun promptBiometric(
    activity: FragmentActivity,
    title: String,
    subtitle: String,
    onSuccess: () -> Unit,
    onFail: () -> Unit,
) {
    val executor = ContextCompat.getMainExecutor(activity)

    val prompt = BiometricPrompt(
        activity,
        executor,
        object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                onSuccess()
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                onFail()
            }

            override fun onAuthenticationFailed() {
                // 手指没对上,系统会自动让重试 —— 这里什么都不做
            }
        },
    )

    val info = BiometricPrompt.PromptInfo.Builder()
        .setTitle(title)
        .setSubtitle(subtitle)
        .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
        .setNegativeButtonText("取消")
        .build()

    prompt.authenticate(info)
}
