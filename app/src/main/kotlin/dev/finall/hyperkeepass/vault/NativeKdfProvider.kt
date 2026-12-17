package dev.finall.hyperkeepass.vault

import android.util.Log
import app.keemobile.kotpass.cryptography.format.KdfProvider
import app.keemobile.kotpass.database.header.KdfParameters
import com.lambdapioneer.argon2kt.Argon2Kt
import com.lambdapioneer.argon2kt.Argon2Mode
import com.lambdapioneer.argon2kt.Argon2Version
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

/**
 * High-speed native C (ARM64 JNI) Argon2 KdfProvider for Kotpass.
 * Falls back cleanly to Kotpass's built-in KdfProvider on JVM unit tests or AES-KDF.
 * Also caches derived keys in memory by (KdfParameters + rawKey) until lock().
 */
object NativeKdfProvider : KdfProvider {

    private const val TAG = "HyperPassKdf"

    private val derivedCache = ConcurrentHashMap<String, ByteArray>()

    @Volatile
    private var nativeAvailable = true

    private val argon2Kt: Argon2Kt by lazy { Argon2Kt() }

    private val fallbackKdf: KdfProvider by lazy {
        val cls = Class.forName("app.keemobile.kotpass.cryptography.format.BaseKdfProvider")
        cls.getField("INSTANCE").get(null) as KdfProvider
    }

    fun clearCache() {
        derivedCache.values.forEach { it.fill(0) }
        derivedCache.clear()
    }

    override fun transformKey(parameters: KdfParameters, key: ByteArray): ByteArray {
        val cacheKey = buildCacheKey(parameters, key)
        derivedCache[cacheKey]?.let { cached ->
            runCatching { Log.i(TAG, "KDF cache hit (0ms)") }
            return cached.copyOf()
        }

        val startNs = System.nanoTime()
        val derived = when (parameters) {
            is KdfParameters.Argon2 -> transformArgon2Native(parameters, key)
            else -> fallbackKdf.transformKey(parameters, key)
        }
        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L
        runCatching { Log.i(TAG, "KDF computed in ${elapsedMs}ms (native=$nativeAvailable)") }

        derivedCache[cacheKey] = derived.copyOf()
        return derived
    }

    private fun transformArgon2Native(params: KdfParameters.Argon2, key: ByteArray): ByteArray {
        if (!nativeAvailable || params.secretKey != null || params.associatedData != null) {
            return fallbackKdf.transformKey(params, key)
        }
        return try {
            val mode = when (params.variant) {
                KdfParameters.Argon2.Variant.Argon2d -> Argon2Mode.ARGON2_D
                KdfParameters.Argon2.Variant.Argon2id -> Argon2Mode.ARGON2_ID
            }
            val version = when (params.version) {
                0x10u -> Argon2Version.V10
                else -> Argon2Version.V13
            }
            val memoryKiB = (params.memory / 1024UL).toInt().coerceAtLeast(8)
            val iterations = params.iterations.toInt().coerceAtLeast(1)
            val parallelism = params.parallelism.toInt().coerceAtLeast(1)

            val result = argon2Kt.hash(
                mode = mode,
                password = key,
                salt = params.salt.toByteArray(),
                tCostInIterations = iterations,
                mCostInKibibyte = memoryKiB,
                parallelism = parallelism,
                hashLengthInBytes = 32,
                version = version,
            )
            result.rawHashAsByteArray()
        } catch (e: Throwable) {
            if (e is UnsatisfiedLinkError || e is NoClassDefFoundError) {
                nativeAvailable = false
            }
            runCatching { Log.w(TAG, "Native Argon2 unavailable, falling back to Kotlin: ${e.message}") }
            fallbackKdf.transformKey(params, key)
        }
    }

    private fun buildCacheKey(params: KdfParameters, key: ByteArray): String {
        val md = MessageDigest.getInstance("SHA-256")
        md.update(key)
        when (params) {
            is KdfParameters.Argon2 -> {
                md.update(params.variant.name.toByteArray())
                md.update(params.salt.toByteArray())
                md.update(params.memory.toString().toByteArray())
                md.update(params.iterations.toString().toByteArray())
                md.update(params.parallelism.toString().toByteArray())
                md.update(params.version.toString().toByteArray())
            }
            is KdfParameters.Aes -> {
                md.update("AES".toByteArray())
                md.update(params.seed.toByteArray())
                md.update(params.rounds.toString().toByteArray())
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}
