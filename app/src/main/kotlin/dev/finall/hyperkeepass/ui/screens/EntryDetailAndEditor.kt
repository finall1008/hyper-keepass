package dev.finall.hyperkeepass.ui.screens

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aritxonly.teak.common.chrome.TeakChromeDefaults
import com.aritxonly.teak.common.chrome.TeakLargeTitle
import com.aritxonly.teak.common.chrome.TeakPageScaffold
import com.aritxonly.teak.common.chrome.TeakTopGlassButton
import com.aritxonly.teak.common.chrome.TrackTeakPageScroll
import com.aritxonly.teak.common.chrome.rememberTeakPageScrollState
import dev.finall.hyperkeepass.ui.PassColors
import dev.finall.hyperkeepass.ui.PassIcons
import dev.finall.hyperkeepass.ui.components.Glyph
import dev.finall.hyperkeepass.ui.components.HyperCard
import dev.finall.hyperkeepass.ui.components.HyperPrimaryButton
import dev.finall.hyperkeepass.ui.components.HyperSecondaryButton
import dev.finall.hyperkeepass.ui.components.TagPill
import dev.finall.hyperkeepass.vault.ClipboardHelper
import dev.finall.hyperkeepass.vault.EntryDraft
import dev.finall.hyperkeepass.vault.GeneratorConfig
import dev.finall.hyperkeepass.vault.PasswordGenerator
import dev.finall.hyperkeepass.vault.TotpEngine
import dev.finall.hyperkeepass.vault.VaultEntry
import dev.finall.hyperkeepass.vault.VaultGroup
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.ProgressIndicatorDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.window.WindowDialog

