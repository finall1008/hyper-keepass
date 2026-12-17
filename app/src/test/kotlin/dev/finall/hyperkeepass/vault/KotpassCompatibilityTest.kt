package dev.finall.hyperkeepass.vault

import app.keemobile.kotpass.constants.BasicField
import app.keemobile.kotpass.cryptography.EncryptedValue
import app.keemobile.kotpass.database.Credentials
import app.keemobile.kotpass.database.KeePassDatabase
import app.keemobile.kotpass.database.decode
import app.keemobile.kotpass.database.encode
import app.keemobile.kotpass.database.modifiers.modifyParentGroup
import app.keemobile.kotpass.models.Entry
import app.keemobile.kotpass.models.EntryFields
import app.keemobile.kotpass.models.EntryValue
import app.keemobile.kotpass.models.Meta
import app.keemobile.kotpass.models.TimeData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID

class KotpassCompatibilityTest {

    @Test
    fun createModifyAndReloadKdbx4WithStandaloneOtpAndPasskey() {
        val creds = Credentials.from(EncryptedValue.fromString("test-master-password"))
        var db: KeePassDatabase = KeePassDatabase.Ver4x.create(
            rootName = "Root",
            meta = Meta(generator = "HyperPass", name = "TestVault"),
            credentials = creds,
        )

        val otpCfg = TotpConfig(secret = "JBSWY3DPEHPK3PXP", issuer = "Cloudflare", label = "me@example.com")
        val otpEntry = Entry(
            uuid = UUID.randomUUID(),
            fields = EntryFields(
                mapOf(
                    BasicField.Title.key to EntryValue.Plain("Cloudflare 2FA"),
                    BasicField.UserName.key to EntryValue.Plain("me@example.com"),
                    BasicField.Password.key to EntryValue.Encrypted(EncryptedValue.fromString("")),
                    "otp" to EntryValue.Encrypted(EncryptedValue.fromString(otpCfg.toOtpAuthUri())),
                ),
            ),
            times = TimeData.create(),
        )

        db = db.modifyParentGroup { copy(entries = entries + otpEntry) }

        val out = ByteArrayOutputStream()
        db.encode(out)

        val decoded = KeePassDatabase.decode(ByteArrayInputStream(out.toByteArray()), creds)
        val loaded = KotpassVaultRepository.toDomainEntry(decoded.content.group.entries.single(), decoded.content.group)
        assertEquals("Cloudflare 2FA", loaded.title)
        assertTrue(loaded.isStandaloneOtp)
        assertNotNull(loaded.totp)
        assertEquals("JBSWY3DPEHPK3PXP", loaded.totp!!.secret)
    }

    @Test
    fun realUserVaultReadOnlyCompatibilityCheck() {
        val vaultPath = System.getenv("HYPERPASS_TEST_KDBX") ?: return
        val passPath = System.getenv("HYPERPASS_TEST_PASS_FILE") ?: return
        val realVault = File(vaultPath)
        val secretFile = File(passPath)
        if (!realVault.isFile || !secretFile.isFile) return

        // Strictly read-only on original file; copy bytes into memory only
        val originalBytes = realVault.readBytes()
        val masterPassword = secretFile.readText().trim()
        val creds = Credentials.from(EncryptedValue.fromString(masterPassword))
        val decoded = KeePassDatabase.decode(ByteArrayInputStream(originalBytes), creds, kdfProvider = NativeKdfProvider)

        val reEncoded = ByteArrayOutputStream()
        decoded.encode(reEncoded, kdfProvider = NativeKdfProvider)
        val reDecoded = KeePassDatabase.decode(ByteArrayInputStream(reEncoded.toByteArray()), creds, kdfProvider = NativeKdfProvider)
        assertEquals(decoded.content.group.uuid, reDecoded.content.group.uuid)
    }
}
