package dev.finall.hyperkeepass.vault

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.KeyFactory
import java.security.Signature
import java.security.spec.X509EncodedKeySpec

class PasskeyCodecTest {

    @Test
    fun createAndSignWebAuthnPasskeyAndVerifySignature() {
        val createReqJson = JSONObject().apply {
            put("rp", JSONObject().put("id", "openai.com").put("name", "OpenAI"))
            put("user", JSONObject().put("id", "dXNlci0xMjM").put("name", "user@example.com"))
            put("challenge", "Y2hhbGxlbmdlLTE")
        }.toString()

        val created = PasskeyCodec.createPasskey(createReqJson, origin = "https://openai.com")
        assertEquals("openai.com", created.record.relyingParty)
        assertEquals("user@example.com", created.record.username)
        assertTrue(created.record.privateKeyPem.startsWith("-----BEGIN PRIVATE KEY-----"))

        // Round-trip via KPEX_PASSKEY_* custom fields
        val fields = PasskeyCodec.toCustomFields(created.record)
        val restored = PasskeyCodec.fromCustomFields(fields)
        assertNotNull(restored)
        assertEquals(created.record.credentialId, restored!!.credentialId)
        assertEquals(created.record.privateKeyPem, restored.privateKeyPem)

        // Extract SPKI public key from registration response
        val regJson = JSONObject(created.registrationResponseJson)
        val pubKeySpki = PasskeyCodec.b64UrlDecode(regJson.getJSONObject("response").getString("publicKey"))
        val pubKey = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(pubKeySpki))

        // Sign an assertion and verify cryptographically
        val getReqJson = JSONObject().apply {
            put("rpId", "openai.com")
            put("challenge", "YXNzZXJ0aW9uLWNoYWxsZW5nZQ")
        }.toString()
        val assertionStr = PasskeyCodec.signAssertion(restored, getReqJson, origin = "https://openai.com")
        val assertionJson = JSONObject(assertionStr)
        val resp = assertionJson.getJSONObject("response")
        val authData = PasskeyCodec.b64UrlDecode(resp.getString("authenticatorData"))
        val clientData = PasskeyCodec.b64UrlDecode(resp.getString("clientDataJSON"))
        val signature = PasskeyCodec.b64UrlDecode(resp.getString("signature"))

        val signedBytes = authData + PasskeyCodec.sha256(clientData)
        val verifier = Signature.getInstance("SHA256withECDSA").apply {
            initVerify(pubKey)
            update(signedBytes)
        }
        assertTrue("WebAuthn ECDSA assertion signature must verify", verifier.verify(signature))
    }
}
