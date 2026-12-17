package dev.finall.hyperkeepass.vault

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TotpEngineTest {

    @Test
    fun rfc6238Sha1Vector() {
        // RFC 6238 SHA1 secret = "12345678901234567890" -> Base32: GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ
        val cfg = TotpConfig(
            secret = "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ",
            digits = 8,
            periodSeconds = 30,
            algorithm = "SHA1",
        )
        // t = 59s -> expected 94287082
        val code59 = TotpEngine.generate(cfg, nowMillis = 59_000L)
        assertEquals("94287082", code59.code)

        // t = 1111111109s -> expected 07081804
        val code111 = TotpEngine.generate(cfg, nowMillis = 1_111_111_109_000L)
        assertEquals("07081804", code111.code)
    }

    @Test
    fun parseOtpAuthUriAndRoundTrip() {
        val uri = "otpauth://totp/GitHub:alice%40example.com?secret=JBSWY3DPEHPK3PXP&issuer=GitHub&digits=6&period=30"
        val parsed = TotpEngine.parse(uri)
        assertNotNull(parsed)
        assertEquals("JBSWY3DPEHPK3PXP", parsed!!.secret)
        assertEquals("GitHub", parsed.issuer)
        assertEquals("alice@example.com", parsed.label)
        assertEquals(6, parsed.digits)
        assertEquals(30, parsed.periodSeconds)

        val rebuilt = parsed.toOtpAuthUri()
        val reparsed = TotpEngine.parse(rebuilt)
        assertEquals(parsed.secret, reparsed?.secret)
    }

    @Test
    fun parseRawBase32SecretForStandaloneOtp() {
        val parsed = TotpEngine.parse("jbsw y3dp ehpk 3pxp")
        assertNotNull(parsed)
        assertEquals("JBSWY3DPEHPK3PXP", parsed!!.secret)
        val generated = TotpEngine.generate(parsed, nowMillis = 1_700_000_000_000L)
        assertEquals(6, generated.code.length)
        assertTrue(generated.code.all { it.isDigit() })
    }
}
