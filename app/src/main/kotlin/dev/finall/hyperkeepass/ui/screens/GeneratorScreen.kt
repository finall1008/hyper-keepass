package dev.finall.hyperkeepass.ui.screens

import android.widget.Toast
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import com.aritxonly.teak.common.settings.TeakSettingsCard
import com.aritxonly.teak.common.settings.TeakSettingsSwitchRow
import dev.finall.hyperkeepass.ui.PassColors
import dev.finall.hyperkeepass.ui.PassIcons
import dev.finall.hyperkeepass.ui.components.Glyph
import dev.finall.hyperkeepass.ui.components.HyperCard
import dev.finall.hyperkeepass.ui.components.HyperPrimaryButton
import dev.finall.hyperkeepass.ui.components.HyperSecondaryButton
import dev.finall.hyperkeepass.vault.ClipboardHelper
import dev.finall.hyperkeepass.vault.GeneratorConfig
import dev.finall.hyperkeepass.vault.PasswordGenerator
import top.yukonga.miuix.kmp.basic.Slider
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.roundToInt

@Composable
fun GeneratorScreen(
    clipboardClearSeconds: Int,
    onOpenSettings: () -> Unit,
    onLock: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val context = LocalContext.current
    val pageState = rememberTeakPageScrollState()
    val listState = rememberLazyListState()

    var config by remember { mutableStateOf(GeneratorConfig()) }
    var password by remember { mutableStateOf(PasswordGenerator.generate(config)) }

    fun regenerate(next: GeneratorConfig = config) {
        config = next
        password = PasswordGenerator.generate(next)
    }

    val entropy = remember(password) { PasswordGenerator.estimateEntropyBits(password) }
    val strengthText = remember(entropy) { PasswordGenerator.strengthLabel(entropy) }
    val strengthColor = when {
        entropy < 45 -> PassColors.Danger
        entropy < 70 -> PassColors.Warning
        else -> PassColors.Success
    }

    TeakPageScaffold(
        title = "生成器",
        onBack = {},
        showBackButton = false,
        pageState = pageState,
        topBarActions = {
            TeakTopGlassButton(onClick = onLock) {
                Glyph(PassIcons.Lock, colors.onSurface, size = 20.dp)
            }
            TeakTopGlassButton(onClick = onOpenSettings) {
                Glyph(PassIcons.Settings, colors.onSurface, size = 20.dp)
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
                bottom = 148.dp,
            ),
        ) {
            item(key = "title") {
                TeakLargeTitle(
                    title = "密码生成",
                    subtitle = "本地安全随机 · ${config.length} 位 · $strengthText（${entropy.roundToInt()} bit）",
                    pageState = pageState,
                    modifier = Modifier.padding(horizontal = TeakChromeDefaults.ContentHorizontalPadding),
                )
            }

            item(key = "preview") {
                HyperCard {
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Text(
                            text = password,
                            fontSize = 22.sp,
                            lineHeight = 30.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                            color = colors.onSurface,
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(5.dp)
                                .clip(RoundedCornerShape(50))
                                .background(colors.surfaceVariant),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth((entropy / 128.0).toFloat().coerceIn(0.1f, 1f))
                                    .height(5.dp)
                                    .clip(RoundedCornerShape(50))
                                    .background(strengthColor),
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            HyperPrimaryButton(
                                text = "复制密码",
                                leadingIcon = PassIcons.Copy,
                                onClick = {
                                    ClipboardHelper.copySensitive(context, "Generated Password", password, clipboardClearSeconds)
                                    Toast.makeText(context, "已复制密码", Toast.LENGTH_SHORT).show()
                                },
                                modifier = Modifier.weight(1f),
                            )
                            HyperSecondaryButton(
                                text = "换一个",
                                leadingIcon = PassIcons.Refresh,
                                onClick = { regenerate() },
                            )
                        }
                    }
                }
            }

            item(key = "length") {
                HyperCard {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "密码长度",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium,
                                color = colors.onSurface,
                            )
                            Text(
                                text = "${config.length} 位",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = colors.primary,
                            )
                        }
                        Slider(
                            value = config.length.toFloat(),
                            onValueChange = { regenerate(config.copy(length = it.roundToInt())) },
                            valueRange = 8f..48f,
                        )
                    }
                }
            }

            item(key = "options") {
                Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                    TeakSettingsCard("字符集") {
                        TeakSettingsSwitchRow(
                            title = "小写字母 (a-z)",
                            checked = config.includeLower,
                            onCheckedChange = { regenerate(config.copy(includeLower = it)) },
                        )
                        TeakSettingsSwitchRow(
                            title = "大写字母 (A-Z)",
                            checked = config.includeUpper,
                            onCheckedChange = { regenerate(config.copy(includeUpper = it)) },
                        )
                        TeakSettingsSwitchRow(
                            title = "数字 (0-9)",
                            checked = config.includeDigits,
                            onCheckedChange = { regenerate(config.copy(includeDigits = it)) },
                        )
                        TeakSettingsSwitchRow(
                            title = "特殊符号 (!@#\$...)",
                            checked = config.includeSymbols,
                            onCheckedChange = { regenerate(config.copy(includeSymbols = it)) },
                        )
                        TeakSettingsSwitchRow(
                            title = "排除易混淆字符 (0/O/1/l/I)",
                            checked = config.excludeAmbiguous,
                            onCheckedChange = { regenerate(config.copy(excludeAmbiguous = it)) },
                        )
                    }
                }
            }
        }
    }
}
