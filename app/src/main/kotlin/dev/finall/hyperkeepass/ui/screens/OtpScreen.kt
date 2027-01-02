package dev.finall.hyperkeepass.ui.screens

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.aritxonly.teak.common.chrome.TeakChromeDefaults
import com.aritxonly.teak.common.chrome.TeakLargeTitle
import com.aritxonly.teak.common.chrome.TeakPageScaffold
import com.aritxonly.teak.common.chrome.TeakTopGlassButton
import com.aritxonly.teak.common.chrome.TrackTeakPageScroll
import com.aritxonly.teak.common.chrome.rememberTeakPageScrollState
import dev.finall.hyperkeepass.ui.PassIcons
import dev.finall.hyperkeepass.ui.components.EmptyStateCard
import dev.finall.hyperkeepass.ui.components.Glyph
import dev.finall.hyperkeepass.ui.components.TotpCard
import dev.finall.hyperkeepass.vault.ClipboardHelper
import dev.finall.hyperkeepass.vault.TotpEngine
import dev.finall.hyperkeepass.vault.VaultEntry
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.basic.PullToRefresh
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun OtpScreen(
    entries: List<VaultEntry>,
    clipboardClearSeconds: Int,
    isRefreshing: Boolean = false,
    onRefresh: () -> Unit = {},
    onScanOtp: () -> Unit,
    onAddOtpOnly: () -> Unit,
    onOpenEntry: (VaultEntry) -> Unit,
    onOpenSettings: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val context = LocalContext.current
    val pageState = rememberTeakPageScrollState()
    val listState = rememberLazyListState()

    val otpEntries = remember(entries) { entries.filter { it.totp != null } }
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(otpEntries.size) {
        while (true) {
            nowMillis = System.currentTimeMillis()
            delay(250L)
        }
    }

    TeakPageScaffold(
        title = "验证码",
        onBack = {},
        showBackButton = false,
        pageState = pageState,
        topBarLeading = {
            TeakTopGlassButton(onClick = onScanOtp) {
                Glyph(PassIcons.QrScan, colors.onSurface, size = 20.dp)
            }
        },
        topBarActions = {
            TeakTopGlassButton(onClick = onAddOtpOnly) {
                Glyph(PassIcons.Plus, colors.onSurface, size = 21.dp)
            }
            TeakTopGlassButton(onClick = onOpenSettings) {
                Glyph(PassIcons.Settings, colors.onSurface, size = 20.dp)
            }
        },
    ) {
        val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        TrackTeakPageScroll(listState, pageState)
        PullToRefresh(
            isRefreshing = isRefreshing,
            onRefresh = onRefresh,
            contentPadding = PaddingValues(top = statusBarTop + TeakChromeDefaults.TopBarHeight),
            modifier = Modifier.fillMaxSize(),
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(
                    top = statusBarTop + TeakChromeDefaults.ContentTopPadding,
                    bottom = 148.dp,
                ),
            ) {
            item(key = "title") {
                TeakLargeTitle(
                    title = "验证码",
                    subtitle = "${otpEntries.size} 项动态口令 · 支持独立 OTP（无需绑定密码）",
                    pageState = pageState,
                    modifier = Modifier.padding(horizontal = TeakChromeDefaults.ContentHorizontalPadding),
                )
            }

            if (otpEntries.isEmpty()) {
                item(key = "empty_otp") {
                    EmptyStateCard(
                        icon = PassIcons.ClockOtp,
                        title = "还没有动态验证码",
                        subtitle = "点下方扫码直接扫网站的 2FA 二维码，或点右上角 + 手动粘贴密钥（无需绑定密码）。",
                        actionLabel = "扫二维码添加 OTP",
                        onAction = onScanOtp,
                    )
                }
            } else {
                items(otpEntries, key = { it.id }) { entry ->
                    val cfg = entry.totp ?: return@items
                    val code = TotpEngine.generate(cfg, nowMillis)
                    TotpCard(
                        entry = entry,
                        totpCode = code,
                        onCopy = {
                            ClipboardHelper.copySensitive(context, "OTP ${entry.title}", code.code, clipboardClearSeconds)
                            Toast.makeText(context, "已复制验证码 ${code.formattedCode}", Toast.LENGTH_SHORT).show()
                        },
                        onClick = { onOpenEntry(entry) },
                    )
                }
            }
            }
        }
    }
}