@Composable
fun EntryDetailScreen(
    entry: VaultEntry,
    clipboardClearSeconds: Int,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    BackHandler(onBack = onBack)
    val colors = MiuixTheme.colorScheme
    val context = LocalContext.current
    val pageState = rememberTeakPageScrollState()
    val listState = rememberLazyListState()

    var revealPassword by remember(entry.id) { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(entry.totp) {
        if (entry.totp != null) {
            while (true) {
                nowMillis = System.currentTimeMillis()
                delay(250L)
            }
        }
    }

    fun copy(label: String, value: String, sensitive: Boolean = true) {
        ClipboardHelper.copySensitive(context, label, value, clipboardClearSeconds, sensitive)
        Toast.makeText(context, "已复制 $label", Toast.LENGTH_SHORT).show()
    }

    WindowDialog(
        show = showDeleteDialog,
        title = "删除条目",
        summary = "确定要从密码库中永久删除「${entry.title.ifBlank { "此条目" }}」吗？",
        onDismissRequest = { showDeleteDialog = false },
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TextButton(
                text = "取消",
                onClick = { showDeleteDialog = false },
                modifier = Modifier.weight(1f),
            )
            TextButton(
                text = "确认删除",
                onClick = {
                    showDeleteDialog = false
                    onDelete()
                },
                colors = ButtonDefaults.textButtonColorsPrimary(
                    color = PassColors.Danger,
                    textColor = colors.onPrimary,
                ),
                modifier = Modifier.weight(1f),
            )
        }
    }

    TeakPageScaffold(
        title = entry.title.ifBlank { "条目详情" },
        onBack = onBack,
        showBackButton = true,
        pageState = pageState,
        topBarActions = {
            TeakTopGlassButton(onClick = onEdit) {
                Glyph(PassIcons.Edit, colors.onSurface, size = 19.dp)
            }
        },
    ) {
        TrackTeakPageScroll(listState, pageState)
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(
                top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() +
                    TeakChromeDefaults.ContentTopPadding,
                bottom = 80.dp,
            ),
        ) {
            item(key = "header") {
                TeakLargeTitle(
                    title = entry.title.ifBlank { "未命名条目" },
                    subtitle = entry.groupName,
                    pageState = pageState,
                    modifier = Modifier.padding(horizontal = TeakChromeDefaults.ContentHorizontalPadding),
                )
            }

            if (entry.totp != null) {
                item(key = "totp") {
                    val code = TotpEngine.generate(entry.totp, nowMillis)
                    val urgent = code.remainingSeconds <= 5
                    val barColor = if (urgent) PassColors.Danger else colors.primary
                    HyperCard(onClick = { copy("验证码", code.code) }) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("动态验证码 (TOTP)", fontSize = 12.5.sp, color = colors.onBackgroundVariant)
                                TagPill("${code.remainingSeconds}s", barColor)
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = code.formattedCode,
                                    fontSize = 32.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace,
                                    letterSpacing = 2.sp,
                                    color = if (urgent) PassColors.Danger else colors.onSurface,
                                )
                                IconButton(
                                    onClick = { copy("验证码", code.code) },
                                    backgroundColor = colors.surfaceVariant,
                                    cornerRadius = 19.dp,
                                    minHeight = 38.dp,
                                    minWidth = 38.dp,
                                ) {
                                    Glyph(PassIcons.Copy, colors.onSurface, size = 17.dp)
                                }
                            }
                            LinearProgressIndicator(
                                progress = { code.progress.coerceIn(0.02f, 1f) },
                                height = 5.dp,
                                colors = ProgressIndicatorDefaults.progressIndicatorColors(
                                    foregroundColor = barColor,
                                    backgroundColor = colors.surfaceVariant,
                                ),
                            )
                        }
                    }
                }
            }

            if (entry.username.isNotBlank() || entry.password.isNotBlank() || entry.url.isNotBlank()) {
                item(key = "creds") {
                    HyperCard(insideMargin = PaddingValues(0.dp)) {
                        var hasPrev = false
                        if (entry.username.isNotBlank()) {
                            hasPrev = true
                            BasicComponent(
                                title = "账号 / 用户名",
                                summary = entry.username,
                                onClick = { copy("用户名", entry.username, sensitive = false) },
                                endActions = {
                                    IconButton(
                                        onClick = { copy("用户名", entry.username, sensitive = false) },
                                        backgroundColor = colors.surfaceVariant,
                                        cornerRadius = 18.dp,
                                        minHeight = 36.dp,
                                        minWidth = 36.dp,
                                    ) {
                                        Glyph(PassIcons.Copy, colors.onSurface, size = 16.dp)
                                    }
                                },
                            )
                        }
                        if (entry.password.isNotBlank()) {
                            if (hasPrev) HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                            hasPrev = true
                            BasicComponent(
                                onClick = { copy("密码", entry.password, sensitive = true) },
                                endActions = {
                                    IconButton(
                                        onClick = { revealPassword = !revealPassword },
                                        backgroundColor = colors.surfaceVariant,
                                        cornerRadius = 18.dp,
                                        minHeight = 36.dp,
                                        minWidth = 36.dp,
                                    ) {
                                        Glyph(
                                            if (revealPassword) PassIcons.EyeOff else PassIcons.Eye,
                                            colors.onSurface,
                                            size = 16.dp,
                                        )
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    IconButton(
                                        onClick = { copy("密码", entry.password, sensitive = true) },
                                        backgroundColor = colors.surfaceVariant,
                                        cornerRadius = 18.dp,
                                        minHeight = 36.dp,
                                        minWidth = 36.dp,
                                    ) {
                                        Glyph(PassIcons.Copy, colors.onSurface, size = 16.dp)
                                    }
                                },
                            ) {
                                Text(
                                    text = "密码",
                                    style = MiuixTheme.textStyles.headline1,
                                    fontWeight = FontWeight.Medium,
                                    color = colors.onSurface,
                                )
                                Text(
                                    text = if (revealPassword) entry.password else "•".repeat(entry.password.length.coerceIn(8, 18)),
                                    style = MiuixTheme.textStyles.body2,
                                    fontFamily = if (revealPassword) FontFamily.Monospace else FontFamily.Default,
                                    color = colors.onSurfaceVariantSummary,
                                )
                            }
                        }
                        if (entry.url.isNotBlank()) {
                            if (hasPrev) HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                            BasicComponent(
                                title = "网址",
                                summary = entry.url,
                                onClick = { copy("网址", entry.url, sensitive = false) },
                                endActions = {
                                    IconButton(
                                        onClick = { copy("网址", entry.url, sensitive = false) },
                                        backgroundColor = colors.surfaceVariant,
                                        cornerRadius = 18.dp,
                                        minHeight = 36.dp,
                                        minWidth = 36.dp,
                                    ) {
                                        Glyph(PassIcons.Copy, colors.onSurface, size = 16.dp)
                                    }
                                },
                            )
                        }
                    }
                }
            }

            if (entry.passkey != null) {
                item(key = "passkey") {
                    val pk = entry.passkey
                    HyperCard {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Glyph(PassIcons.KeyPasskey, PassColors.Purple, size = 18.dp)
                                Text("通行密钥 (Passkey)", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = colors.onSurface)
                                TagPill("KeePassXC 兼容", PassColors.Purple)
                            }
                            Text("依赖方域名：${pk.relyingParty}", fontSize = 13.5.sp, color = colors.onSurfaceSecondary)
                            if (pk.username.isNotBlank()) {
                                Text("通行密钥账号：${pk.username}", fontSize = 13.5.sp, color = colors.onSurfaceSecondary)
                            }
                            Text(
                                text = "凭据 ID：${pk.credentialId.take(28)}...",
                                fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace,
                                color = colors.onBackgroundVariant,
                            )
                        }
                    }
                }
            }

            if (entry.notes.isNotBlank()) {
                item(key = "notes") {
                    HyperCard {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("备注", fontSize = 12.sp, color = colors.onBackgroundVariant)
                            Text(entry.notes, fontSize = 14.5.sp, color = colors.onSurface)
                        }
                    }
                }
            }

            item(key = "danger") {
                Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                    HyperSecondaryButton(
                        text = "删除此条目",
                        leadingIcon = PassIcons.Trash,
                        tint = PassColors.Danger,
                        onClick = { showDeleteDialog = true },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

@Composable
fun EntryEditorScreen(
    existing: VaultEntry?,
    groups: List<VaultGroup>,
    defaultOtpOnly: Boolean = false,
    prefillOtpUri: String? = null,
    scannedOtpResult: String? = null,
    onConsumeScannedOtp: () -> Unit = {},
    onScanOtp: () -> Unit = {},
    onBack: () -> Unit,
    onSave: (EntryDraft) -> Unit,
) {
    BackHandler(onBack = onBack)
    val colors = MiuixTheme.colorScheme
    val pageState = rememberTeakPageScrollState()
    val listState = rememberLazyListState()

    val parsedPrefill = remember(prefillOtpUri) {
        prefillOtpUri?.let { TotpEngine.parse(it) }
    }

    val titleState = rememberTextFieldState(
        initialText = existing?.title ?: parsedPrefill?.issuer?.ifBlank { parsedPrefill.label }.orEmpty(),
    )
    val usernameState = rememberTextFieldState(
        initialText = existing?.username ?: parsedPrefill?.label.orEmpty(),
    )
    val passwordState = rememberTextFieldState(initialText = existing?.password.orEmpty())
    val urlState = rememberTextFieldState(initialText = existing?.url.orEmpty())
    val otpState = rememberTextFieldState(initialText = existing?.otpUri ?: prefillOtpUri.orEmpty())
    val notesState = rememberTextFieldState(initialText = existing?.notes.orEmpty())
    var errorMsg by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(scannedOtpResult) {
        val raw = scannedOtpResult
        if (!raw.isNullOrBlank()) {
            otpState.setTextAndPlaceCursorAtEnd(raw)
            val p = TotpEngine.parse(raw)
            if (p != null) {
                if (titleState.text.isBlank() && p.issuer.isNotBlank()) {
                    titleState.setTextAndPlaceCursorAtEnd(p.issuer)
                }
                if (usernameState.text.isBlank() && p.label.isNotBlank()) {
                    usernameState.setTextAndPlaceCursorAtEnd(p.label)
                }
            }
            onConsumeScannedOtp()
        }
    }

    val otpText = otpState.text.toString()
    val parsedOtpPreview = remember(otpText) {
        if (otpText.isBlank()) null else TotpEngine.parse(otpText)
    }

    LaunchedEffect(otpText) {
        if (otpText.isNotBlank()) {
            val p = TotpEngine.parse(otpText)
            if (p != null) {
                if (titleState.text.isBlank() && p.issuer.isNotBlank()) {
                    titleState.setTextAndPlaceCursorAtEnd(p.issuer)
                }
                if (usernameState.text.isBlank() && p.label.isNotBlank()) {
                    usernameState.setTextAndPlaceCursorAtEnd(p.label)
                }
            }
        }
    }

    val screenTitle = when {
        existing != null -> "编辑条目"
        defaultOtpOnly -> "添加独立验证码"
        else -> "新建条目"
    }

    TeakPageScaffold(
        title = screenTitle,
        onBack = onBack,
        showBackButton = true,
        pageState = pageState,
    ) {
        TrackTeakPageScroll(listState, pageState)
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .imePadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(
                top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() +
                    TeakChromeDefaults.ContentTopPadding,
                bottom = 80.dp,
            ),
        ) {
            item(key = "title_hdr") {
                TeakLargeTitle(
                    title = screenTitle,
                    subtitle = if (defaultOtpOnly) "密码可留空，直接作为纯 OTP 验证器条目保存" else "所有字段都会加密写入 .kdbx",
                    pageState = pageState,
                    modifier = Modifier.padding(horizontal = TeakChromeDefaults.ContentHorizontalPadding),
                )
            }

            item(key = "form_main") {
                HyperCard {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        TextField(
                            state = titleState,
                            label = "标题（如 GitHub、Google、OpenAI）",
                            lineLimits = TextFieldLineLimits.SingleLine,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        TextField(
                            state = usernameState,
                            label = "用户名 / 邮箱（可选）",
                            lineLimits = TextFieldLineLimits.SingleLine,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        if (!defaultOtpOnly || passwordState.text.isNotBlank() || existing != null) {
                            TextField(
                                state = passwordState,
                                label = "密码（纯 OTP 条目可留空）",
                                lineLimits = TextFieldLineLimits.SingleLine,
                                trailingIcon = {
                                    IconButton(
                                        onClick = {
                                            passwordState.setTextAndPlaceCursorAtEnd(
                                                PasswordGenerator.generate(GeneratorConfig()),
                                            )
                                        },
                                        minHeight = 36.dp,
                                        minWidth = 36.dp,
                                    ) {
                                        Glyph(PassIcons.SparklesGen, colors.primary, size = 18.dp)
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        if (!defaultOtpOnly || urlState.text.isNotBlank() || existing != null) {
                            TextField(
                                state = urlState,
                                label = "网址（如 https://github.com，可选）",
                                lineLimits = TextFieldLineLimits.SingleLine,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }

            item(key = "form_otp") {
                HyperCard {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "动态验证码 (TOTP / OTP)",
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.onSurface,
                            )
                            HyperSecondaryButton(
                                text = "扫二维码",
                                leadingIcon = PassIcons.QrScan,
                                onClick = onScanOtp,
                            )
                        }
                        TextField(
                            state = otpState,
                            label = "粘贴 otpauth:// 链接或 Base32 密钥",
                            modifier = Modifier.fillMaxWidth(),
                        )
                        if (otpText.isNotBlank()) {
                            if (parsedOtpPreview != null) {
                                val preview = TotpEngine.generate(parsedOtpPreview)
                                Text(
                                    text = "已识别有效密钥 · 当前验证码：${preview.formattedCode}（${parsedOtpPreview.periodSeconds}s / ${parsedOtpPreview.digits}位）",
                                    fontSize = 12.5.sp,
                                    color = PassColors.Success,
                                )
                            } else {
                                Text(
                                    text = "密钥格式暂无法识别，请检查 Base32 或 otpauth:// 链接",
                                    fontSize = 12.5.sp,
                                    color = PassColors.Danger,
                                )
                            }
                        }
                    }
                }
            }

            item(key = "form_notes") {
                HyperCard {
                    TextField(
                        state = notesState,
                        label = "备注（可选）",
                        lineLimits = TextFieldLineLimits.MultiLine(minHeightInLines = 3),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            if (!errorMsg.isNullOrBlank()) {
                item(key = "err") {
                    Text(
                        text = errorMsg!!,
                        fontSize = 13.sp,
                        color = PassColors.Danger,
                        modifier = Modifier.padding(horizontal = 24.dp),
                    )
                }
            }

            item(key = "save_btn") {
                Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                    HyperPrimaryButton(
                        text = "保存到密码库",
                        onClick = {
                            val title = titleState.text.toString()
                            val username = usernameState.text.toString()
                            val otpInput = otpState.text.toString()
                            if (title.isBlank() && username.isBlank() && otpInput.isBlank()) {
                                errorMsg = "请至少填写标题或 OTP 密钥"
                                return@HyperPrimaryButton
                            }
                            if (otpInput.isNotBlank() && TotpEngine.parse(otpInput) == null) {
                                errorMsg = "OTP 密钥格式无效，请检查后重试"
                                return@HyperPrimaryButton
                            }
                            errorMsg = null
                            onSave(
                                EntryDraft(
                                    id = existing?.id,
                                    groupId = existing?.groupId ?: groups.firstOrNull()?.id,
                                    title = title.trim().ifBlank { username.trim().ifBlank { "未命名条目" } },
                                    username = username.trim(),
                                    password = passwordState.text.toString(),
                                    url = urlState.text.toString().trim(),
                                    notes = notesState.text.toString().trim(),
                                    otpInput = otpInput.trim(),
                                ),
                            )
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}
