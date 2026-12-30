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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import androidx.credentials.exceptions.NoCredentialException
import androidx.credentials.provider.BeginGetCredentialResponse
import androidx.credentials.provider.BeginGetPasswordOption
import androidx.credentials.provider.BeginGetPublicKeyCredentialOption
import androidx.credentials.provider.PasswordCredentialEntry
import androidx.credentials.provider.PendingIntentHandler
import androidx.credentials.provider.PublicKeyCredentialEntry
import androidx.fragment.app.FragmentActivity
import dev.finall.hyperkeepass.HyperKeePassApp
import dev.finall.hyperkeepass.ui.HyperKeePassTheme
import dev.finall.hyperkeepass.ui.PassColors
import dev.finall.hyperkeepass.ui.PassIcons
import dev.finall.hyperkeepass.ui.components.EntryAvatar
import dev.finall.hyperkeepass.ui.components.Glyph
import dev.finall.hyperkeepass.ui.components.HyperSearchInput
import dev.finall.hyperkeepass.vault.EntryDraft
import dev.finall.hyperkeepass.vault.PasskeyCodec
import dev.finall.hyperkeepass.vault.QuickUnlockMethod
import dev.finall.hyperkeepass.vault.VaultEntry
import dev.finall.hyperkeepass.vault.VaultState
import kotlinx.coroutines.launch
import org.json.JSONObject
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.basic.ArrowRight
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

            HyperKeePassTheme(themeMode = prefs.themeMode, transparentWindow = true) {
                when (val vs = vaultState) {
                    VaultState.Locked -> {
                        val boundMethod = remember(prefs.lastDatabaseUri) {
                            if (prefs.lastDatabaseUri.isBlank()) {
                                QuickUnlockMethod.NONE
                            } else {
                                app.biometricStore.boundMethod(prefs.lastDatabaseUri)
                            }
                        }
                        var autoPrompted by remember(prefs.lastDatabaseUri) { mutableStateOf(false) }

                        fun triggerBiometric() {
                            val uriStr = prefs.lastDatabaseUri
                            if (uriStr.isBlank()) return
                            errorMsg = null
                            app.biometricStore.decryptPassword(
                                activity = this@PasskeyActivity,
                                databaseUri = uriStr,
                                onSuccess = { pwd ->
                                    isUnlocking = true
                                    errorMsg = null
                                    scope.launch {
                                        val res = app.vaultRepository.openDatabase(Uri.parse(uriStr), pwd)
                                        isUnlocking = false
                                        if (res.isFailure) {
                                            errorMsg = "${boundMethod.displayName}解锁失败，请使用主密码"
                                        }
                                    }
                                },
                                onError = { msg -> errorMsg = msg },
                            )
                        }

                        LaunchedEffect(prefs.lastDatabaseUri, boundMethod) {
                            if (prefs.lastDatabaseUri.isNotBlank() && boundMethod.isAvailable && !autoPrompted) {
                                autoPrompted = true
                                triggerBiometric()
                            }
                        }

                        UnlockPasskeySheet(
                            databaseName = prefs.lastDatabaseName,
                            databaseUri = prefs.lastDatabaseUri,
                            boundUnlockMethod = boundMethod,
                            isUnlocking = isUnlocking,
                            errorMessage = errorMsg,
                            onDismiss = { cancelAction(action) },
                            onUnlockWithBiometric = { triggerBiometric() },
                            onUnlockWithPassword = { pwd ->
                                val uriStr = prefs.lastDatabaseUri
                                if (uriStr.isBlank()) return@UnlockPasskeySheet
                                isUnlocking = true
                                errorMsg = null
                                scope.launch {
                                    val res = app.vaultRepository.openDatabase(Uri.parse(uriStr), pwd)
                                    isUnlocking = false
                                    if (res.isFailure) {
                                        errorMsg = "主密码错误，请重试"
                                    }
                                }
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
                                if (entryIdStr != null) {
                                    LaunchedEffect(entryIdStr) {
                                        val entry = runCatching { UUID.fromString(entryIdStr) }.getOrNull()
                                            ?.let { id -> vs.snapshot.entries.firstOrNull { it.id == id } }
                                        if (entry != null) {
                                            completeGetPasskey(entry)
                                        } else {
                                            failNoCredential("未找到对应的通行密钥条目")
                                        }
                                    }
                                } else {
                                    val providerReq = remember { PendingIntentHandler.retrieveProviderGetCredentialRequest(intent) }
                                    val pkOpt = remember(providerReq) {
                                        providerReq?.credentialOptions
                                            ?.filterIsInstance<GetPublicKeyCredentialOption>()
                                            ?.firstOrNull()
                                    }
                                    val query = remember(pkOpt) {
                                        pkOpt?.let { HyperPasskeyService.parsePublicKeyRequest(it.requestJson) }
                                            ?: ("" to emptySet())
                                    }
                                    val rpId = query.first
                                    val allowIds = query.second
                                    val matches = remember(vs.snapshot.entries, rpId, allowIds) {
                                        app.vaultRepository.findMatchingPasskeys(rpId, allowIds)
                                    }

                                    when {
                                        pkOpt == null -> {
                                            LaunchedEffect(Unit) {
                                                failGet("通行密钥请求参数不完整")
                                            }
                                        }

                                        matches.size == 1 -> {
                                            LaunchedEffect(matches.first().id) {
                                                completeGetPasskey(matches.first())
                                            }
                                        }

                                        matches.isNotEmpty() -> {
                                            CredentialPickerSheet(
                                                icon = PassIcons.KeyPasskey,
                                                iconTint = PassColors.Purple,
                                                title = "选择通行密钥",
                                                subtitle = rpId.ifBlank { vs.snapshot.databaseName },
                                                entries = matches,
                                                showSearch = false,
                                                onSelect = { completeGetPasskey(it) },
                                                onDismiss = { cancelGet() },
                                            )
                                        }

                                        else -> {
                                            NoPasskeySheet(
                                                rpId = rpId,
                                                databaseName = vs.snapshot.databaseName,
                                                onDismiss = { failNoCredential("未找到匹配的通行密钥") },
                                            )
                                        }
                                    }
                                }
                            }

                            ACTION_GET_PASSWORD -> {
                                if (entryIdStr != null) {
                                    LaunchedEffect(entryIdStr) {
                                        val entry = runCatching { UUID.fromString(entryIdStr) }.getOrNull()
                                            ?.let { id -> vs.snapshot.entries.firstOrNull { it.id == id } }
                                        if (entry != null) {
                                            completeGetPassword(entry)
                                        } else {
                                            failNoCredential("未找到对应的密码条目")
                                        }
                                    }
                                } else {
                                    val providerReq = remember { PendingIntentHandler.retrieveProviderGetCredentialRequest(intent) }
                                    val pkg = providerReq?.callingAppInfo?.packageName
                                    val matches = remember(vs.snapshot.entries, pkg) {
                                        app.vaultRepository.findMatchingEntries(null, pkg)
                                    }

                                    when {
                                        matches.size == 1 -> {
                                            LaunchedEffect(matches.first().id) {
                                                completeGetPassword(matches.first())
                                            }
                                        }

                                        matches.isNotEmpty() -> {
                                            CredentialPickerSheet(
                                                icon = PassIcons.ShieldKey,
                                                iconTint = MiuixTheme.colorScheme.primary,
                                                title = "选择要填充的账号",
                                                subtitle = pkg ?: vs.snapshot.databaseName,
                                                entries = matches,
                                                showSearch = false,
                                                onSelect = { completeGetPassword(it) },
                                                onDismiss = { cancelGet() },
                                            )
                                        }

                                        else -> {
                                            val allEntries = remember(vs.snapshot.entries) {
                                                vs.snapshot.entries.filter { it.username.isNotBlank() || it.password.isNotBlank() }
                                            }
                                            CredentialPickerSheet(
                                                icon = PassIcons.ShieldKey,
                                                iconTint = MiuixTheme.colorScheme.primary,
                                                title = "选择要填充的账号",
                                                subtitle = "密码库「${vs.snapshot.databaseName}」",
                                                entries = allEntries,
                                                showSearch = true,
                                                onSelect = { completeGetPassword(it) },
                                                onDismiss = { failNoCredential("未找到匹配的密码条目") },
                                            )
                                        }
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
                                            user?.optString("name").orEmpty().ifBlank { user?.optString("displayName").orEmpty() },
                                        )
                                    }.getOrDefault(Triple("", "", ""))
                                }
                                var saving by remember { mutableStateOf(false) }

                                CreatePasskeySheet(
                                    rpId = parsedInfo.first,
                                    rpName = parsedInfo.second,
                                    username = parsedInfo.third,
                                    databaseName = vs.snapshot.databaseName,
                                    saving = saving,
                                    canCreate = createReq != null,
                                    errorMessage = errorMsg,
                                    onDismiss = { if (!saving) cancelCreate() },
                                    onConfirm = {
                                        if (createReq == null || saving) return@CreatePasskeySheet
                                        saving = true
                                        errorMsg = null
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
                                )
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
                                val passkeys = remember(vs.snapshot.entries) {
                                    vs.snapshot.entries.filter { it.hasPasskey }
                                }
                                CredentialPickerSheet(
                                    icon = PassIcons.KeyPasskey,
                                    iconTint = PassColors.Purple,
                                    title = "选择通行密钥",
                                    subtitle = "密码库「${vs.snapshot.databaseName}」",
                                    entries = passkeys,
                                    showSearch = passkeys.size > 5,
                                    onSelect = { completeGetPasskey(it) },
                                    onDismiss = { cancelGet() },
                                )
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
                    val (rpId, allowIds) = HyperPasskeyService.parsePublicKeyRequest(option.requestJson)
                    val matches = app.vaultRepository.findMatchingPasskeys(rpId, allowIds)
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
                        val username = pk.username
                            .ifBlank { entry.username }
                            .ifBlank { entry.title }
                            .ifBlank { pk.relyingParty }
                            .ifBlank { "Passkey" }
                        responseBuilder.addCredentialEntry(
                            PublicKeyCredentialEntry.Builder(
                                context = this,
                                username = username,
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
                        val username = entry.username
                            .ifBlank { entry.title }
                            .ifBlank { "账号" }
                        responseBuilder.addCredentialEntry(
                            PasswordCredentialEntry.Builder(
                                context = this,
                                username = username,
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

    private fun failNoCredential(msg: String) {
        val reply = Intent()
        PendingIntentHandler.setGetCredentialException(reply, NoCredentialException(msg))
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

@Composable
private fun CreatePasskeySheet(
    rpId: String,
    rpName: String,
    username: String,
    databaseName: String,
    saving: Boolean,
    canCreate: Boolean,
    errorMessage: String?,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val displaySite = rpId.ifBlank { rpName }.ifBlank { "当前网站" }

    CredentialBottomSheetContainer(onDismiss = onDismiss, allowDismiss = !saving) {
        SheetBrandTopBar(onDismiss = onDismiss, allowDismiss = !saving)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
        ) {
            SheetHeroHeader(
                icon = PassIcons.KeyPasskey,
                iconTint = PassColors.Purple,
                title = "创建通行密钥",
                subtitle = "将使用 KeePassXC / KeePassium 兼容格式保存到「${databaseName.ifBlank { "当前密码库" }}」",
            )

            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.defaultColors(color = colors.surfaceContainer),
            ) {
                BasicComponent(
                    title = "网站 / 服务",
                    summary = displaySite,
                    startAction = {
                        EntryAvatar(title = rpName.ifBlank { displaySite }, hasPasskey = true)
                    },
                )
                if (username.isNotBlank()) {
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    BasicComponent(
                        title = "账号",
                        summary = username,
                    )
                }
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                BasicComponent(
                    title = "保存位置",
                    summary = databaseName.ifBlank { "KeePass 密码库" },
                )
            }

            if (!errorMessage.isNullOrBlank()) {
                Spacer(Modifier.height(12.dp))
                Text(
                    text = errorMessage,
                    fontSize = 13.sp,
                    color = PassColors.Danger,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }

            Spacer(Modifier.height(20.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                TextButton(
                    text = "取消",
                    onClick = onDismiss,
                    enabled = !saving,
                    modifier = Modifier.weight(1f),
                )
                Button(
                    onClick = onConfirm,
                    enabled = !saving && canCreate,
                    colors = ButtonDefaults.buttonColorsPrimary(),
                    modifier = Modifier.weight(1f),
                ) {
                    if (saving) {
                        InfiniteProgressIndicator(
                            color = colors.onPrimary,
                            size = 18.dp,
                            strokeWidth = 2.dp,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "创建中...",
                            color = colors.onPrimary,
                            fontWeight = FontWeight.Medium,
                        )
                    } else {
                        Text(
                            text = "继续",
                            color = colors.onPrimary,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun NoPasskeySheet(
    rpId: String,
    databaseName: String,
    onDismiss: () -> Unit,
) {
    val site = rpId.ifBlank { "当前网站" }
    CredentialBottomSheetContainer(onDismiss = onDismiss) {
        SheetBrandTopBar(onDismiss = onDismiss)
        SheetHeroHeader(
            icon = PassIcons.KeyPasskey,
            iconTint = PassColors.Warning,
            title = "未找到通行密钥",
            subtitle = "密码库「${databaseName.ifBlank { "当前密码库" }}」中没有 $site 的可用通行密钥",
        )
        Spacer(Modifier.height(8.dp))
        TextButton(
            text = "知道了",
            onClick = onDismiss,
            colors = ButtonDefaults.textButtonColorsPrimary(),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun CredentialPickerSheet(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    subtitle: String,
    entries: List<VaultEntry>,
    showSearch: Boolean,
    onSelect: (VaultEntry) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val focusManager = LocalFocusManager.current
    var query by remember { mutableStateOf("") }
    val filtered = remember(entries, query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) entries
        else entries.filter { e ->
            e.title.lowercase().contains(q) ||
                e.username.lowercase().contains(q) ||
                e.url.lowercase().contains(q) ||
                (e.passkey?.relyingParty?.lowercase()?.contains(q) == true)
        }
    }

    CredentialBottomSheetContainer(onDismiss = onDismiss) {
        SheetBrandTopBar(onDismiss = onDismiss)
        SheetHeroHeader(
            icon = icon,
            iconTint = iconTint,
            title = title,
            subtitle = "$subtitle · ${filtered.size} 项",
        )

        if (showSearch) {
            HyperSearchInput(
                query = query,
                onQueryChange = { query = it },
                onSearch = { focusManager.clearFocus() },
                label = "搜索账号或网站",
                modifier = Modifier.padding(bottom = 12.dp),
            )
        }

        if (filtered.isEmpty()) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.defaultColors(color = colors.surfaceContainer),
                insideMargin = PaddingValues(20.dp),
            ) {
                Text(
                    text = "没有匹配的凭据",
                    style = MiuixTheme.textStyles.body2,
                    color = colors.onBackgroundVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        } else {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp),
                colors = CardDefaults.defaultColors(color = colors.surfaceContainer),
            ) {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    items(filtered.size, key = { filtered[it].id }) { index ->
                        val entry = filtered[index]
                        BasicComponent(
                            title = entry.title.ifBlank { "未命名条目" },
                            summary = entry.passkey?.username?.ifBlank { entry.subtitle } ?: entry.subtitle,
                            startAction = {
                                EntryAvatar(
                                    title = entry.title.ifBlank { entry.subtitle },
                                    isOtpOnly = entry.isStandaloneOtp,
                                    hasPasskey = entry.hasPasskey,
                                )
                            },
                            endActions = {
                                Icon(
                                    imageVector = MiuixIcons.Basic.ArrowRight,
                                    contentDescription = null,
                                    tint = colors.onSurfaceVariantActions,
                                    modifier = Modifier.size(16.dp),
                                )
                            },
                            onClick = { onSelect(entry) },
                        )
                        if (index != filtered.lastIndex) {
                            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(16.dp))
        TextButton(
            text = "取消",
            onClick = onDismiss,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun UnlockPasskeySheet(
    databaseName: String,
    databaseUri: String,
    boundUnlockMethod: QuickUnlockMethod,
    isUnlocking: Boolean,
    errorMessage: String?,
    onDismiss: () -> Unit,
    onUnlockWithBiometric: () -> Unit,
    onUnlockWithPassword: (String) -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val passwordState = rememberTextFieldState()
    var showPassword by remember { mutableStateOf(false) }
    val hasQuickUnlock = boundUnlockMethod.isAvailable

    CredentialBottomSheetContainer(onDismiss = onDismiss, allowDismiss = !isUnlocking) {
        SheetBrandTopBar(onDismiss = onDismiss, allowDismiss = !isUnlocking)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
        ) {
            SheetHeroHeader(
                icon = PassIcons.Lock,
                iconTint = colors.primary,
                title = "解锁 HyperPass",
                subtitle = if (databaseUri.isBlank()) {
                    "尚未配置 KeePass 密码库，请先打开 HyperPass 应用选择密码库"
                } else {
                    "解锁「${databaseName.ifBlank { "密码库" }}」以继续使用通行密钥"
                },
            )

            if (databaseUri.isBlank()) {
                TextButton(
                    text = "关闭",
                    onClick = onDismiss,
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                if (hasQuickUnlock) {
                    Button(
                        onClick = onUnlockWithBiometric,
                        enabled = !isUnlocking,
                        colors = ButtonDefaults.buttonColorsPrimary(),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        if (isUnlocking) {
                            InfiniteProgressIndicator(
                                color = colors.onPrimary,
                                size = 18.dp,
                                strokeWidth = 2.dp,
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("正在解锁...", color = colors.onPrimary, fontWeight = FontWeight.Medium)
                        } else {
                            Glyph(
                                icon = if (boundUnlockMethod == QuickUnlockMethod.BIOMETRIC) {
                                    PassIcons.Fingerprint
                                } else {
                                    PassIcons.Lock
                                },
                                tint = colors.onPrimary,
                                size = 18.dp,
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = boundUnlockMethod.verifyButtonLabel,
                                color = colors.onPrimary,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                }

                TextField(
                    state = passwordState,
                    label = "主密码",
                    lineLimits = TextFieldLineLimits.SingleLine,
                    outputTransformation = if (showPassword) null else OutputTransformation {
                        if (length > 0) replace(0, length, "•".repeat(length))
                    },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        imeAction = ImeAction.Done,
                    ),
                    onKeyboardAction = {
                        val pwd = passwordState.text.toString()
                        if (pwd.isNotEmpty() && !isUnlocking) onUnlockWithPassword(pwd)
                    },
                    trailingIcon = {
                        IconButton(
                            onClick = { showPassword = !showPassword },
                            minHeight = 36.dp,
                            minWidth = 36.dp,
                        ) {
                            Glyph(
                                if (showPassword) PassIcons.EyeOff else PassIcons.Eye,
                                colors.onBackgroundVariant,
                                size = 18.dp,
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )

                if (!errorMessage.isNullOrBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = errorMessage,
                        fontSize = 13.sp,
                        color = PassColors.Danger,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }

                Spacer(Modifier.height(16.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    TextButton(
                        text = "取消",
                        onClick = onDismiss,
                        enabled = !isUnlocking,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        text = if (isUnlocking) "解锁中..." else "解锁",
                        onClick = {
                            val pwd = passwordState.text.toString()
                            if (pwd.isNotEmpty()) onUnlockWithPassword(pwd)
                        },
                        enabled = passwordState.text.isNotEmpty() && !isUnlocking,
                        colors = if (hasQuickUnlock) {
                            ButtonDefaults.textButtonColors()
                        } else {
                            ButtonDefaults.textButtonColorsPrimary()
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}
