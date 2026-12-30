package dev.finall.hyperkeepass.services

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.service.autofill.Dataset
import android.service.autofill.Field
import android.view.autofill.AutofillId
import android.view.autofill.AutofillManager
import android.view.autofill.AutofillValue
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import dev.finall.hyperkeepass.HyperKeePassApp
import dev.finall.hyperkeepass.ui.HyperKeePassTheme
import dev.finall.hyperkeepass.ui.PassColors
import dev.finall.hyperkeepass.ui.PassIcons
import dev.finall.hyperkeepass.ui.components.EntryAvatar
import dev.finall.hyperkeepass.ui.components.Glyph
import dev.finall.hyperkeepass.ui.components.HyperPrimaryButton
import dev.finall.hyperkeepass.ui.components.HyperSearchInput
import dev.finall.hyperkeepass.ui.components.HyperSecondaryButton
import dev.finall.hyperkeepass.vault.ClipboardHelper
import dev.finall.hyperkeepass.vault.QuickUnlockMethod
import dev.finall.hyperkeepass.vault.TotpEngine
import dev.finall.hyperkeepass.vault.VaultEntry
import dev.finall.hyperkeepass.vault.VaultState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.Surface
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.basic.ArrowRight
import top.yukonga.miuix.kmp.theme.MiuixTheme

class AutofillAuthActivity : FragmentActivity() {

    private var usernameId: AutofillId? = null
    private var passwordId: AutofillId? = null
    private var webDomain: String? = null
    private var targetPkg: String? = null
    private var authMode: String = MODE_PICK_DATASET
    private var inlineRequestToken: String? = null
    private var completed = false

