package dev.finall.hyperkeepass.services

import android.app.PendingIntent
import android.content.Intent
import android.os.CancellationSignal
import android.os.OutcomeReceiver
import androidx.credentials.exceptions.ClearCredentialException
import androidx.credentials.exceptions.CreateCredentialException
import androidx.credentials.exceptions.CreateCredentialUnknownException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.GetCredentialUnknownException
import androidx.credentials.provider.AuthenticationAction
import androidx.credentials.provider.BeginCreateCredentialRequest
import androidx.credentials.provider.BeginCreateCredentialResponse
import androidx.credentials.provider.BeginCreatePasswordCredentialRequest
import androidx.credentials.provider.BeginCreatePublicKeyCredentialRequest
import androidx.credentials.provider.BeginGetCredentialRequest
import androidx.credentials.provider.BeginGetCredentialResponse
import androidx.credentials.provider.BeginGetPasswordOption
import androidx.credentials.provider.BeginGetPublicKeyCredentialOption
import androidx.credentials.provider.CreateEntry
import androidx.credentials.provider.CredentialProviderService
import androidx.credentials.provider.PasswordCredentialEntry
import androidx.credentials.provider.ProviderClearCredentialStateRequest
import androidx.credentials.provider.PublicKeyCredentialEntry
import dev.finall.hyperkeepass.HyperKeePassApp
import dev.finall.hyperkeepass.vault.PasskeyCodec
import org.json.JSONObject

class HyperPasskeyService : CredentialProviderService() {

    override fun onBeginCreateCredentialRequest(
        request: BeginCreateCredentialRequest,
        cancellationSignal: CancellationSignal,
        callback: OutcomeReceiver<BeginCreateCredentialResponse, CreateCredentialException>,
    ) {
        val app = HyperKeePassApp.from(this)
        val dbLabel = app.settings.current.lastDatabaseName.ifBlank { "HyperPass 密码库" }

        when (request) {
            is BeginCreatePublicKeyCredentialRequest -> {
                val pi = createPendingIntent(PasskeyActivity.ACTION_CREATE_PASSKEY, requestCode = 2001)
                val entry = CreateEntry.Builder(
                    accountName = dbLabel,
                    pendingIntent = pi,
                )
                    .setDescription("保存通行密钥到 KeePass 密码库（兼容 KeePassXC）")
                    .build()
                callback.onResult(BeginCreateCredentialResponse.Builder().addCreateEntry(entry).build())
            }

            is BeginCreatePasswordCredentialRequest -> {
                val pi = createPendingIntent(PasskeyActivity.ACTION_CREATE_PASSWORD, requestCode = 2002)
                val entry = CreateEntry.Builder(
                    accountName = dbLabel,
                    pendingIntent = pi,
                )
                    .setDescription("保存密码到 KeePass 密码库")
                    .build()
                callback.onResult(BeginCreateCredentialResponse.Builder().addCreateEntry(entry).build())
            }

            else -> {
                callback.onError(CreateCredentialUnknownException("不支持的凭据创建类型"))
            }
        }
    }

