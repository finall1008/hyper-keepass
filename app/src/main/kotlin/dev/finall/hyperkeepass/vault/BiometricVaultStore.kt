package dev.finall.hyperkeepass.vault

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import java.security.KeyStore
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Supported quick-unlock mechanisms on the current device.
 * Strong biometrics are preferred; when unavailable, secure lock screen credentials
 * (PIN / pattern / password) are used as a fallback.
 */
enum class QuickUnlockMethod {
    BIOMETRIC,
    DEVICE_CREDENTIAL,
    NONE,
    ;

    val isAvailable: Boolean
        get() = this != NONE

    val displayName: String
        get() = when (this) {
            BIOMETRIC -> "指纹"
            DEVICE_CREDENTIAL -> "锁屏密码"
            NONE -> "快速解锁"
        }

    val oneTapButtonLabel: String
        get() = when (this) {
            BIOMETRIC -> "指纹一键解锁"
            DEVICE_CREDENTIAL -> "锁屏密码一键解锁"
            NONE -> "快速解锁"
        }

    val verifyButtonLabel: String
        get() = when (this) {
            BIOMETRIC -> "指纹验证解锁"
            DEVICE_CREDENTIAL -> "锁屏密码解锁"
            NONE -> "验证解锁"
        }
}

internal object QuickUnlockPolicy {
    const val MODE_BIOMETRIC = "biometric"
    const val MODE_DEVICE_CREDENTIAL = "device_credential"

    fun resolveAvailableMethod(
        biometricStrongStatus: Int,
        deviceCredentialStatus: Int,
    ): QuickUnlockMethod = when {
        biometricStrongStatus == BiometricManager.BIOMETRIC_SUCCESS -> QuickUnlockMethod.BIOMETRIC
        deviceCredentialStatus == BiometricManager.BIOMETRIC_SUCCESS -> QuickUnlockMethod.DEVICE_CREDENTIAL
        else -> QuickUnlockMethod.NONE
    }

    fun parseStoredMode(storedMode: String?): QuickUnlockMethod = when (storedMode) {
        null, "", MODE_BIOMETRIC -> QuickUnlockMethod.BIOMETRIC
        MODE_DEVICE_CREDENTIAL -> QuickUnlockMethod.DEVICE_CREDENTIAL
        else -> QuickUnlockMethod.NONE
    }

    fun serializeMode(method: QuickUnlockMethod): String = when (method) {
        QuickUnlockMethod.BIOMETRIC -> MODE_BIOMETRIC
        QuickUnlockMethod.DEVICE_CREDENTIAL -> MODE_DEVICE_CREDENTIAL
        QuickUnlockMethod.NONE -> ""
    }

    fun resolveBoundMethod(
        hasStoredCredential: Boolean,
        storedMode: String?,
        biometricStrongStatus: Int,
        deviceCredentialStatus: Int,
    ): QuickUnlockMethod {
        if (!hasStoredCredential) return QuickUnlockMethod.NONE
        val parsed = parseStoredMode(storedMode)
        return when (parsed) {
            QuickUnlockMethod.BIOMETRIC ->
                if (biometricStrongStatus == BiometricManager.BIOMETRIC_SUCCESS) {
                    QuickUnlockMethod.BIOMETRIC
                } else {
                    QuickUnlockMethod.NONE
                }
            QuickUnlockMethod.DEVICE_CREDENTIAL ->
                if (deviceCredentialStatus == BiometricManager.BIOMETRIC_SUCCESS) {
                    QuickUnlockMethod.DEVICE_CREDENTIAL
                } else {
                    QuickUnlockMethod.NONE
                }
            QuickUnlockMethod.NONE -> QuickUnlockMethod.NONE
        }
    }

    fun allowedAuthenticatorsFor(method: QuickUnlockMethod): Int = when (method) {
        QuickUnlockMethod.BIOMETRIC -> BiometricManager.Authenticators.BIOMETRIC_STRONG
        QuickUnlockMethod.DEVICE_CREDENTIAL -> BiometricManager.Authenticators.DEVICE_CREDENTIAL
        QuickUnlockMethod.NONE -> 0
    }

