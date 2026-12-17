package dev.finall.hyperkeepass.vault

import java.net.URI
import java.net.URLDecoder
import java.nio.ByteBuffer
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlin.math.pow

data class TotpCode(
    val code: String,
    val formattedCode: String,
    val remainingSeconds: Int,
    val periodSeconds: Int,
    val progress: Float,
)

object TotpEngine {

    fun parse(rawInput: String?, customFields: Map<String, String> = emptyMap()): TotpConfig? {
        val candidate = rawInput?.trim().orEmpty()
        if (candidate.startsWith("otpauth://", ignoreCase = true)) {
            return parseOtpAuthUri(candidate)
        }
        if (candidate.isNotBlank()) {
            val cleaned = cleanBase32(candidate)
            if (cleaned.length >= 8 && decodeBase32(cleaned) != null) {
                return TotpConfig(secret = cleaned)
            }
        }
        // Fallback: KeePassXC / KeePass2 TOTP Seed + Settings custom fields
        val seed = customFields["TOTP Seed"] ?: customFields["TimeOtp-Secret-Base32"]
        if (!seed.isNullOrBlank()) {
            val cleaned = cleanBase32(seed)
            if (decodeBase32(cleaned) != null) {
                val settings = customFields["TOTP Settings"]
                var period = customFields["TimeOtp-Period"]?.toIntOrNull() ?: 30
                var digits = customFields["TimeOtp-Length"]?.toIntOrNull() ?: 6
                val algo = when (customFields["TimeOtp-Algorithm"]?.uppercase()) {
                    "HMAC-SHA-256", "SHA256" -> "SHA256"
                    "HMAC-SHA-512", "SHA512" -> "SHA512"
                    else -> "SHA1"
                }
                if (!settings.isNullOrBlank()) {
                    val parts = settings.split(";")
                    if (parts.size >= 2) {
                        period = parts[0].toIntOrNull() ?: period
                        digits = parts[1].toIntOrNull() ?: digits
                    }
                }
                return TotpConfig(secret = cleaned, digits = digits, periodSeconds = period, algorithm = algo)
            }
        }
        return null
    }

    fun parseOtpAuthUri(uriString: String): TotpConfig? {
        return runCatching {
            val uri = URI(uriString.trim())
            if (!uri.scheme.equals("otpauth", ignoreCase = true)) return null
            if (!uri.host.equals("totp", ignoreCase = true)) return null

            val params = parseQuery(uri.rawQuery.orEmpty())
            val secretRaw = params["secret"] ?: return null
            val secret = cleanBase32(secretRaw)
            if (decodeBase32(secret) == null) return null

            val rawLabel = uri.rawPath.orEmpty().removePrefix("/")
            val decodedLabel = decodePercent(rawLabel)
            val issuerFromPath = if (':' in decodedLabel) decodedLabel.substringBefore(':').trim() else ""
            val accountFromPath = if (':' in decodedLabel) decodedLabel.substringAfter(':').trim() else decodedLabel.trim()
            val issuer = params["issuer"]?.trim().orEmpty().ifBlank { issuerFromPath }

            val digits = (params["digits"]?.toIntOrNull() ?: 6).coerceIn(6, 8)
            val period = (params["period"]?.toIntOrNull() ?: 30).coerceIn(5, 300)
            val algorithm = when (params["algorithm"]?.uppercase()) {
                "SHA256", "SHA-256" -> "SHA256"
                "SHA512", "SHA-512" -> "SHA512"
                else -> "SHA1"
            }

            TotpConfig(
                secret = secret,
                digits = digits,
                periodSeconds = period,
                algorithm = algorithm,
                issuer = issuer,
                label = accountFromPath,
            )
        }.getOrNull()
    }

