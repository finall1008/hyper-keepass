package dev.finall.hyperkeepass.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import com.aritxonly.teak.common.chrome.TeakChromeDefaults
import com.aritxonly.teak.common.chrome.TeakPageScaffold
import com.aritxonly.teak.common.chrome.rememberTeakPageScrollState
import com.aritxonly.teak.common.settings.TeakSettingsActionRow
import com.aritxonly.teak.common.settings.TeakSettingsCard
import com.aritxonly.teak.common.settings.TeakSettingsDropdownRow
import com.aritxonly.teak.common.settings.TeakSettingsPage
import com.aritxonly.teak.common.settings.TeakSettingsSwitchRow
import com.aritxonly.teak.common.settings.TeakSettingsValueRow
import dev.finall.hyperkeepass.ui.PassColors
import dev.finall.hyperkeepass.vault.QuickUnlockMethod
import dev.finall.hyperkeepass.vault.UserPrefs

@Composable
fun SettingsScreen(
    prefs: UserPrefs,
    databaseName: String,
    oneDriveEmail: String,
    oneDriveConnected: Boolean,
    oneDriveDeviceCode: String?,
    availableUnlockMethod: QuickUnlockMethod,
    boundUnlockMethod: QuickUnlockMethod,
    isAutofillEnabled: Boolean,
    onBack: () -> Unit,
    onConnectOneDrive: () -> Unit,
    onToggleBiometric: (Boolean) -> Unit,
    onReloadDatabase: () -> Unit,
    onSwitchDatabase: () -> Unit,
    onOpenAutofillSettings: () -> Unit,
    onOpenCredentialSettings: () -> Unit,
    onUpdateAutoLockMinutes: (Int) -> Unit,
    onUpdateClipboardSeconds: (Int) -> Unit,
    onToggleAutoCopyTotp: (Boolean) -> Unit,
    onUpdateThemeMode: (Int) -> Unit,
) {
    BackHandler(onBack = onBack)
    val pageState = rememberTeakPageScrollState()

    val lockOptions = listOf(1, 5, 15, 30, 0)
    val lockLabels = listOf("1 分钟", "5 分钟", "15 分钟", "30 分钟", "永不自动锁定")
    val clipOptions = listOf(10, 20, 30, 60, 0)
    val clipLabels = listOf("10 秒", "20 秒", "30 秒", "60 秒", "不自动清空")
    val themeLabels = listOf("跟随系统", "浅色模式", "深色模式")

    val displayMethod = if (boundUnlockMethod.isAvailable) boundUnlockMethod else availableUnlockMethod
    val securityCardTitle = when (displayMethod) {
        QuickUnlockMethod.BIOMETRIC -> "安全与指纹"
        QuickUnlockMethod.DEVICE_CREDENTIAL -> "安全与锁屏密码"
        QuickUnlockMethod.NONE -> "安全与解锁"
    }
    val quickUnlockSwitchTitle = when (displayMethod) {
        QuickUnlockMethod.BIOMETRIC -> "指纹一键解锁"
        QuickUnlockMethod.DEVICE_CREDENTIAL -> "锁屏密码一键解锁"
        QuickUnlockMethod.NONE -> "快速解锁（设备未设置指纹或锁屏密码）"
    }

    TeakPageScaffold(
        title = "设置",
        onBack = onBack,
        showBackButton = true,
        pageState = pageState,
    ) {
        TeakSettingsPage(
            title = "设置",
            subtitle = "安全解锁、系统自动填充与通行密钥",
            pageState = pageState,
            contentPadding = PaddingValues(
                start = TeakChromeDefaults.ContentHorizontalPadding,
                end = TeakChromeDefaults.ContentHorizontalPadding,
                top = TeakChromeDefaults.ContentTopPadding,
                bottom = 80.dp,
            ),
        ) {
            item(key = "sec_bio") {
                TeakSettingsCard(securityCardTitle) {
                    TeakSettingsSwitchRow(
                        title = quickUnlockSwitchTitle,
                        checked = boundUnlockMethod.isAvailable,
                        onCheckedChange = { enable ->
                            if (!enable && boundUnlockMethod.isAvailable) {
                                onToggleBiometric(false)
                            } else if (enable && availableUnlockMethod.isAvailable) {
                                onToggleBiometric(true)
                            }
                        },
                    )
                    TeakSettingsDropdownRow(
                        title = "后台自动锁定",
                        options = lockLabels,
                        selected = lockOptions.indexOf(prefs.autoLockMinutes).coerceAtLeast(0),
                        onSelected = { idx -> onUpdateAutoLockMinutes(lockOptions[idx]) },
                    )
                    TeakSettingsDropdownRow(
                        title = "剪贴板自动清空",
                        options = clipLabels,
                        selected = clipOptions.indexOf(prefs.clipboardClearSeconds).coerceAtLeast(0),
                        onSelected = { idx -> onUpdateClipboardSeconds(clipOptions[idx]) },
                    )
                }
            }

            item(key = "sec_system") {
                TeakSettingsCard("系统自动填充与通行密钥") {
                    TeakSettingsValueRow(
                        title = "系统自动填充服务",
                        value = if (isAutofillEnabled) "已启用" else "未启用",
                    )
                    TeakSettingsActionRow(
                        title = if (isAutofillEnabled) "管理自动填充服务" else "设为系统自动填充服务",
                        color = if (isAutofillEnabled) null else PassColors.AccentLight,
                        onClick = onOpenAutofillSettings,
                    )
                    TeakSettingsActionRow(
                        title = "前往开启通行密钥（Passkey）服务",
                        color = PassColors.AccentLight,
                        onClick = onOpenCredentialSettings,
                    )
                    TeakSettingsSwitchRow(
                        title = "自动填充密码时同步复制 OTP",
                        checked = prefs.autoCopyTotpOnFill,
                        onCheckedChange = onToggleAutoCopyTotp,
                    )
                }
            }

            item(key = "sec_db") {
                TeakSettingsCard("数据库与 OneDrive 原生同步") {
                    TeakSettingsValueRow(
                        title = "当前密码库",
                        value = databaseName.ifBlank { "未打开" },
                    )
                    TeakSettingsValueRow(
                        title = "OneDrive 直连状态",
                        value = when {
                            !oneDriveDeviceCode.isNullOrBlank() -> "授权码：$oneDriveDeviceCode"
                            oneDriveConnected -> oneDriveEmail.ifBlank { "已连接" }
                            else -> "未连接"
                        },
                    )
                    TeakSettingsActionRow(
                        title = if (oneDriveConnected) "切换到 OneDrive 直连 Vault/passwords.kdbx" else "直连 OneDrive 双向同步（免第三方工具）",
                        color = PassColors.AccentLight,
                        onClick = onConnectOneDrive,
                    )
                    TeakSettingsActionRow(
                        title = "从云端重新加载最新密码库",
                        onClick = onReloadDatabase,
                    )
                    TeakSettingsActionRow(
                        title = "打开本地 .kdbx 文件",
                        onClick = onSwitchDatabase,
                    )
                }
            }

            item(key = "sec_appearance") {
                TeakSettingsCard("外观") {
                    TeakSettingsDropdownRow(
                        title = "主题模式",
                        options = themeLabels,
                        selected = prefs.themeMode.coerceIn(0, 2),
                        onSelected = onUpdateThemeMode,
                    )
                }
            }
        }
    }
}
