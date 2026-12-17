package dev.finall.hyperkeepass.vault

import java.util.UUID

data class VaultGroup(
    val id: UUID,
    val name: String,
    val parentId: UUID?,
    val entryCount: Int,
)

data class TotpConfig(
    val secret: String,
    val digits: Int = 6,
    val periodSeconds: Int = 30,
    val algorithm: String = "SHA1",
    val issuer: String = "",
    val label: String = "",
) {
    fun toOtpAuthUri(fallbackTitle: String = "", fallbackAccount: String = ""): String {
        val effIssuer = issuer.ifBlank { fallbackTitle }
        val effAccount = label.ifBlank { fallbackAccount.ifBlank { effIssuer.ifBlank { "Account" } } }
        val path = if (effIssuer.isNotBlank() && !effAccount.startsWith("$effIssuer:")) {
            "${encodeUriComponent(effIssuer)}:${encodeUriComponent(effAccount)}"
        } else {
            encodeUriComponent(effAccount)
        }
        val cleanSecret = secret.replace(" ", "").replace("-", "").uppercase()
        val params = buildList {
            add("secret=$cleanSecret")
            if (effIssuer.isNotBlank()) add("issuer=${encodeUriComponent(effIssuer)}")
            if (algorithm.uppercase() != "SHA1") add("algorithm=${algorithm.uppercase()}")
            if (digits != 6) add("digits=$digits")
            if (periodSeconds != 30) add("period=$periodSeconds")
        }.joinToString("&")
        return "otpauth://totp/$path?$params"
    }

    companion object {
        private fun encodeUriComponent(raw: String): String =
            java.net.URLEncoder.encode(raw, "UTF-8").replace("+", "%20")
    }
}

data class PasskeyRecord(
    val credentialId: String,
    val privateKeyPem: String,
    val relyingParty: String,
    val username: String,
    val userHandle: String,
    val flagBackupEligible: Boolean = true,
    val flagBackupState: Boolean = true,
)

data class VaultEntry(
    val id: UUID,
    val groupId: UUID,
    val groupName: String,
    val title: String,
    val username: String,
    val password: String,
    val url: String,
    val notes: String,
    val otpUri: String?,
    val totp: TotpConfig?,
    val passkey: PasskeyRecord?,
    val customFields: Map<String, String>,
    val modifiedAtMillis: Long,
) {
    val isStandaloneOtp: Boolean
        get() = totp != null && password.isBlank() && passkey == null

    val hasPasskey: Boolean
        get() = passkey != null

    val hasTotp: Boolean
        get() = totp != null

    val subtitle: String
        get() = when {
            username.isNotBlank() -> username
            passkey != null && passkey.username.isNotBlank() -> passkey.username
            totp != null && totp.label.isNotBlank() -> totp.label
            url.isNotBlank() -> url.removePrefix("https://").removePrefix("http://").substringBefore("/")
            else -> groupName
        }
}

data class EntryDraft(
    val id: UUID? = null,
    val groupId: UUID? = null,
    val title: String,
    val username: String = "",
    val password: String = "",
    val url: String = "",
    val notes: String = "",
    val otpInput: String = "",
    val customFields: Map<String, String> = emptyMap(),
)

data class VaultSnapshot(
    val databaseName: String,
    val databaseUri: String,
    val rootGroupId: UUID,
    val groups: List<VaultGroup>,
    val entries: List<VaultEntry>,
    val isDirty: Boolean = false,
    val lastSavedAtMillis: Long? = null,
    val syncWarning: String? = null,
)