    fun keyAuthTypeFor(method: QuickUnlockMethod): Int = when (method) {
        QuickUnlockMethod.BIOMETRIC -> KeyProperties.AUTH_BIOMETRIC_STRONG
        QuickUnlockMethod.DEVICE_CREDENTIAL -> KeyProperties.AUTH_DEVICE_CREDENTIAL
        QuickUnlockMethod.NONE -> 0
    }

    fun shouldSetNegativeButton(method: QuickUnlockMethod): Boolean =
        method == QuickUnlockMethod.BIOMETRIC

    fun shouldInvalidateOnBiometricEnrollment(method: QuickUnlockMethod): Boolean =
        method == QuickUnlockMethod.BIOMETRIC
}

/**
 * Clean, bug-free Android Keystore + BiometricPrompt credential store.
 * Always allocates a brand-new Cipher (and lets Android Keystore generate a fresh random IV)
 * on every encryption call, completely eliminating KeePassDX's "IV has already been used" crash.
 * Supports strong biometrics and falls back to lock screen credentials (PIN / pattern / password)
 * on devices without available biometrics.
 */
class BiometricVaultStore(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun availableMethod(): QuickUnlockMethod {
        val mgr = BiometricManager.from(appContext)
        return QuickUnlockPolicy.resolveAvailableMethod(
            biometricStrongStatus = mgr.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG),
            deviceCredentialStatus = mgr.canAuthenticate(BiometricManager.Authenticators.DEVICE_CREDENTIAL),
        )
    }

    fun isBiometricAvailable(): Boolean = availableMethod().isAvailable

    fun boundMethod(databaseUri: String): QuickUnlockMethod {
        if (databaseUri.isBlank()) return QuickUnlockMethod.NONE
        val id = keyHash(databaseUri)
        val hasStored = hasStoredMaterial(id)
        val storedMode = prefs.getString("mode_$id", null)
        val mgr = BiometricManager.from(appContext)
        return QuickUnlockPolicy.resolveBoundMethod(
            hasStoredCredential = hasStored,
            storedMode = storedMode,
            biometricStrongStatus = mgr.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG),
            deviceCredentialStatus = mgr.canAuthenticate(BiometricManager.Authenticators.DEVICE_CREDENTIAL),
        )
    }

    fun hasBoundCredential(databaseUri: String): Boolean = boundMethod(databaseUri).isAvailable

    fun clearCredential(databaseUri: String) {
        if (databaseUri.isBlank()) return
        val id = keyHash(databaseUri)
        prefs.edit()
            .remove("ct_$id")
            .remove("iv_$id")
            .remove("mode_$id")
            .apply()
        runCatching {
            val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            val alias = aliasFor(id)
            if (ks.containsAlias(alias)) ks.deleteEntry(alias)
        }
    }

    fun clearAll() {
        prefs.edit().clear().apply()
        runCatching {
            val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            val aliases = ks.aliases().toList().filter { it.startsWith(ALIAS_PREFIX) }
            aliases.forEach { ks.deleteEntry(it) }
        }
    }

    /**
     * Prompts biometric or lock screen credential authentication and encrypts [masterPassword]
     * with a brand-new AES-GCM Cipher.
     */
    fun enrollBiometric(
        activity: FragmentActivity,
        databaseUri: String,
        masterPassword: String,
        title: String? = null,
        subtitle: String? = null,
        onSuccess: (QuickUnlockMethod) -> Unit,
        onError: (String) -> Unit,
    ) {
        val method = availableMethod()
        if (!method.isAvailable) {
            onError("当前设备未开启指纹或锁屏密码")
            return
        }
        val id = keyHash(databaseUri)
        val alias = aliasFor(id)

        val cipher = try {
            // Recreate fresh key so invalidated keys never block re-enrollment
            val key = createFreshKey(alias, method)
            Cipher.getInstance(TRANSFORMATION).apply {
                init(Cipher.ENCRYPT_MODE, key)
            }
        } catch (e: Exception) {
            onError("初始化安全密钥失败：${e.message ?: e.javaClass.simpleName}")
            return
        }

        val resolvedTitle = title ?: when (method) {
            QuickUnlockMethod.BIOMETRIC -> "绑定指纹解锁"
            QuickUnlockMethod.DEVICE_CREDENTIAL -> "绑定锁屏密码解锁"
            QuickUnlockMethod.NONE -> "绑定快速解锁"
        }
        val resolvedSubtitle = subtitle ?: when (method) {
            QuickUnlockMethod.BIOMETRIC -> "验证指纹后下次可直接解锁密码库"
            QuickUnlockMethod.DEVICE_CREDENTIAL -> "验证锁屏密码后下次可直接解锁密码库"
            QuickUnlockMethod.NONE -> "验证后下次可直接解锁密码库"
        }

        val executor = ContextCompat.getMainExecutor(activity)
        val prompt = BiometricPrompt(
            activity,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    try {
                        val authCipher = result.cryptoObject?.cipher
                            ?: error("未返回加密对象")
                        val ciphertext = authCipher.doFinal(masterPassword.toByteArray(Charsets.UTF_8))
                        val iv = authCipher.iv ?: error("未生成随机 IV")
                        prefs.edit()
                            .putString("ct_$id", Base64.encodeToString(ciphertext, Base64.NO_WRAP))
                            .putString("iv_$id", Base64.encodeToString(iv, Base64.NO_WRAP))
                            .putString("mode_$id", QuickUnlockPolicy.serializeMode(method))
                            .apply()
                        onSuccess(method)
                    } catch (e: Exception) {
                        clearCredential(databaseUri)
                        onError("保存${method.displayName}凭据失败：${e.message ?: e.javaClass.simpleName}")
                    }
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    if (errorCode == BiometricPrompt.ERROR_USER_CANCELED ||
                        errorCode == BiometricPrompt.ERROR_CANCELED ||
                        errorCode == BiometricPrompt.ERROR_NEGATIVE_BUTTON
                    ) {
                        onError("已取消${method.displayName}验证")
                    } else {
                        onError(errString.toString())
                    }
                }
            },
        )

        val promptInfo = buildPromptInfo(
            method = method,
            title = resolvedTitle,
            subtitle = resolvedSubtitle,
            negativeButtonText = "取消",
        )

        prompt.authenticate(promptInfo, BiometricPrompt.CryptoObject(cipher))
    }

    /**
     * Prompts biometric or lock screen credential authentication and decrypts the bound master
     * password for [databaseUri].
     */
    fun decryptPassword(
        activity: FragmentActivity,
        databaseUri: String,
        title: String? = null,
        subtitle: String? = null,
        onSuccess: (String) -> Unit,
        onError: (String) -> Unit,
        onCancel: (() -> Unit)? = null,
        onUsePassword: (() -> Unit)? = null,
    ) {
        val id = keyHash(databaseUri)
        val ctB64 = prefs.getString("ct_$id", null)
        val ivB64 = prefs.getString("iv_$id", null)
        val key = getKeyOrNull(aliasFor(id))
        val hasStored = !ctB64.isNullOrBlank() && !ivB64.isNullOrBlank() && key != null
        val available = availableMethod()
        val method = boundMethod(databaseUri)

        if (!hasStored) {
            clearCredential(databaseUri)
            val fallbackLabel = if (available.isAvailable) available.displayName else "指纹或锁屏密码"
            onError("${fallbackLabel}凭据尚未绑定，请先使用主密码解锁并开启")
            return
        }

        if (!method.isAvailable) {
            clearCredential(databaseUri)
            if (available.isAvailable) {
                onError("原快速解锁凭据已失效，请用主密码解锁后重新绑定${available.displayName}")
            } else {
                onError("当前设备未开启指纹或锁屏密码")
            }
            return
        }

        val ciphertext = Base64.decode(ctB64, Base64.NO_WRAP)
        val iv = Base64.decode(ivB64, Base64.NO_WRAP)

        val cipher = try {
            Cipher.getInstance(TRANSFORMATION).apply {
                init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
            }
        } catch (e: KeyPermanentlyInvalidatedException) {
            clearCredential(databaseUri)
            onError("系统${method.displayName}已变更，请用主密码解锁后重新绑定")
            return
        } catch (e: Exception) {
            clearCredential(databaseUri)
            onError("初始化解密失败：${e.message ?: e.javaClass.simpleName}")
            return
        }

        val resolvedTitle = title ?: when (method) {
            QuickUnlockMethod.BIOMETRIC -> "指纹解锁密码库"
            QuickUnlockMethod.DEVICE_CREDENTIAL -> "锁屏密码解锁密码库"
            QuickUnlockMethod.NONE -> "解锁密码库"
        }
        val resolvedSubtitle = subtitle ?: when (method) {
            QuickUnlockMethod.BIOMETRIC -> "验证指纹以解锁"
            QuickUnlockMethod.DEVICE_CREDENTIAL -> "验证锁屏密码以解锁"
            QuickUnlockMethod.NONE -> "验证以解锁"
        }

        val executor = ContextCompat.getMainExecutor(activity)
        val prompt = BiometricPrompt(
            activity,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    try {
                        val authCipher = result.cryptoObject?.cipher ?: error("未返回解密对象")
                        val plaintext = authCipher.doFinal(ciphertext).toString(Charsets.UTF_8)
                        onSuccess(plaintext)
                    } catch (e: Exception) {
                        clearCredential(databaseUri)
                        onError("${method.displayName}解密失败，请用主密码重新绑定")
                    }
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    when (errorCode) {
                        BiometricPrompt.ERROR_NEGATIVE_BUTTON -> {
                            onUsePassword?.invoke() ?: onError("已取消${method.displayName}解锁")
                        }
                        BiometricPrompt.ERROR_USER_CANCELED,
                        BiometricPrompt.ERROR_CANCELED,
                        -> {
                            onCancel?.invoke() ?: onError("已取消${method.displayName}解锁")
                        }
                        else -> onError(errString.toString())
                    }
                }
            },
        )

        val promptInfo = buildPromptInfo(
            method = method,
            title = resolvedTitle,
            subtitle = resolvedSubtitle,
            negativeButtonText = "使用主密码",
        )

        prompt.authenticate(promptInfo, BiometricPrompt.CryptoObject(cipher))
    }

    private fun buildPromptInfo(
        method: QuickUnlockMethod,
        title: String,
        subtitle: String,
        negativeButtonText: String,
    ): BiometricPrompt.PromptInfo {
        val builder = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle(subtitle)
            .setAllowedAuthenticators(QuickUnlockPolicy.allowedAuthenticatorsFor(method))
        if (QuickUnlockPolicy.shouldSetNegativeButton(method)) {
            builder.setNegativeButtonText(negativeButtonText)
        }
        return builder.build()
    }

    private fun hasStoredMaterial(id: String): Boolean {
        val hasCiphertext = !prefs.getString("ct_$id", null).isNullOrBlank()
        val hasIv = !prefs.getString("iv_$id", null).isNullOrBlank()
        return hasCiphertext && hasIv && getKeyOrNull(aliasFor(id)) != null
    }

    private fun createFreshKey(alias: String, method: QuickUnlockMethod): SecretKey {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        if (ks.containsAlias(alias)) {
            ks.deleteEntry(alias)
        }
        val spec = KeyGenParameterSpec.Builder(
            alias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .setUserAuthenticationRequired(true)
            .setInvalidatedByBiometricEnrollment(
                QuickUnlockPolicy.shouldInvalidateOnBiometricEnrollment(method),
            )
            .setUserAuthenticationParameters(0, QuickUnlockPolicy.keyAuthTypeFor(method))
            .build()

        val keyGen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        keyGen.init(spec)
        return keyGen.generateKey()
    }

    private fun getKeyOrNull(alias: String): SecretKey? = runCatching {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        ks.getKey(alias, null) as? SecretKey
    }.getOrNull()

    private fun aliasFor(hash: String): String = "$ALIAS_PREFIX$hash"

    private fun keyHash(uri: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(uri.toByteArray(Charsets.UTF_8))
        return digest.take(12).joinToString("") { "%02x".format(it) }
    }

    companion object {
        private const val PREFS_NAME = "hyper_keepass_biometric"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val ALIAS_PREFIX = "hk_bio_v1_"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}