    fun generate(config: TotpConfig, nowMillis: Long = System.currentTimeMillis()): TotpCode {
        val period = config.periodSeconds.coerceAtLeast(1)
        val digits = config.digits.coerceIn(6, 8)
        val epochSeconds = nowMillis / 1000L
        val counter = epochSeconds / period
        val elapsedInStep = (epochSeconds % period).toInt()
        val remaining = (period - elapsedInStep).coerceAtLeast(1)
        val exactRemainingMillis = (period * 1000L) - (nowMillis % (period * 1000L))
        val progress = (exactRemainingMillis.toFloat() / (period * 1000f)).coerceIn(0f, 1f)

        val keyBytes = decodeBase32(cleanBase32(config.secret)) ?: ByteArray(0)
        val code = if (keyBytes.isEmpty()) {
            "0".repeat(digits)
        } else {
            computeHotp(keyBytes, counter, digits, config.algorithm)
        }

        val formatted = if (code.length == 6) {
            "${code.substring(0, 3)} ${code.substring(3)}"
        } else if (code.length == 8) {
            "${code.substring(0, 4)} ${code.substring(4)}"
        } else {
            code
        }

        return TotpCode(
            code = code,
            formattedCode = formatted,
            remainingSeconds = remaining,
            periodSeconds = period,
            progress = progress,
        )
    }

    fun computeHotp(secret: ByteArray, counter: Long, digits: Int = 6, algorithm: String = "SHA1"): String {
        val jcaAlgo = when (algorithm.uppercase()) {
            "SHA256", "SHA-256" -> "HmacSHA256"
            "SHA512", "SHA-512" -> "HmacSHA512"
            else -> "HmacSHA1"
        }
        val counterBytes = ByteBuffer.allocate(8).putLong(counter).array()
        val mac = Mac.getInstance(jcaAlgo)
        mac.init(SecretKeySpec(secret, jcaAlgo))
        val hash = mac.doFinal(counterBytes)
        val offset = hash[hash.size - 1].toInt() and 0x0F
        val binary =
            ((hash[offset].toInt() and 0x7F) shl 24) or
                ((hash[offset + 1].toInt() and 0xFF) shl 16) or
                ((hash[offset + 2].toInt() and 0xFF) shl 8) or
                (hash[offset + 3].toInt() and 0xFF)
        val modulo = 10.0.pow(digits.toDouble()).toInt()
        return (binary % modulo).toString().padStart(digits, '0')
    }

    fun cleanBase32(input: String): String =
        input.uppercase().replace(" ", "").replace("-", "").trimEnd('=')

    fun decodeBase32(input: String): ByteArray? {
        val cleaned = cleanBase32(input)
        if (cleaned.isEmpty()) return null
        val out = ByteArray((cleaned.length * 5) / 8)
        var buffer = 0
        var bitsLeft = 0
        var outIndex = 0
        for (ch in cleaned) {
            val value = when (ch) {
                in 'A'..'Z' -> ch.code - 'A'.code
                in '2'..'7' -> ch.code - '2'.code + 26
                else -> return null
            }
            buffer = (buffer shl 5) or value
            bitsLeft += 5
            if (bitsLeft >= 8) {
                bitsLeft -= 8
                if (outIndex < out.size) {
                    out[outIndex++] = ((buffer shr bitsLeft) and 0xFF).toByte()
                }
            }
        }
        return if (outIndex == out.size) out else out.copyOf(outIndex)
    }

    private fun parseQuery(rawQuery: String): Map<String, String> {
        if (rawQuery.isBlank()) return emptyMap()
        val result = LinkedHashMap<String, String>()
        for (part in rawQuery.split('&')) {
            if (part.isBlank()) continue
            val eq = part.indexOf('=')
            if (eq <= 0) continue
            val key = decodePercent(part.substring(0, eq)).lowercase()
            val value = decodePercent(part.substring(eq + 1))
            result[key] = value
        }
        return result
    }

    private fun decodePercent(s: String): String =
        runCatching { URLDecoder.decode(s.replace("+", "%2B"), "UTF-8") }.getOrDefault(s)
}
