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
 * Clean, bug-free Android Keystore + BiometricPrompt credential store.
 * Always allocates a brand-new Cipher (and lets Android Keystore generate a fresh random IV)
 * on every encryption call, completely eliminating KeePassDX's "IV has already been used" crash.
 */
class BiometricVaultStore(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun isBiometricAvailable(): Boolean {
        val mgr = BiometricManager.from(appContext)
        return mgr.canAuthenticate(AUTHENTICATORS) == BiometricManager.BIOMETRIC_SUCCESS
    }

    fun hasBoundCredential(databaseUri: String): Boolean {
        if (databaseUri.isBlank()) return false
        val id = keyHash(databaseUri)
        val hasCiphertext = !prefs.getString("ct_$id", null).isNullOrBlank()
        val hasIv = !prefs.getString("iv_$id", null).isNullOrBlank()
        return hasCiphertext && hasIv && getKeyOrNull(aliasFor(id)) != null
    }

    fun clearCredential(databaseUri: String) {
        if (databaseUri.isBlank()) return
        val id = keyHash(databaseUri)
        prefs.edit()
            .remove("ct_$id")
            .remove("iv_$id")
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
     * Prompts biometric authentication and encrypts [masterPassword] with a brand-new AES-GCM Cipher.
     */
    fun enrollBiometric(
        activity: FragmentActivity,
        databaseUri: String,
        masterPassword: String,
        title: String = "绑定指纹解锁",
        subtitle: String = "验证指纹后下次可直接解锁密码库",
        onSuccess: () -> Unit,
        onError: (String) -> Unit,
    ) {
        if (!isBiometricAvailable()) {
            onError("当前设备未开启指纹或生物识别")
            return
        }
        val id = keyHash(databaseUri)
        val alias = aliasFor(id)

        val cipher = try {
            // Recreate fresh key so invalidated keys never block re-enrollment
            val key = createFreshKey(alias)
            Cipher.getInstance(TRANSFORMATION).apply {
                init(Cipher.ENCRYPT_MODE, key)
            }
        } catch (e: Exception) {
            onError("初始化安全密钥失败：${e.message ?: e.javaClass.simpleName}")
            return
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
                            .apply()
                        onSuccess()
                    } catch (e: Exception) {
                        clearCredential(databaseUri)
                        onError("保存指纹凭据失败：${e.message ?: e.javaClass.simpleName}")
                    }
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    if (errorCode == BiometricPrompt.ERROR_USER_CANCELED ||
                        errorCode == BiometricPrompt.ERROR_NEGATIVE_BUTTON
                    ) {
                        onError("已取消指纹验证")
                    } else {
                        onError(errString.toString())
                    }
                }
            },
        )

        val promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle(subtitle)
            .setNegativeButtonText("取消")
            .setAllowedAuthenticators(AUTHENTICATORS)
            .build()

        prompt.authenticate(promptInfo, BiometricPrompt.CryptoObject(cipher))
    }

    /**
     * Prompts biometric authentication and decrypts the bound master password for [databaseUri].
     */
    fun decryptPassword(
        activity: FragmentActivity,
        databaseUri: String,
        title: String = "指纹解锁密码库",
        subtitle: String = "验证指纹以解锁",
        onSuccess: (String) -> Unit,
        onError: (String) -> Unit,
        onCancel: (() -> Unit)? = null,
        onUsePassword: (() -> Unit)? = null,
    ) {
        if (!isBiometricAvailable()) {
            onError("当前设备未开启生物识别")
            return
        }
        val id = keyHash(databaseUri)
        val ctB64 = prefs.getString("ct_$id", null)
        val ivB64 = prefs.getString("iv_$id", null)
        val key = getKeyOrNull(aliasFor(id))
        if (ctB64.isNullOrBlank() || ivB64.isNullOrBlank() || key == null) {
            clearCredential(databaseUri)
            onError("指纹凭据尚未绑定，请先使用主密码解锁并开启指纹")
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
            onError("系统指纹已变更，请用主密码解锁后重新绑定")
            return
        } catch (e: Exception) {
            clearCredential(databaseUri)
            onError("初始化解密失败：${e.message ?: e.javaClass.simpleName}")
            return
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
                        onError("指纹解密失败，请用主密码重新绑定")
                    }
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    when (errorCode) {
                        BiometricPrompt.ERROR_NEGATIVE_BUTTON -> {
                            onUsePassword?.invoke() ?: onError("已取消指纹解锁")
                        }
                        BiometricPrompt.ERROR_USER_CANCELED,
                        BiometricPrompt.ERROR_CANCELED,
                        -> {
                            onCancel?.invoke() ?: onError("已取消指纹解锁")
                        }
                        else -> onError(errString.toString())
                    }
                }
            },
        )

        val promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle(subtitle)
            .setNegativeButtonText("使用主密码")
            .setAllowedAuthenticators(AUTHENTICATORS)
            .build()

        prompt.authenticate(promptInfo, BiometricPrompt.CryptoObject(cipher))
    }

    private fun createFreshKey(alias: String): SecretKey {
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
            .setInvalidatedByBiometricEnrollment(true)
            .setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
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
        private const val AUTHENTICATORS = BiometricManager.Authenticators.BIOMETRIC_STRONG
    }
}