    override fun onCreate(savedInstanceState: Bundle?) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, 0, 0)
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
        }
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        usernameId = getParcelableExtraCompat(EXTRA_USERNAME_ID)
        passwordId = getParcelableExtraCompat(EXTRA_PASSWORD_ID)
        webDomain = intent.getStringExtra(EXTRA_WEB_DOMAIN)
        targetPkg = intent.getStringExtra(EXTRA_PACKAGE_NAME)
        authMode = intent.getStringExtra(EXTRA_AUTH_MODE) ?: MODE_PICK_DATASET
        inlineRequestToken = intent.getStringExtra(EXTRA_INLINE_REQUEST_TOKEN)

        if (usernameId == null && passwordId == null) {
            finishCanceled()
            return
        }

        val app = HyperKeePassApp.from(this)
        app.vaultRepository.checkAutoLockIfExpired()

        // Fast path: vault already unlocked when response-level auth was invoked
        if (authMode == MODE_UNLOCK_RESPONSE && app.vaultRepository.isUnlocked) {
            returnUnlockedFillResponse(app)
            return
        }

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
                        val hasQuickUnlock = boundMethod.isAvailable
                        var showPasswordSheet by remember(hasQuickUnlock) { mutableStateOf(!hasQuickUnlock) }
                        var autoPrompted by remember(prefs.lastDatabaseUri) { mutableStateOf(false) }

                        fun triggerBiometric() {
                            val uriStr = prefs.lastDatabaseUri
                            if (uriStr.isBlank()) {
                                showPasswordSheet = true
                                return
                            }
                            errorMsg = null
                            app.biometricStore.decryptPassword(
                                activity = this@AutofillAuthActivity,
                                databaseUri = uriStr,
                                title = "解锁 HyperPass 自动填充",
                                subtitle = webDomain ?: targetPkg ?: "验证${boundMethod.displayName}以展开匹配账号",
                                onSuccess = { pwd ->
                                    isUnlocking = true
                                    errorMsg = null
                                    scope.launch {
                                        val res = app.vaultRepository.openDatabase(Uri.parse(uriStr), pwd)
                                        isUnlocking = false
                                        if (res.isFailure) {
                                            errorMsg = "${boundMethod.displayName}解锁失败，请使用主密码"
                                            showPasswordSheet = true
                                        }
                                    }
                                },
                                onError = { msg ->
                                    errorMsg = msg
                                    showPasswordSheet = true
                                },
                                onCancel = {
                                    if (showPasswordSheet) {
                                        errorMsg = "已取消${boundMethod.displayName}解锁"
                                    } else {
                                        finishCanceled()
                                    }
                                },
                                onUsePassword = {
                                    errorMsg = null
                                    showPasswordSheet = true
                                },
                            )
                        }

                        LaunchedEffect(prefs.lastDatabaseUri, hasQuickUnlock) {
                            if (hasQuickUnlock && !autoPrompted) {
                                autoPrompted = true
                                triggerBiometric()
                            }
                        }

                        if (!showPasswordSheet) {
                            var showProgressPill by remember { mutableStateOf(false) }
                            LaunchedEffect(isUnlocking) {
                                if (isUnlocking) {
                                    delay(200)
                                    showProgressPill = true
                                } else {
                                    showProgressPill = false
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .navigationBarsPadding()
                                    .padding(bottom = 28.dp),
                                contentAlignment = Alignment.BottomCenter,
                            ) {
                                if (showProgressPill) {
                                    UnlockingStatusPill()
                                }
                            }
                        } else {
                            AutofillUnlockBottomSheet(
                                databaseName = prefs.lastDatabaseName,
                                databaseUri = prefs.lastDatabaseUri,
                                targetLabel = webDomain ?: targetPkg,
                                boundUnlockMethod = boundMethod,
                                isUnlocking = isUnlocking,
                                errorMessage = errorMsg,
                                onDismiss = { finishCanceled() },
                                onUnlockWithBiometric = { triggerBiometric() },
                                onUnlockWithPassword = { pwd ->
                                    val uriStr = prefs.lastDatabaseUri
                                    if (uriStr.isBlank()) return@AutofillUnlockBottomSheet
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
                    }

                    is VaultState.Unlocked -> {
                        if (authMode == MODE_UNLOCK_RESPONSE) {
                            LaunchedEffect(Unit) {
                                returnUnlockedFillResponse(app)
                            }
                        } else {
                            val matched = remember(vs.snapshot.entries, webDomain, targetPkg) {
                                app.vaultRepository.findMatchingEntries(webDomain, targetPkg)
                            }
                            val allEntries = remember(vs.snapshot.entries) {
                                vs.snapshot.entries.filter { it.username.isNotBlank() || it.password.isNotBlank() }
                            }
                            AutofillPickerBottomSheet(
                                subtitle = webDomain ?: targetPkg ?: "密码库「${vs.snapshot.databaseName}」",
                                matched = matched,
                                allEntries = allEntries,
                                onSelect = { returnDataset(it, app) },
                                onDismiss = { finishCanceled() },
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        if (!isChangingConfigurations && !completed) {
            AutofillInlineRequestCache.remove(inlineRequestToken)
        }
        super.onDestroy()
    }

    private fun returnUnlockedFillResponse(app: HyperKeePassApp) {
        if (completed) return
        if (usernameId == null && passwordId == null) {
            finishCanceled()
            return
        }
        completed = true
        val inlineRequest = AutofillInlineRequestCache.remove(inlineRequestToken)
        val parsed = ParsedAutofillFields(
            usernameId = usernameId,
            passwordId = passwordId,
            webDomain = webDomain,
            packageName = targetPkg,
            usernameValue = null,
            passwordValue = null,
        )
        val response = HyperAutofillService.buildUnlockedFillResponse(
            context = this,
            app = app,
            parsed = parsed,
            inlineRequest = inlineRequest,
        )
        val reply = Intent().apply {
            putExtra(AutofillManager.EXTRA_AUTHENTICATION_RESULT, response)
        }
        setResult(Activity.RESULT_OK, reply)
        finish()
    }

    private fun returnDataset(entry: VaultEntry, app: HyperKeePassApp) {
        if (completed) return
        if (usernameId == null && passwordId == null) {
            finishCanceled()
            return
        }
        completed = true
        AutofillInlineRequestCache.remove(inlineRequestToken)
        if (app.settings.current.autoCopyTotpOnFill && entry.totp != null) {
            val code = TotpEngine.generate(entry.totp)
            ClipboardHelper.copySensitive(this, "OTP ${entry.title}", code.code, app.settings.current.clipboardClearSeconds)
        }
        val (label, subtitle) = AutofillPresentations.formatEntryLabels(entry)
        val presentations = AutofillPresentations.buildPresentations(
            context = this,
            title = label,
            subtitle = subtitle,
        )
        val builder = Dataset.Builder(presentations)
            .setId(entry.id.toString())
        usernameId?.let {
            builder.setField(it, Field.Builder().setValue(AutofillValue.forText(entry.username)).build())
        }
        passwordId?.let {
            builder.setField(it, Field.Builder().setValue(AutofillValue.forText(entry.password)).build())
        }

        val reply = Intent().apply {
            putExtra(AutofillManager.EXTRA_AUTHENTICATION_RESULT, builder.build())
        }
        setResult(Activity.RESULT_OK, reply)
        finish()
    }

    private fun finishCanceled() {
        if (completed) return
        completed = true
        AutofillInlineRequestCache.remove(inlineRequestToken)
        setResult(Activity.RESULT_CANCELED)
        finish()
    }

    @Suppress("DEPRECATION")
    private fun getParcelableExtraCompat(key: String): AutofillId? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(key, AutofillId::class.java)
        } else {
            intent.getParcelableExtra(key)
        }

    companion object {
        const val EXTRA_USERNAME_ID = "extra_username_id"
        const val EXTRA_PASSWORD_ID = "extra_password_id"
        const val EXTRA_WEB_DOMAIN = "extra_web_domain"
        const val EXTRA_PACKAGE_NAME = "extra_package_name"
        const val EXTRA_AUTH_MODE = "extra_auth_mode"
        const val EXTRA_INLINE_REQUEST_TOKEN = "extra_inline_request_token"

        const val MODE_UNLOCK_RESPONSE = "unlock_response"
        const val MODE_PICK_DATASET = "pick_dataset"
    }
}

@Composable
private fun UnlockingStatusPill() {
    val colors = MiuixTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = colors.surfaceContainer,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            InfiniteProgressIndicator(
                color = colors.primary,
                size = 16.dp,
                strokeWidth = 2.dp,
            )
            Text(
                text = "正在解锁密码库...",
                style = MiuixTheme.textStyles.body2,
                color = colors.onSurface,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}

@Composable
private fun AutofillUnlockBottomSheet(
    databaseName: String,
    databaseUri: String,
    targetLabel: String?,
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
                subtitle = when {
                    databaseUri.isBlank() -> "尚未配置 KeePass 密码库，请先打开 HyperPass 应用选择密码库"
                    !targetLabel.isNullOrBlank() -> "解锁「${databaseName.ifBlank { "密码库" }}」以填充 $targetLabel"
                    else -> "解锁「${databaseName.ifBlank { "密码库" }}」以继续自动填充"
                },
            )

            if (databaseUri.isBlank()) {
                HyperPrimaryButton(
                    text = "关闭",
                    onClick = onDismiss,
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
                    HyperSecondaryButton(
                        text = "取消",
                        onClick = onDismiss,
                        enabled = !isUnlocking,
                        modifier = Modifier.weight(1f),
                    )
                    if (hasQuickUnlock) {
                        HyperSecondaryButton(
                            text = if (isUnlocking) "解锁中..." else "解锁",
                            onClick = {
                                val pwd = passwordState.text.toString()
                                if (pwd.isNotEmpty()) onUnlockWithPassword(pwd)
                            },
                            enabled = passwordState.text.isNotEmpty() && !isUnlocking,
                            modifier = Modifier.weight(1f),
                        )
                    } else {
                        HyperPrimaryButton(
                            text = if (isUnlocking) "解锁中..." else "解锁",
                            onClick = {
                                val pwd = passwordState.text.toString()
                                if (pwd.isNotEmpty()) onUnlockWithPassword(pwd)
                            },
                            enabled = passwordState.text.isNotEmpty() && !isUnlocking,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AutofillPickerBottomSheet(
    subtitle: String,
    matched: List<VaultEntry>,
    allEntries: List<VaultEntry>,
    onSelect: (VaultEntry) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val focusManager = LocalFocusManager.current
    var query by remember { mutableStateOf("") }

    val displayedEntries = remember(matched, allEntries, query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) {
            if (matched.isEmpty()) {
                allEntries
            } else {
                val matchedIds = matched.mapTo(HashSet()) { it.id }
                matched + allEntries.filter { it.id !in matchedIds }
            }
        } else {
            allEntries.filter { e ->
                e.title.lowercase().contains(q) ||
                    e.username.lowercase().contains(q) ||
                    e.url.lowercase().contains(q)
            }
        }
    }

    CredentialBottomSheetContainer(onDismiss = onDismiss) {
        SheetBrandTopBar(onDismiss = onDismiss)
        SheetHeroHeader(
            icon = PassIcons.ShieldKey,
            iconTint = colors.primary,
            title = "选择要填充的账号",
            subtitle = "$subtitle · ${displayedEntries.size} 项",
        )

        HyperSearchInput(
            query = query,
            onQueryChange = { query = it },
            onSearch = { focusManager.clearFocus() },
            label = "搜索账号、标题或网址",
            modifier = Modifier.padding(bottom = 12.dp),
        )

        if (displayedEntries.isEmpty()) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.defaultColors(color = colors.surfaceContainer),
                insideMargin = PaddingValues(20.dp),
            ) {
                Text(
                    text = "没有匹配的账号条目",
                    style = MiuixTheme.textStyles.body2,
                    color = colors.onBackgroundVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        } else {
            val matchedIds = remember(matched) { matched.mapTo(HashSet()) { it.id } }
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp),
                colors = CardDefaults.defaultColors(color = colors.surfaceContainer),
            ) {
                LazyColumn(modifier = Modifier.fillMaxWidth()) {
                    items(displayedEntries.size, key = { displayedEntries[it].id }) { index ->
                        val entry = displayedEntries[index]
                        val (title, sub) = AutofillPresentations.formatEntryLabels(entry)
                        val isRecommended = query.isBlank() && entry.id in matchedIds
                        BasicComponent(
                            title = if (isRecommended) "$title · 推荐" else title,
                            summary = sub.ifBlank { null },
                            startAction = {
                                EntryAvatar(
                                    title = title,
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
                        if (index != displayedEntries.lastIndex) {
                            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(14.dp))
        HyperSecondaryButton(
            text = "取消",
            onClick = onDismiss,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
