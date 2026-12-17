package dev.finall.hyperkeepass.vault

import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.math.BigInteger
import java.nio.ByteBuffer
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.Signature
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Base64

/**
 * Full KeePassXC / KeePassium-compatible WebAuthn Passkey implementation:
 * - Reads & writes KPEX_PASSKEY_* custom fields
 * - Generates ES256 (P-256 / secp256r1) key pairs in standard PKCS#8 PEM format
 * - Builds valid CBOR COSE public key, authenticatorData, attestationObject (fmt="none")
 * - Signs WebAuthn get-assertion challenges with SHA256withECDSA
 */
object PasskeyCodec {

    const val FIELD_CREDENTIAL_ID = "KPEX_PASSKEY_CREDENTIAL_ID"
    const val FIELD_PRIVATE_KEY_PEM = "KPEX_PASSKEY_PRIVATE_KEY_PEM"
    const val FIELD_RELYING_PARTY = "KPEX_PASSKEY_RELYING_PARTY"
    const val FIELD_USERNAME = "KPEX_PASSKEY_USERNAME"
    const val FIELD_USER_HANDLE = "KPEX_PASSKEY_USER_HANDLE"
    const val FIELD_FLAG_BE = "KPEX_PASSKEY_FLAG_BE"
    const val FIELD_FLAG_BS = "KPEX_PASSKEY_FLAG_BS"

    val ALL_FIELDS = setOf(
        FIELD_CREDENTIAL_ID,
        FIELD_PRIVATE_KEY_PEM,
        FIELD_RELYING_PARTY,
        FIELD_USERNAME,
        FIELD_USER_HANDLE,
        FIELD_FLAG_BE,
        FIELD_FLAG_BS,
    )

    // Random 16-byte AAGUID identifying HyperPass (all zeros is also valid for "none" attestation)
    private val AAGUID = byteArrayOf(
        0x48, 0x79, 0x70, 0x65, 0x72, 0x50, 0x61, 0x73,
        0x73, 0x4B, 0x65, 0x65, 0x50, 0x61, 0x73, 0x73,
    )

    private val secureRandom = SecureRandom()

    fun fromCustomFields(fields: Map<String, String>): PasskeyRecord? {
        val credId = fields[FIELD_CREDENTIAL_ID]?.trim().orEmpty()
        val pem = fields[FIELD_PRIVATE_KEY_PEM]?.trim().orEmpty()
        val rp = fields[FIELD_RELYING_PARTY]?.trim().orEmpty()
        if (credId.isEmpty() || pem.isEmpty() || rp.isEmpty()) return null
        return PasskeyRecord(
            credentialId = credId,
            privateKeyPem = pem,
            relyingParty = rp,
            username = fields[FIELD_USERNAME]?.trim().orEmpty(),
            userHandle = fields[FIELD_USER_HANDLE]?.trim().orEmpty(),
            flagBackupEligible = fields[FIELD_FLAG_BE]?.equals("true", ignoreCase = true) ?: true,
            flagBackupState = fields[FIELD_FLAG_BS]?.equals("true", ignoreCase = true) ?: true,
        )
    }

    fun toCustomFields(record: PasskeyRecord): Map<String, String> = linkedMapOf(
        FIELD_CREDENTIAL_ID to record.credentialId,
        FIELD_PRIVATE_KEY_PEM to record.privateKeyPem,
        FIELD_RELYING_PARTY to record.relyingParty,
        FIELD_USERNAME to record.username,
        FIELD_USER_HANDLE to record.userHandle,
        FIELD_FLAG_BE to record.flagBackupEligible.toString(),
        FIELD_FLAG_BS to record.flagBackupState.toString(),
    )

    data class CreatedPasskey(
        val record: PasskeyRecord,
        val registrationResponseJson: String,
    )

