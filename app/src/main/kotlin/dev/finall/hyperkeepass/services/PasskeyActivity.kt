package dev.finall.hyperkeepass.services

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.credentials.CreatePasswordRequest
import androidx.credentials.CreatePasswordResponse
import androidx.credentials.CreatePublicKeyCredentialRequest
import androidx.credentials.CreatePublicKeyCredentialResponse
import androidx.credentials.GetCredentialResponse
import androidx.credentials.GetPasswordOption
import androidx.credentials.GetPublicKeyCredentialOption
import androidx.credentials.PasswordCredential
import androidx.credentials.PublicKeyCredential
import androidx.credentials.exceptions.CreateCredentialCancellationException
import androidx.credentials.exceptions.CreateCredentialUnknownException
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialUnknownException
import androidx.credentials.provider.BeginGetCredentialResponse
import androidx.credentials.provider.BeginGetPasswordOption
import androidx.credentials.provider.BeginGetPublicKeyCredentialOption
import androidx.credentials.provider.PasswordCredentialEntry
import androidx.credentials.provider.PendingIntentHandler
import androidx.credentials.provider.PublicKeyCredentialEntry
import androidx.fragment.app.FragmentActivity
import com.aritxonly.teak.common.chrome.TeakChromeDefaults
import com.aritxonly.teak.common.chrome.TeakPageScaffold
import com.aritxonly.teak.common.chrome.rememberTeakPageScrollState
import dev.finall.hyperkeepass.HyperKeePassApp
import dev.finall.hyperkeepass.ui.HyperKeePassTheme
import dev.finall.hyperkeepass.ui.components.HyperCard
import dev.finall.hyperkeepass.ui.components.HyperPrimaryButton
import dev.finall.hyperkeepass.ui.components.HyperSecondaryButton
import dev.finall.hyperkeepass.ui.components.SectionHeader
import dev.finall.hyperkeepass.ui.components.VaultEntryCard
import dev.finall.hyperkeepass.ui.screens.UnlockScreen
import dev.finall.hyperkeepass.vault.EntryDraft
import dev.finall.hyperkeepass.vault.PasskeyCodec
import dev.finall.hyperkeepass.vault.VaultEntry
import dev.finall.hyperkeepass.vault.VaultState
import kotlinx.coroutines.launch
import org.json.JSONObject
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.util.UUID