    override fun onBeginGetCredentialRequest(
        request: BeginGetCredentialRequest,
        cancellationSignal: CancellationSignal,
        callback: OutcomeReceiver<BeginGetCredentialResponse, GetCredentialException>,
    ) {
        val app = HyperKeePassApp.from(this)
        app.vaultRepository.checkAutoLockIfExpired()

        val responseBuilder = BeginGetCredentialResponse.Builder()

        if (!app.vaultRepository.isUnlocked) {
            val dbLabel = app.settings.current.lastDatabaseName.ifBlank { "HyperPass 密码库" }
            val pkOption = request.beginGetCredentialOptions
                .filterIsInstance<BeginGetPublicKeyCredentialOption>()
                .firstOrNull()
            val pwOption = request.beginGetCredentialOptions
                .filterIsInstance<BeginGetPasswordOption>()
                .firstOrNull()

            when {
                pkOption != null -> {
                    val (rpId, _) = parsePublicKeyRequest(pkOption.requestJson)
                    val pi = createPendingIntent(
                        action = PasskeyActivity.ACTION_GET_PASSKEY,
                        requestCode = 2010,
                    )
                    val unlockEntry = PublicKeyCredentialEntry.Builder(
                        context = this,
                        username = UNLOCK_ENTRY_USERNAME,
                        pendingIntent = pi,
                        beginGetPublicKeyCredentialOption = pkOption,
                    )
                        .setDisplayName(rpId.ifBlank { dbLabel })
                        .build()
                    responseBuilder.addCredentialEntry(unlockEntry)
                }

                pwOption != null -> {
                    val pi = createPendingIntent(
                        action = PasskeyActivity.ACTION_GET_PASSWORD,
                        requestCode = 2011,
                    )
                    val unlockEntry = PasswordCredentialEntry.Builder(
                        context = this,
                        username = UNLOCK_ENTRY_USERNAME,
                        pendingIntent = pi,
                        beginGetPasswordOption = pwOption,
                    )
                        .setDisplayName(dbLabel)
                        .build()
                    responseBuilder.addCredentialEntry(unlockEntry)
                }

                else -> {
                    val unlockPi = createPendingIntent(PasskeyActivity.ACTION_UNLOCK_AND_GET, requestCode = 2012)
                    responseBuilder.addAuthenticationAction(
                        AuthenticationAction(
                            title = "解锁 HyperPass 查看通行密钥与密码",
                            pendingIntent = unlockPi,
                        ),
                    )
                }
            }
            callback.onResult(responseBuilder.build())
            return
        }

        var reqCode = 2100
        for (option in request.beginGetCredentialOptions) {
            when (option) {
                is BeginGetPublicKeyCredentialOption -> {
                    val (rpId, allowIds) = parsePublicKeyRequest(option.requestJson)
                    val matches = app.vaultRepository.findMatchingPasskeys(rpId, allowIds)
                    for (entry in matches) {
                        val pk = entry.passkey ?: continue
                        val pi = createPendingIntent(
                            action = PasskeyActivity.ACTION_GET_PASSKEY,
                            requestCode = reqCode++,
                            entryId = entry.id.toString(),
                        )
                        val username = pk.username
                            .ifBlank { entry.username }
                            .ifBlank { entry.title }
                            .ifBlank { pk.relyingParty }
                            .ifBlank { "Passkey" }
                        val pkEntry = PublicKeyCredentialEntry.Builder(
                            context = this,
                            username = username,
                            pendingIntent = pi,
                            beginGetPublicKeyCredentialOption = option,
                        )
                            .setDisplayName(entry.title.ifBlank { pk.relyingParty })
                            .build()
                        responseBuilder.addCredentialEntry(pkEntry)
                    }
                }

                is BeginGetPasswordOption -> {
                    val pkg = request.callingAppInfo?.packageName
                    val matches = app.vaultRepository.findMatchingEntries(null, pkg)
                    for (entry in matches.take(5)) {
                        val pi = createPendingIntent(
                            action = PasskeyActivity.ACTION_GET_PASSWORD,
                            requestCode = reqCode++,
                            entryId = entry.id.toString(),
                        )
                        val username = entry.username
                            .ifBlank { entry.title }
                            .ifBlank { "账号" }
                        val pwEntry = PasswordCredentialEntry.Builder(
                            context = this,
                            username = username,
                            pendingIntent = pi,
                            beginGetPasswordOption = option,
                        )
                            .setDisplayName(entry.title)
                            .build()
                        responseBuilder.addCredentialEntry(pwEntry)
                    }
                }
            }
        }

        callback.onResult(responseBuilder.build())
    }

    override fun onClearCredentialStateRequest(
        request: ProviderClearCredentialStateRequest,
        cancellationSignal: CancellationSignal,
        callback: OutcomeReceiver<Void?, ClearCredentialException>,
    ) {
        callback.onResult(null)
    }

    private fun createPendingIntent(
        action: String,
        requestCode: Int,
        entryId: String? = null,
    ): PendingIntent {
        val intent = Intent(this, PasskeyActivity::class.java).apply {
            this.action = action
            if (entryId != null) putExtra(PasskeyActivity.EXTRA_ENTRY_ID, entryId)
        }
        return PendingIntent.getActivity(
            this,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
        )
    }

    companion object {
        const val UNLOCK_ENTRY_USERNAME = "解锁 HyperPass"

        internal fun parsePublicKeyRequest(
            requestJson: String,
            fallbackOrigin: String = "",
        ): Pair<String, Set<String>> {
            val reqJson = runCatching { JSONObject(requestJson) }.getOrNull()
            val rpId = reqJson?.optString("rpId").orEmpty()
                .ifBlank { PasskeyCodec.extractHost(fallbackOrigin) }
            val allowIds = buildSet {
                val arr = reqJson?.optJSONArray("allowCredentials")
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val id = arr.optJSONObject(i)?.optString("id")
                        if (!id.isNullOrBlank()) add(id)
                    }
                }
            }
            return rpId to allowIds
        }
    }
}