    fun createPasskey(
        requestJson: String,
        origin: String,
        clientDataHash: ByteArray? = null,
    ): CreatedPasskey {
        val req = JSONObject(requestJson)
        val rpObj = req.getJSONObject("rp")
        val rpId = rpObj.optString("id").ifBlank { extractHost(origin) }
        val userObj = req.getJSONObject("user")
        val userHandleB64 = userObj.getString("id")
        val userName = userObj.optString("name").ifBlank { userObj.optString("displayName") }
        val challengeB64 = req.getString("challenge")

        // Generate EC P-256 (ES256) keypair
        val kpg = KeyPairGenerator.getInstance("EC")
        kpg.initialize(ECGenParameterSpec("secp256r1"), secureRandom)
        val keyPair = kpg.generateKeyPair()
        val ecPub = keyPair.public as ECPublicKey
        val privateKeyPem = encodePkcs8Pem(keyPair.private.encoded)

        val credIdBytes = ByteArray(32).also { secureRandom.nextBytes(it) }
        val credIdB64 = b64UrlEncode(credIdBytes)

        val xBytes = unsignedFixed32(ecPub.w.affineX)
        val yBytes = unsignedFixed32(ecPub.w.affineY)
        val cosePubKey = encodeCoseEc2PublicKey(xBytes, yBytes)

        // Flags: UP (0x01) | UV (0x04) | BE (0x08) | BS (0x10) | AT (0x40) = 0x5D
        val flags: Byte = 0x5D.toByte()
        val rpIdHash = sha256(rpId.toByteArray(Charsets.UTF_8))

        val authData = ByteArrayOutputStream().apply {
            write(rpIdHash)
            write(byteArrayOf(flags))
            write(ByteBuffer.allocate(4).putInt(0).array()) // signCount = 0
            write(AAGUID)
            write(ByteBuffer.allocate(2).putShort(credIdBytes.size.toShort()).array())
            write(credIdBytes)
            write(cosePubKey)
        }.toByteArray()

        val attestationObject = encodeCborAttestationNone(authData)

        val clientDataJsonStr = if (clientDataHash == null) {
            JSONObject().apply {
                put("type", "webauthn.create")
                put("challenge", challengeB64)
                put("origin", origin)
                put("crossOrigin", false)
            }.toString()
        } else {
            ""
        }

        val responseObj = JSONObject().apply {
            if (clientDataHash == null) {
                put("clientDataJSON", b64UrlEncode(clientDataJsonStr.toByteArray(Charsets.UTF_8)))
            } else {
                put("clientDataJSON", b64UrlEncode("<placeholder>".toByteArray(Charsets.UTF_8)))
            }
            put("attestationObject", b64UrlEncode(attestationObject))
            put("authenticatorData", b64UrlEncode(authData))
            put("publicKey", b64UrlEncode(ecPub.encoded))
            put("publicKeyAlgorithm", -7)
            put("transports", JSONArray().apply { put("internal"); put("hybrid") })
        }

        val fullJson = JSONObject().apply {
            put("id", credIdB64)
            put("rawId", credIdB64)
            put("type", "public-key")
            put("authenticatorAttachment", "platform")
            put("response", responseObj)
            put("clientExtensionResults", JSONObject())
        }.toString()

        val record = PasskeyRecord(
            credentialId = credIdB64,
            privateKeyPem = privateKeyPem,
            relyingParty = rpId,
            username = userName,
            userHandle = userHandleB64,
            flagBackupEligible = true,
            flagBackupState = true,
        )

        return CreatedPasskey(record = record, registrationResponseJson = fullJson)
    }

    fun signAssertion(
        record: PasskeyRecord,
        requestJson: String,
        origin: String,
        clientDataHash: ByteArray? = null,
    ): String {
        val req = JSONObject(requestJson)
        val rpId = req.optString("rpId").ifBlank { record.relyingParty }
        val challengeB64 = req.getString("challenge")

        val clientDataJsonBytes = JSONObject().apply {
            put("type", "webauthn.get")
            put("challenge", challengeB64)
            put("origin", origin)
            put("crossOrigin", false)
        }.toString().toByteArray(Charsets.UTF_8)

        val effectiveClientDataHash = clientDataHash ?: sha256(clientDataJsonBytes)

        // Flags: UP (0x01) | UV (0x04) | BE (0x08 if eligible) | BS (0x10 if backed up)
        var flagsInt = 0x01 or 0x04
        if (record.flagBackupEligible) flagsInt = flagsInt or 0x08
        if (record.flagBackupState) flagsInt = flagsInt or 0x10

        val rpIdHash = sha256(rpId.toByteArray(Charsets.UTF_8))
        val authData = ByteArrayOutputStream().apply {
            write(rpIdHash)
            write(byteArrayOf(flagsInt.toByte()))
            write(ByteBuffer.allocate(4).putInt(0).array()) // signCount = 0
        }.toByteArray()

        val signedPayload = ByteArrayOutputStream().apply {
            write(authData)
            write(effectiveClientDataHash)
        }.toByteArray()

        val privateKey = decodePkcs8Pem(record.privateKeyPem)
        val sig = Signature.getInstance("SHA256withECDSA").apply {
            initSign(privateKey)
            update(signedPayload)
        }.sign()

        val responseObj = JSONObject().apply {
            put("authenticatorData", b64UrlEncode(authData))
            put("clientDataJSON", b64UrlEncode(clientDataJsonBytes))
            put("signature", b64UrlEncode(sig))
            if (record.userHandle.isNotBlank()) {
                put("userHandle", record.userHandle)
            }
        }

        return JSONObject().apply {
            put("id", record.credentialId)
            put("rawId", record.credentialId)
            put("type", "public-key")
            put("authenticatorAttachment", "platform")
            put("response", responseObj)
            put("clientExtensionResults", JSONObject())
        }.toString()
    }