class PasskeyActivity : FragmentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        val app = HyperKeePassApp.from(this)
        val action = intent.action.orEmpty()
        val entryIdStr = intent.getStringExtra(EXTRA_ENTRY_ID)

        setContent {
            val prefs by app.settings.state.collectAsState()
            val vaultState by app.vaultRepository.state.collectAsState()
            val scope = rememberCoroutineScope()
            var isUnlocking by remember { mutableStateOf(false) }
            var errorMsg by remember { mutableStateOf<String?>(null) }

            HyperKeePassTheme(themeMode = prefs.themeMode) {
                when (val vs = vaultState) {
                    VaultState.Locked -> {
                        UnlockScreen(
                            databaseName = prefs.lastDatabaseName,
                            databaseUri = prefs.lastDatabaseUri,
                            hasBiometricBound = app.biometricStore.hasBoundCredential(prefs.lastDatabaseUri),
                            biometricAvailable = app.biometricStore.isBiometricAvailable(),
                            isUnlocking = isUnlocking,
                            errorMessage = errorMsg,
                            onPickDatabase = { cancelAction(action) },
                            onCreateDatabase = { cancelAction(action) },
                            onUnlockWithPassword = { pwd, bindBio ->
                                val uriStr = prefs.lastDatabaseUri
                                if (uriStr.isBlank()) return@UnlockScreen
                                isUnlocking = true
                                errorMsg = null
                                scope.launch {
                                    val res = app.vaultRepository.openDatabase(Uri.parse(uriStr), pwd)
                                    isUnlocking = false
                                    if (res.isSuccess && bindBio) {
                                        app.biometricStore.enrollBiometric(
                                            activity = this@PasskeyActivity,
                                            databaseUri = uriStr,
                                            masterPassword = pwd,
                                            onSuccess = {},
                                            onError = {},
                                        )
                                    } else if (res.isFailure) {
                                        errorMsg = "主密码错误"
                                    }
                                }
                            },
                            onUnlockWithBiometric = {
                                val uriStr = prefs.lastDatabaseUri
                                if (uriStr.isBlank()) return@UnlockScreen
                                app.biometricStore.decryptPassword(
                                    activity = this@PasskeyActivity,
                                    databaseUri = uriStr,
                                    onSuccess = { pwd ->
                                        isUnlocking = true
                                        errorMsg = null
                                        scope.launch {
                                            val res = app.vaultRepository.openDatabase(Uri.parse(uriStr), pwd)
                                            isUnlocking = false
                                            if (res.isFailure) errorMsg = "指纹解锁失败"
                                        }
                                    },
                                    onError = { msg -> errorMsg = msg },
                                )
                            },
                        )
                    }

                    is VaultState.Unlocked -> {
                        when (action) {
                            ACTION_UNLOCK_AND_GET -> {
                                LaunchedEffect(Unit) {
                                    handleBeginGetAfterUnlock(app)
                                }
                            }

                            ACTION_GET_PASSKEY -> {
                                LaunchedEffect(Unit) {
                                    val entry = entryIdStr?.let { runCatching { UUID.fromString(it) }.getOrNull() }
                                        ?.let { id -> vs.snapshot.entries.firstOrNull { it.id == id } }
                                    if (entry != null) {
                                        completeGetPasskey(entry)
                                    } else {
                                        failGet("未找到对应的通行密钥条目")
                                    }
                                }
                            }

                            ACTION_GET_PASSWORD -> {
                                LaunchedEffect(Unit) {
                                    val entry = entryIdStr?.let { runCatching { UUID.fromString(it) }.getOrNull() }
                                        ?.let { id -> vs.snapshot.entries.firstOrNull { it.id == id } }
                                    if (entry != null) {
                                        completeGetPassword(entry)
                                    } else {
                                        failGet("未找到对应的密码条目")
                                    }
                                }
                            }

                            ACTION_CREATE_PASSKEY -> {
                                val providerReq = remember { PendingIntentHandler.retrieveProviderCreateCredentialRequest(intent) }
                                val createReq = providerReq?.callingRequest as? CreatePublicKeyCredentialRequest
                                val parsedInfo = remember(createReq) {
                                    runCatching {
                                        val j = JSONObject(createReq?.requestJson.orEmpty())
                                        val rp = j.optJSONObject("rp")
                                        val user = j.optJSONObject("user")
                                        Triple(
                                            rp?.optString("id").orEmpty(),
                                            rp?.optString("name").orEmpty(),
                                            user?.optString("name").orEmpty(),
                                        )
                                    }.getOrDefault(Triple("", "", ""))
                                }
                                var saving by remember { mutableStateOf(false) }
                                val pageState = rememberTeakPageScrollState()

                                TeakPageScaffold(
                                    title = "创建通行密钥",
                                    onBack = { cancelCreate() },
                                    showBackButton = true,
                                    pageState = pageState,
                                ) {
                                    LazyColumn(
                                        modifier = Modifier.fillMaxSize(),
                                        verticalArrangement = Arrangement.spacedBy(12.dp),
                                        contentPadding = PaddingValues(
                                            top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() +
                                                TeakChromeDefaults.ContentTopPadding,
                                            bottom = 48.dp,
                                        ),
                                    ) {
                                        item {
                                            HyperCard {
                                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                                    Text("目标网站：${parsedInfo.first.ifBlank { parsedInfo.second }}")
                                                    if (parsedInfo.third.isNotBlank()) {
                                                        Text("账号：${parsedInfo.third}")
                                                    }
                                                    Text(
                                                        text = "将以 KeePassXC / KeePassium 兼容格式写入 ${vs.snapshot.databaseName}",
                                                        color = MiuixTheme.colorScheme.onBackgroundVariant,
                                                    )
                                                    if (!errorMsg.isNullOrBlank()) {
                                                        Text(errorMsg!!)
                                                    }
                                                    HyperPrimaryButton(
                                                        text = if (saving) "正在生成并写入..." else "确认创建通行密钥",
                                                        enabled = !saving && createReq != null,
                                                        onClick = {
                                                            if (createReq == null) return@HyperPrimaryButton
                                                            saving = true
                                                            scope.launch {
                                                                runCatching {
                                                                    val origin = resolveOrigin(providerReq.callingAppInfo, parsedInfo.first)
                                                                    val created = PasskeyCodec.createPasskey(
                                                                        requestJson = createReq.requestJson,
                                                                        origin = origin,
                                                                        clientDataHash = createReq.clientDataHash,
                                                                    )
                                                                    app.vaultRepository.savePasskey(
                                                                        record = created.record,
                                                                        titleHint = parsedInfo.second.ifBlank { parsedInfo.first },
                                                                    ).getOrThrow()
                                                                    val reply = Intent()
                                                                    PendingIntentHandler.setCreateCredentialResponse(
                                                                        reply,
                                                                        CreatePublicKeyCredentialResponse(created.registrationResponseJson),
                                                                    )
                                                                    setResult(Activity.RESULT_OK, reply)
                                                                    finish()
                                                                }.onFailure { err ->
                                                                    saving = false
                                                                    errorMsg = err.message ?: "创建通行密钥失败"
                                                                }
                                                            }
                                                        },
                                                        modifier = Modifier.fillMaxWidth(),
                                                    )
                                                    HyperSecondaryButton(
                                                        text = "取消",
                                                        onClick = { cancelCreate() },
                                                        modifier = Modifier.fillMaxWidth(),
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            ACTION_CREATE_PASSWORD -> {
                                LaunchedEffect(Unit) {
                                    val providerReq = PendingIntentHandler.retrieveProviderCreateCredentialRequest(intent)
                                    val pwReq = providerReq?.callingRequest as? CreatePasswordRequest
                                    if (pwReq == null) {
                                        cancelCreate()
                                        return@LaunchedEffect
                                    }
                                    val pkg = providerReq.callingAppInfo.packageName
                                    val res = app.vaultRepository.saveEntry(
                                        EntryDraft(
                                            title = pkg,
                                            username = pwReq.id,
                                            password = pwReq.password,
                                            url = "androidapp://$pkg",
                                        ),
                                    )
                                    if (res.isSuccess) {
                                        val reply = Intent()
                                        PendingIntentHandler.setCreateCredentialResponse(reply, CreatePasswordResponse())
                                        setResult(Activity.RESULT_OK, reply)
                                        finish()
                                    } else {
                                        failCreate(res.exceptionOrNull()?.message ?: "保存密码失败")
                                    }
                                }
                            }

                            else -> {
                                // Fallback: show passkeys list
                                val passkeys = vs.snapshot.entries.filter { it.hasPasskey }
                                val pageState = rememberTeakPageScrollState()
                                TeakPageScaffold(
                                    title = "选择通行密钥",
                                    onBack = { cancelGet() },
                                    showBackButton = true,
                                    pageState = pageState,
                                ) {
                                    LazyColumn(
                                        modifier = Modifier.fillMaxSize(),
                                        verticalArrangement = Arrangement.spacedBy(10.dp),
                                        contentPadding = PaddingValues(
                                            top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() +
                                                TeakChromeDefaults.ContentTopPadding,
                                            bottom = 48.dp,
                                        ),
                                    ) {
                                        item { SectionHeader("可用通行密钥", "${passkeys.size} 项") }
                                        items(passkeys, key = { it.id }) { e ->
                                            VaultEntryCard(
                                                entry = e,
                                                onClick = { completeGetPasskey(e) },
                                                onQuickCopy = { completeGetPasskey(e) },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private fun handleBeginGetAfterUnlock(app: HyperKeePassApp) {
        val beginReq = PendingIntentHandler.retrieveBeginGetCredentialRequest(intent)
        if (beginReq == null) {
            cancelGet()
            return
        }
        val responseBuilder = BeginGetCredentialResponse.Builder()
        var reqCode = 3100
        for (option in beginReq.beginGetCredentialOptions) {
            when (option) {
                is BeginGetPublicKeyCredentialOption -> {
                    val reqJson = runCatching { JSONObject(option.requestJson) }.getOrNull()
                    val rpId = reqJson?.optString("rpId").orEmpty()
                    val matches = app.vaultRepository.findMatchingPasskeys(rpId)
                    for (entry in matches) {
                        val pk = entry.passkey ?: continue
                        val pi = android.app.PendingIntent.getActivity(
                            this,
                            reqCode++,
                            Intent(this, PasskeyActivity::class.java).apply {
                                action = ACTION_GET_PASSKEY
                                putExtra(EXTRA_ENTRY_ID, entry.id.toString())
                            },
                            android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_MUTABLE,
                        )
                        responseBuilder.addCredentialEntry(
                            PublicKeyCredentialEntry.Builder(
                                context = this,
                                username = pk.username.ifBlank { entry.username.ifBlank { entry.title } },
                                pendingIntent = pi,
                                beginGetPublicKeyCredentialOption = option,
                            ).setDisplayName(entry.title.ifBlank { pk.relyingParty }).build(),
                        )
                    }
                }
                is BeginGetPasswordOption -> {
                    val pkg = beginReq.callingAppInfo?.packageName
                    val matches = app.vaultRepository.findMatchingEntries(null, pkg)
                    for (entry in matches.take(5)) {
                        val pi = android.app.PendingIntent.getActivity(
                            this,
                            reqCode++,
                            Intent(this, PasskeyActivity::class.java).apply {
                                action = ACTION_GET_PASSWORD
                                putExtra(EXTRA_ENTRY_ID, entry.id.toString())
                            },
                            android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_MUTABLE,
                        )
                        responseBuilder.addCredentialEntry(
                            PasswordCredentialEntry.Builder(
                                context = this,
                                username = entry.username.ifBlank { entry.title },
                                pendingIntent = pi,
                                beginGetPasswordOption = option,
                            ).setDisplayName(entry.title).build(),
                        )
                    }
                }
            }
        }
        val reply = Intent()
        PendingIntentHandler.setBeginGetCredentialResponse(reply, responseBuilder.build())
        setResult(Activity.RESULT_OK, reply)
        finish()
    }

    private fun completeGetPasskey(entry: VaultEntry) {
        val pk = entry.passkey
        val providerReq = PendingIntentHandler.retrieveProviderGetCredentialRequest(intent)
        val pkOpt = providerReq?.credentialOptions?.filterIsInstance<GetPublicKeyCredentialOption>()?.firstOrNull()
        if (pk == null || pkOpt == null) {
            failGet("通行密钥请求参数不完整")
            return
        }
        runCatching {
            val origin = resolveOrigin(providerReq.callingAppInfo, pk.relyingParty)
            val assertionJson = PasskeyCodec.signAssertion(
                record = pk,
                requestJson = pkOpt.requestJson,
                origin = origin,
                clientDataHash = pkOpt.clientDataHash,
            )
            val reply = Intent()
            PendingIntentHandler.setGetCredentialResponse(
                reply,
                GetCredentialResponse(PublicKeyCredential(assertionJson)),
            )
            setResult(Activity.RESULT_OK, reply)
            finish()
        }.onFailure { err ->
            failGet(err.message ?: "签名通行密钥失败")
        }
    }

    private fun completeGetPassword(entry: VaultEntry) {
        val providerReq = PendingIntentHandler.retrieveProviderGetCredentialRequest(intent)
        val hasPw = providerReq?.credentialOptions?.any { it is GetPasswordOption } == true
        if (!hasPw) {
            failGet("未匹配到密码凭据请求")
            return
        }
        val reply = Intent()
        PendingIntentHandler.setGetCredentialResponse(
            reply,
            GetCredentialResponse(PasswordCredential(entry.username, entry.password)),
        )
        setResult(Activity.RESULT_OK, reply)
        finish()
    }

    private fun resolveOrigin(
        callingAppInfo: androidx.credentials.provider.CallingAppInfo,
        rpId: String,
    ): String {
        val certBytes = runCatching {
            callingAppInfo.signingInfo.apkContentsSigners?.firstOrNull()?.toByteArray()
                ?: callingAppInfo.signingInfo.signingCertificateHistory?.firstOrNull()?.toByteArray()
        }.getOrNull()
        return if (certBytes != null && !callingAppInfo.isOriginPopulated()) {
            "android:apk-key-hash:${PasskeyCodec.b64UrlEncode(PasskeyCodec.sha256(certBytes))}"
        } else {
            "https://$rpId"
        }
    }

    private fun cancelAction(action: String) {
        if (action == ACTION_CREATE_PASSKEY || action == ACTION_CREATE_PASSWORD) cancelCreate()
        else cancelGet()
    }

    private fun cancelCreate() {
        val reply = Intent()
        PendingIntentHandler.setCreateCredentialException(reply, CreateCredentialCancellationException("用户取消"))
        setResult(Activity.RESULT_OK, reply)
        finish()
    }

    private fun failCreate(msg: String) {
        val reply = Intent()
        PendingIntentHandler.setCreateCredentialException(reply, CreateCredentialUnknownException(msg))
        setResult(Activity.RESULT_OK, reply)
        finish()
    }

    private fun cancelGet() {
        val reply = Intent()
        PendingIntentHandler.setGetCredentialException(reply, GetCredentialCancellationException("用户取消"))
        setResult(Activity.RESULT_OK, reply)
        finish()
    }

    private fun failGet(msg: String) {
        val reply = Intent()
        PendingIntentHandler.setGetCredentialException(reply, GetCredentialUnknownException(msg))
        setResult(Activity.RESULT_OK, reply)
        finish()
    }

    companion object {
        const val ACTION_CREATE_PASSKEY = "dev.finall.hyperkeepass.ACTION_CREATE_PASSKEY"
        const val ACTION_CREATE_PASSWORD = "dev.finall.hyperkeepass.ACTION_CREATE_PASSWORD"
        const val ACTION_GET_PASSKEY = "dev.finall.hyperkeepass.ACTION_GET_PASSKEY"
        const val ACTION_GET_PASSWORD = "dev.finall.hyperkeepass.ACTION_GET_PASSWORD"
        const val ACTION_UNLOCK_AND_GET = "dev.finall.hyperkeepass.ACTION_UNLOCK_AND_GET"
        const val EXTRA_ENTRY_ID = "extra_entry_id"
    }
}
