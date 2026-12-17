package dev.finall.hyperkeepass.vault

import java.security.SecureRandom
import kotlin.math.log2

data class GeneratorConfig(
    val length: Int = 20,
    val includeLower: Boolean = true,
    val includeUpper: Boolean = true,
    val includeDigits: Boolean = true,
    val includeSymbols: Boolean = true,
    val excludeAmbiguous: Boolean = false,
)

object PasswordGenerator {

    private const val LOWER = "abcdefghijklmnopqrstuvwxyz"
    private const val UPPER = "ABCDEFGHIJKLMNOPQRSTUVWXYZ"
    private const val DIGITS = "0123456789"
    private const val SYMBOLS = "!@#\$%^&*()-_=+[]{};:,.?"
    private const val AMBIGUOUS = "0O1lI|"

    private val random = SecureRandom()

    fun generate(config: GeneratorConfig): String {
        val filter = { src: String ->
            if (config.excludeAmbiguous) src.filterNot { it in AMBIGUOUS } else src
        }
        val buckets = buildList {
            if (config.includeLower) add(filter(LOWER))
            if (config.includeUpper) add(filter(UPPER))
            if (config.includeDigits) add(filter(DIGITS))
            if (config.includeSymbols) add(filter(SYMBOLS))
        }.filter { it.isNotEmpty() }.ifEmpty { listOf(LOWER) }

        val length = config.length.coerceIn(6, 64)
        val pool = buckets.joinToString("")
        val chars = ArrayList<Char>(length)

        // Guarantee at least one character from each enabled bucket
        for (bucket in buckets) {
            if (chars.size < length) {
                chars.add(bucket[random.nextInt(bucket.length)])
            }
        }
        while (chars.size < length) {
            chars.add(pool[random.nextInt(pool.length)])
        }

        // Fisher-Yates shuffle
        for (i in chars.lastIndex downTo 1) {
            val j = random.nextInt(i + 1)
            val tmp = chars[i]
            chars[i] = chars[j]
            chars[j] = tmp
        }
        return chars.joinToString("")
    }

    fun estimateEntropyBits(password: String): Double {
        if (password.isEmpty()) return 0.0
        var pool = 0
        if (password.any { it in 'a'..'z' }) pool += 26
        if (password.any { it in 'A'..'Z' }) pool += 26
        if (password.any { it in '0'..'9' }) pool += 10
        if (password.any { !it.isLetterOrDigit() }) pool += 24
        if (pool == 0) return 0.0
        return password.length * log2(pool.toDouble())
    }

    fun strengthLabel(entropyBits: Double): String = when {
        entropyBits < 45 -> "较弱"
        entropyBits < 70 -> "一般"
        entropyBits < 95 -> "强"
        else -> "极强"
    }
}