    fun encodePkcs8Pem(der: ByteArray): String {
        val b64 = Base64.getMimeEncoder(64, "\n".toByteArray()).encodeToString(der)
        return "-----BEGIN PRIVATE KEY-----\n$b64\n-----END PRIVATE KEY-----"
    }

    fun decodePkcs8Pem(pem: String): PrivateKey {
        val clean = pem
            .replace("-----BEGIN PRIVATE KEY-----", "")
            .replace("-----END PRIVATE KEY-----", "")
            .replace("-----BEGIN EC PRIVATE KEY-----", "")
            .replace("-----END EC PRIVATE KEY-----", "")
            .replace("\\s".toRegex(), "")
        val der = Base64.getDecoder().decode(clean)
        val keyFactory = KeyFactory.getInstance("EC")
        return keyFactory.generatePrivate(PKCS8EncodedKeySpec(der))
    }

    fun b64UrlEncode(bytes: ByteArray): String =
        Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)

    fun b64UrlDecode(text: String): ByteArray =
        Base64.getUrlDecoder().decode(text)

    fun sha256(bytes: ByteArray): ByteArray =
        MessageDigest.getInstance("SHA-256").digest(bytes)

    fun extractHost(origin: String): String =
        runCatching { java.net.URI(origin).host.orEmpty() }.getOrDefault(origin)

    private fun unsignedFixed32(value: BigInteger): ByteArray {
        val raw = value.toByteArray()
        return when {
            raw.size == 32 -> raw
            raw.size > 32 -> raw.copyOfRange(raw.size - 32, raw.size)
            else -> ByteArray(32).also { dst ->
                System.arraycopy(raw, 0, dst, 32 - raw.size, raw.size)
            }
        }
    }

    /**
     * Minimal RFC 8949 canonical CBOR encoder for COSE EC2 P-256 key:
     * { 1: 2 (EC2), 3: -7 (ES256), -1: 1 (P-256), -2: x, -3: y }
     */
    private fun encodeCoseEc2PublicKey(x: ByteArray, y: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        cborMapHeader(out, 5)
        cborInt(out, 1); cborInt(out, 2)
        cborInt(out, 3); cborInt(out, -7)
        cborInt(out, -1); cborInt(out, 1)
        cborInt(out, -2); cborBytes(out, x)
        cborInt(out, -3); cborBytes(out, y)
        return out.toByteArray()
    }

    /**
     * Minimal CBOR attestationObject:
     * { "fmt": "none", "attStmt": {}, "authData": <bytes> }
     */
    private fun encodeCborAttestationNone(authData: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        cborMapHeader(out, 3)
        cborText(out, "fmt"); cborText(out, "none")
        cborText(out, "attStmt"); cborMapHeader(out, 0)
        cborText(out, "authData"); cborBytes(out, authData)
        return out.toByteArray()
    }

    private fun cborMapHeader(out: ByteArrayOutputStream, count: Int) =
        cborMajor(out, 5, count)

    private fun cborInt(out: ByteArrayOutputStream, value: Int) {
        if (value >= 0) cborMajor(out, 0, value)
        else cborMajor(out, 1, -1 - value)
    }

    private fun cborBytes(out: ByteArrayOutputStream, bytes: ByteArray) {
        cborMajor(out, 2, bytes.size)
        out.write(bytes)
    }

    private fun cborText(out: ByteArrayOutputStream, text: String) {
        val bytes = text.toByteArray(Charsets.UTF_8)
        cborMajor(out, 3, bytes.size)
        out.write(bytes)
    }

    private fun cborMajor(out: ByteArrayOutputStream, major: Int, length: Int) {
        val prefix = major shl 5
        when {
            length < 24 -> out.write(prefix or length)
            length <= 0xFF -> {
                out.write(prefix or 24)
                out.write(length)
            }
            length <= 0xFFFF -> {
                out.write(prefix or 25)
                out.write((length shr 8) and 0xFF)
                out.write(length and 0xFF)
            }
            else -> {
                out.write(prefix or 26)
                out.write((length shr 24) and 0xFF)
                out.write((length shr 16) and 0xFF)
                out.write((length shr 8) and 0xFF)
                out.write(length and 0xFF)
            }
        }
    }
}
