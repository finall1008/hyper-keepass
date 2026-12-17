package dev.finall.hyperkeepass.ui.screens

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.theme.MiuixTheme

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
    var confirmDelete by remember { mutableStateOf(false) }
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
                                Text(
                                    "${code.remainingSeconds}s",
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = barColor,
                                )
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
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(CircleShape)
                                        .background(colors.surfaceVariant)
                                        .clickable { copy("验证码", code.code) },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Glyph(PassIcons.Copy, colors.onSurface, size = 17.dp)
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(4.dp)
                                    .clip(RoundedCornerShape(50))
                                    .background(colors.surfaceVariant),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(code.progress.coerceIn(0.02f, 1f))
                                        .height(4.dp)
                                        .clip(RoundedCornerShape(50))
                                        .background(barColor),
                                )
                            }
                        }
                    }
                }
            }

            if (entry.username.isNotBlank() || entry.password.isNotBlank() || entry.url.isNotBlank()) {
                item(key = "creds") {
                    HyperCard {
                        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            if (entry.username.isNotBlank()) {
                                DetailFieldRow(
                                    label = "账号 / 用户名",
                                    value = entry.username,
                                    onCopy = { copy("用户名", entry.username, sensitive = false) },
                                )
                            }
                            if (entry.password.isNotBlank()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                        Text("密码", fontSize = 12.sp, color = colors.onBackgroundVariant)
                                        Text(
                                            text = if (revealPassword) entry.password else "•".repeat(entry.password.length.coerceIn(8, 18)),
                                            fontSize = 16.sp,
                                            fontFamily = if (revealPassword) FontFamily.Monospace else FontFamily.Default,
                                            color = colors.onSurface,
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .size(36.dp)
                                            .clip(CircleShape)
                                            .background(colors.surfaceVariant)
                                            .clickable { revealPassword = !revealPassword },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Glyph(if (revealPassword) PassIcons.EyeOff else PassIcons.Eye, colors.onSurface, size = 16.dp)
                                    }
                                    Box(
                                        modifier = Modifier
                                            .size(36.dp)
                                            .clip(CircleShape)
                                            .background(colors.surfaceVariant)
                                            .clickable { copy("密码", entry.password, sensitive = true) },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Glyph(PassIcons.Copy, colors.onSurface, size = 16.dp)
                                    }
                                }
                            }
                            if (entry.url.isNotBlank()) {
                                DetailFieldRow(
                                    label = "网址",
                                    value = entry.url,
                                    onCopy = { copy("网址", entry.url, sensitive = false) },
                                )
                            }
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
                    if (!confirmDelete) {
                        HyperSecondaryButton(
                            text = "删除此条目",
                            leadingIcon = PassIcons.Trash,
                            tint = PassColors.Danger,
                            onClick = { confirmDelete = true },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            HyperSecondaryButton(
                                text = "取消",
                                onClick = { confirmDelete = false },
                                modifier = Modifier.weight(1f),
                            )
                            HyperPrimaryButton(
                                text = "确认删除",
                                containerColor = PassColors.Danger,
                                onClick = onDelete,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailFieldRow(
    label: String,
    value: String,
    onCopy: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(label, fontSize = 12.sp, color = colors.onBackgroundVariant)
            Text(value, fontSize = 15.5.sp, color = colors.onSurface)
        }
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(colors.surfaceVariant)
                .clickable(onClick = onCopy),
            contentAlignment = Alignment.Center,
        ) {
            Glyph(PassIcons.Copy, colors.onSurface, size = 16.dp)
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

    var title by remember(existing, prefillOtpUri) {
        mutableStateOf(
            existing?.title ?: parsedPrefill?.issuer?.ifBlank { parsedPrefill.label }.orEmpty(),
        )
    }
    var username by remember(existing, prefillOtpUri) {
        mutableStateOf(existing?.username ?: parsedPrefill?.label.orEmpty())
    }
    var password by remember(existing) { mutableStateOf(existing?.password.orEmpty()) }
    var url by remember(existing) { mutableStateOf(existing?.url.orEmpty()) }
    var otpInput by remember(existing, prefillOtpUri) {
        mutableStateOf(existing?.otpUri ?: prefillOtpUri.orEmpty())
    }
    var notes by remember(existing) { mutableStateOf(existing?.notes.orEmpty()) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(scannedOtpResult) {
        val raw = scannedOtpResult
        if (!raw.isNullOrBlank()) {
            otpInput = raw
            val p = TotpEngine.parse(raw)
            if (p != null) {
                if (title.isBlank() && p.issuer.isNotBlank()) title = p.issuer
                if (username.isBlank() && p.label.isNotBlank()) username = p.label
            }
            onConsumeScannedOtp()
        }
    }

    val parsedOtpPreview = remember(otpInput) {
        if (otpInput.isBlank()) null else TotpEngine.parse(otpInput)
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
                            value = title,
                            onValueChange = { title = it; errorMsg = null },
                            label = "标题（如 GitHub、Google、OpenAI）",
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        TextField(
                            value = username,
                            onValueChange = { username = it },
                            label = "用户名 / 邮箱（可选）",
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        if (!defaultOtpOnly || password.isNotBlank() || existing != null) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                TextField(
                                    value = password,
                                    onValueChange = { password = it },
                                    label = "密码（纯 OTP 条目可留空）",
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                )
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(CircleShape)
                                        .background(colors.surfaceVariant)
                                        .clickable {
                                            password = PasswordGenerator.generate(GeneratorConfig())
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Glyph(PassIcons.SparklesGen, colors.primary, size = 19.dp)
                                }
                            }
                        }
                        if (!defaultOtpOnly || url.isNotBlank() || existing != null) {
                            TextField(
                                value = url,
                                onValueChange = { url = it },
                                label = "网址（如 https://github.com，可选）",
                                singleLine = true,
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
                            value = otpInput,
                            onValueChange = { raw ->
                                otpInput = raw
                                val p = TotpEngine.parse(raw)
                                if (p != null) {
                                    if (title.isBlank() && p.issuer.isNotBlank()) title = p.issuer
                                    if (username.isBlank() && p.label.isNotBlank()) username = p.label
                                }
                            },
                            label = "粘贴 otpauth:// 链接或 Base32 密钥",
                            modifier = Modifier.fillMaxWidth(),
                        )
                        if (otpInput.isNotBlank()) {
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
                        value = notes,
                        onValueChange = { notes = it },
                        label = "备注（可选）",
                        minLines = 3,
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
                            if (title.isBlank() && username.isBlank() && otpInput.isBlank()) {
                                errorMsg = "请至少填写标题或 OTP 密钥"
                                return@HyperPrimaryButton
                            }
                            if (otpInput.isNotBlank() && TotpEngine.parse(otpInput) == null) {
                                errorMsg = "OTP 密钥格式无效，请检查后重试"
                                return@HyperPrimaryButton
                            }
                            onSave(
                                EntryDraft(
                                    id = existing?.id,
                                    groupId = existing?.groupId ?: groups.firstOrNull()?.id,
                                    title = title.trim().ifBlank { username.trim().ifBlank { "未命名条目" } },
                                    username = username.trim(),
                                    password = password,
                                    url = url.trim(),
                                    notes = notes.trim(),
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
