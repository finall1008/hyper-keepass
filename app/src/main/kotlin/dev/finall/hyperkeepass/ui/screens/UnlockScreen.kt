package dev.finall.hyperkeepass.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aritxonly.teak.common.settings.TeakSettingsSwitchRow
import dev.finall.hyperkeepass.ui.PassColors
import dev.finall.hyperkeepass.ui.PassIcons
import dev.finall.hyperkeepass.ui.components.Glyph
import dev.finall.hyperkeepass.ui.components.HyperCard
import dev.finall.hyperkeepass.ui.components.HyperPrimaryButton
import dev.finall.hyperkeepass.ui.components.HyperSecondaryButton
import dev.finall.hyperkeepass.vault.QuickUnlockMethod
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun UnlockScreen(
    databaseName: String,
    databaseUri: String,
    boundUnlockMethod: QuickUnlockMethod,
    availableUnlockMethod: QuickUnlockMethod,
    isUnlocking: Boolean,
    errorMessage: String?,
    oneDriveEmail: String = "",
    oneDriveDeviceCode: String? = null,
    onConnectOneDrive: (() -> Unit)? = null,
    onPickDatabase: () -> Unit,
    onCreateDatabase: (String) -> Unit,
    onUnlockWithPassword: (password: String, bindBiometric: Boolean) -> Unit,
    onUnlockWithBiometric: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val passwordState = rememberTextFieldState()
    var showPassword by remember { mutableStateOf(false) }
    var bindBiometric by remember(databaseUri, boundUnlockMethod, availableUnlockMethod) {
        mutableStateOf(availableUnlockMethod.isAvailable && !boundUnlockMethod.isAvailable)
    }
    var creatingNew by remember { mutableStateOf(false) }
    val newDbPasswordState = rememberTextFieldState()
    val newDbConfirmState = rememberTextFieldState()
    var localError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(databaseUri) {
        passwordState.clearText()
    }

    // Auto-trigger quick unlock once when returning to unlock screen with bound credential
    var autoPrompted by remember(databaseUri) { mutableStateOf(false) }
    LaunchedEffect(databaseUri, boundUnlockMethod) {
        if (databaseUri.isNotBlank() && boundUnlockMethod.isAvailable && !autoPrompted) {
            autoPrompted = true
            onUnlockWithBiometric()
        }
    }

    val maskTransformation = remember {
        OutputTransformation {
            if (length > 0) replace(0, length, "•".repeat(length))
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .navigationBarsPadding()
            .imePadding(),
        contentPadding = PaddingValues(
            top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 32.dp,
            bottom = 48.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(key = "hero") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(68.dp)
                        .clip(CircleShape)
                        .background(colors.primary.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Glyph(PassIcons.ShieldKey, colors.primary, size = 34.dp)
                }
                Text(
                    text = "HyperPass",
                    fontSize = 30.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.onBackground,
                )
                Text(
                    text = "KeePass 密码库 · 动态验证码 · 通行密钥",
                    fontSize = 14.sp,
                    color = colors.onBackgroundVariant,
                )
            }
        }

        item(key = "db_card") {
            HyperCard {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "当前密码库",
                                fontSize = 12.5.sp,
                                color = colors.onBackgroundVariant,
                            )
                            Text(
                                text = databaseName.ifBlank { "尚未选择 .kdbx 文件" },
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.onSurface,
                            )
                        }
                        HyperSecondaryButton(
                            text = if (databaseUri.isBlank()) "本地文件" else "更换",
                            leadingIcon = PassIcons.Folder,
                            onClick = {
                                creatingNew = false
                                onPickDatabase()
                            },
                        )
                    }

                    if (onConnectOneDrive != null) {
                        val isUsingDirectOneDrive = databaseUri.startsWith("onedrive://", ignoreCase = true)
                        if (!oneDriveDeviceCode.isNullOrBlank()) {
                            Text(
                                text = "已在浏览器打开微软授权页，请输入并确认授权码：$oneDriveDeviceCode（已自动复制到剪贴板）",
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.primary,
                            )
                        } else if (!isUsingDirectOneDrive) {
                            HyperPrimaryButton(
                                text = if (oneDriveEmail.isNotBlank()) "切换到 OneDrive 直连（$oneDriveEmail）" else "直连 OneDrive 双向同步（推荐）",
                                onClick = onConnectOneDrive,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        } else if (oneDriveEmail.isNotBlank()) {
                            Text(
                                text = "OneDrive 原生双向同步已连接 · $oneDriveEmail",
                                fontSize = 12.5.sp,
                                color = PassColors.Success,
                            )
                        }
                    }

                    if (databaseUri.isBlank() && !creatingNew) {
                        Text(
                            text = "在系统文件选择器中直接选择 OneDrive 里的 Vault/passwords.kdbx，即可与 Mac / Windows / iPhone 实时同步。",
                            fontSize = 13.sp,
                            color = colors.onBackgroundVariant,
                        )
                        HyperSecondaryButton(
                            text = "或新建本地 .kdbx 密码库",
                            onClick = { creatingNew = true },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }

        if (creatingNew) {
            item(key = "create_card") {
                HyperCard {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            text = "新建 KeePass 密码库",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onSurface,
                        )
                        TextField(
                            state = newDbPasswordState,
                            label = "设置主密码",
                            outputTransformation = maskTransformation,
                            lineLimits = TextFieldLineLimits.SingleLine,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        TextField(
                            state = newDbConfirmState,
                            label = "确认主密码",
                            outputTransformation = maskTransformation,
                            lineLimits = TextFieldLineLimits.SingleLine,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        if (!localError.isNullOrBlank()) {
                            Text(text = localError!!, fontSize = 13.sp, color = PassColors.Danger)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            HyperSecondaryButton(
                                text = "取消",
                                onClick = { creatingNew = false; localError = null },
                                modifier = Modifier.weight(1f),
                            )
                            HyperPrimaryButton(
                                text = "选择保存位置",
                                onClick = {
                                    val p1 = newDbPasswordState.text.toString()
                                    val p2 = newDbConfirmState.text.toString()
                                    when {
                                        p1.isEmpty() -> localError = "主密码不能为空"
                                        p1 != p2 -> localError = "两次输入的主密码不一致"
                                        else -> {
                                            localError = null
                                            onCreateDatabase(p1)
                                        }
                                    }
                                },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        } else if (databaseUri.isNotBlank()) {
            item(key = "unlock_card") {
                HyperCard {
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        if (boundUnlockMethod.isAvailable) {
                            HyperPrimaryButton(
                                text = if (isUnlocking) "正在解锁..." else boundUnlockMethod.oneTapButtonLabel,
                                leadingIcon = if (boundUnlockMethod == QuickUnlockMethod.BIOMETRIC) {
                                    PassIcons.Fingerprint
                                } else {
                                    PassIcons.Lock
                                },
                                enabled = !isUnlocking,
                                onClick = onUnlockWithBiometric,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Spacer(Modifier.height(2.dp))
                        }

                        TextField(
                            state = passwordState,
                            label = "输入主密码",
                            lineLimits = TextFieldLineLimits.SingleLine,
                            outputTransformation = if (showPassword) null else maskTransformation,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Password,
                                imeAction = ImeAction.Done,
                            ),
                            onKeyboardAction = {
                                val pwd = passwordState.text.toString()
                                if (pwd.isNotEmpty() && !isUnlocking) {
                                    onUnlockWithPassword(pwd, bindBiometric)
                                }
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

                        if (availableUnlockMethod.isAvailable) {
                            val switchTitle = when {
                                boundUnlockMethod == availableUnlockMethod ->
                                    "解锁后更新${availableUnlockMethod.displayName}绑定"
                                boundUnlockMethod.isAvailable ->
                                    "解锁后切换为${availableUnlockMethod.displayName}绑定"
                                else ->
                                    "解锁后自动绑定${availableUnlockMethod.displayName}"
                            }
                            TeakSettingsSwitchRow(
                                title = switchTitle,
                                checked = bindBiometric,
                                onCheckedChange = { bindBiometric = it },
                            )
                        }

                        if (!errorMessage.isNullOrBlank()) {
                            Text(
                                text = errorMessage,
                                fontSize = 13.sp,
                                color = PassColors.Danger,
                            )
                        }

                        HyperPrimaryButton(
                            text = if (isUnlocking) "正在解密密码库..." else "主密码解锁",
                            enabled = passwordState.text.isNotEmpty() && !isUnlocking,
                            onClick = { onUnlockWithPassword(passwordState.text.toString(), bindBiometric) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }
}
