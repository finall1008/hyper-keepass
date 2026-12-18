package dev.finall.hyperkeepass.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aritxonly.teak.common.chrome.TeakContinuousCornerShape
import dev.finall.hyperkeepass.ui.PassColors
import dev.finall.hyperkeepass.ui.PassIcons
import dev.finall.hyperkeepass.vault.TotpCode
import dev.finall.hyperkeepass.vault.VaultEntry
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.InputField
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.ProgressIndicatorDefaults
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.basic.Search
import top.yukonga.miuix.kmp.icon.basic.SearchCleanup
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.PressFeedbackType

val CardShape: Shape = TeakContinuousCornerShape(22.dp)
val AvatarShape: Shape = TeakContinuousCornerShape(13.dp)

@Composable
fun Glyph(
    icon: ImageVector,
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 20.dp,
) {
    Image(
        painter = rememberVectorPainter(icon),
        contentDescription = null,
        modifier = modifier.size(size),
        colorFilter = ColorFilter.tint(tint),
    )
}

@Composable
fun HyperCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    insideMargin: PaddingValues = PaddingValues(16.dp),
    content: @Composable () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val cardModifier = modifier
        .fillMaxWidth()
        .padding(horizontal = 16.dp)
    if (onClick != null) {
        Card(
            modifier = cardModifier,
            insideMargin = insideMargin,
            colors = CardDefaults.defaultColors(color = colors.surfaceContainer),
            pressFeedbackType = PressFeedbackType.Sink,
            showIndication = true,
            onClick = onClick,
        ) {
            content()
        }
    } else {
        Card(
            modifier = cardModifier,
            insideMargin = insideMargin,
            colors = CardDefaults.defaultColors(color = colors.surfaceContainer),
        ) {
            content()
        }
    }
}

@Composable
fun SectionHeader(
    text: String,
    trailing: String? = null,
) {
    val colors = MiuixTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(end = 24.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SmallTitle(
            text = text,
            insideMargin = PaddingValues(start = 24.dp, top = 6.dp, end = 12.dp, bottom = 4.dp),
        )
        if (!trailing.isNullOrBlank()) {
            Text(
                text = trailing,
                fontSize = 12.5.sp,
                color = colors.onBackgroundVariant,
            )
        }
    }
}

@Composable
fun HyperPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    containerColor: Color = MiuixTheme.colorScheme.primary,
    contentColor: Color = MiuixTheme.colorScheme.onPrimary,
    leadingIcon: ImageVector? = null,
) {
    val resolvedContent = if (enabled) contentColor else contentColor.copy(alpha = 0.7f)
    Button(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        colors = ButtonDefaults.buttonColorsPrimary(
            color = containerColor,
            disabledColor = containerColor.copy(alpha = 0.42f),
            contentColor = contentColor,
            disabledContentColor = contentColor.copy(alpha = 0.7f),
        ),
    ) {
        if (leadingIcon != null) {
            Glyph(leadingIcon, resolvedContent, size = 18.dp)
            Spacer(Modifier.width(8.dp))
        }
        Text(
            text = text,
            color = resolvedContent,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun HyperSecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingIcon: ImageVector? = null,
    tint: Color = MiuixTheme.colorScheme.onSurface,
) {
    val colors = MiuixTheme.colorScheme
    val resolvedTint = if (enabled) tint else colors.disabledOnSurface
    Button(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        colors = ButtonDefaults.buttonColors(
            color = colors.surfaceVariant,
            disabledColor = colors.surfaceVariant.copy(alpha = 0.55f),
            contentColor = tint,
            disabledContentColor = colors.disabledOnSurface,
        ),
    ) {
        if (leadingIcon != null) {
            Glyph(leadingIcon, resolvedTint, size = 18.dp)
            Spacer(Modifier.width(8.dp))
        }
        Text(
            text = text,
            color = resolvedTint,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun HyperSearchInput(
    query: String,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    label: String,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    InputField(
        query = query,
        onQueryChange = onQueryChange,
        onSearch = { onSearch() },
        expanded = false,
        onExpandedChange = {},
        label = label,
        color = colors.surfaceContainer,
        leadingIcon = {
            Icon(
                imageVector = MiuixIcons.Basic.Search,
                contentDescription = null,
                tint = colors.onSurfaceVariantSummary,
                modifier = Modifier
                    .padding(start = 14.dp, end = 8.dp)
                    .size(18.dp),
            )
        },
        trailingIcon = if (query.isNotEmpty()) {
            {
                IconButton(
                    onClick = { onQueryChange("") },
                    minHeight = 36.dp,
                    minWidth = 36.dp,
                ) {
                    Icon(
                        imageVector = MiuixIcons.Basic.SearchCleanup,
                        contentDescription = "清除",
                        tint = colors.onSurfaceVariantSummary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        } else {
            null
        },
        modifier = modifier.fillMaxWidth(),
    )
}

@Composable
fun TagPill(
    text: String,
    tint: Color,
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(tint.copy(alpha = 0.14f))
            .padding(horizontal = 8.dp, vertical = 2.dp),
    ) {
        Text(
            text = text,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = tint,
        )
    }
}

@Composable
fun EntryAvatar(
    title: String,
    isOtpOnly: Boolean = false,
    hasPasskey: Boolean = false,
) {
    val palette = listOf(
        Color(0xFF1F6FEB),
        Color(0xFF0EA5E9),
        Color(0xFF10B981),
        Color(0xFF8B5CF6),
        Color(0xFFF59E0B),
        Color(0xFFEC4899),
    )
    val baseColor = when {
        isOtpOnly -> PassColors.Success
        hasPasskey -> PassColors.Purple
        else -> palette[(title.hashCode().and(0x7FFFFFFF)) % palette.size]
    }
    val initial = title.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "K"

    Box(
        modifier = Modifier
            .size(42.dp)
            .clip(AvatarShape)
            .background(baseColor.copy(alpha = 0.15f)),
        contentAlignment = Alignment.Center,
    ) {
        if (isOtpOnly) {
            Glyph(PassIcons.ClockOtp, baseColor, size = 20.dp)
        } else if (hasPasskey) {
            Glyph(PassIcons.KeyPasskey, baseColor, size = 20.dp)
        } else {
            Text(
                text = initial,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                color = baseColor,
            )
        }
    }
}

@Composable
fun VaultEntryCard(
    entry: VaultEntry,
    onClick: () -> Unit,
    onQuickCopy: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    HyperCard(modifier = modifier, onClick = onClick) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            EntryAvatar(
                title = entry.title.ifBlank { entry.subtitle },
                isOtpOnly = entry.isStandaloneOtp,
                hasPasskey = entry.hasPasskey,
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = entry.title.ifBlank { "未命名条目" },
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = entry.subtitle,
                    fontSize = 13.sp,
                    color = colors.onBackgroundVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (entry.hasTotp || entry.hasPasskey) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (entry.hasPasskey) {
                            TagPill("通行密钥", PassColors.Purple)
                        }
                        if (entry.hasTotp) {
                            TagPill(if (entry.isStandaloneOtp) "独立验证码" else "OTP", PassColors.Success)
                        }
                    }
                }
            }

            if (entry.password.isNotBlank() || entry.hasTotp) {
                IconButton(
                    onClick = onQuickCopy,
                    backgroundColor = colors.surfaceVariant,
                    cornerRadius = 18.dp,
                    minHeight = 36.dp,
                    minWidth = 36.dp,
                ) {
                    Glyph(PassIcons.Copy, colors.onSurface, size = 16.dp)
                }
            }
        }
    }
}

@Composable
fun TotpCard(
    entry: VaultEntry,
    totpCode: TotpCode,
    onCopy: () -> Unit,
    onClick: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val urgent = totpCode.remainingSeconds <= 5
    val barColor = if (urgent) PassColors.Danger else colors.primary

    HyperCard(onClick = onCopy) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clickable(onClick = onClick),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = entry.title.ifBlank { entry.totp?.issuer ?: "验证码" },
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val account = entry.username.ifBlank { entry.totp?.label.orEmpty() }
                    if (account.isNotBlank()) {
                        Text(
                            text = account,
                            fontSize = 12.5.sp,
                            color = colors.onBackgroundVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                TagPill("${totpCode.remainingSeconds}s", barColor)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = totpCode.formattedCode,
                    fontSize = 30.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 2.sp,
                    color = if (urgent) PassColors.Danger else colors.onSurface,
                )
                IconButton(
                    onClick = onCopy,
                    backgroundColor = colors.surfaceVariant,
                    cornerRadius = 18.dp,
                    minHeight = 36.dp,
                    minWidth = 36.dp,
                ) {
                    Glyph(PassIcons.Copy, colors.onSurface, size = 16.dp)
                }
            }

            LinearProgressIndicator(
                progress = { totpCode.progress.coerceIn(0.02f, 1f) },
                height = 5.dp,
                colors = ProgressIndicatorDefaults.progressIndicatorColors(
                    foregroundColor = barColor,
                    backgroundColor = colors.surfaceVariant,
                ),
            )
        }
    }
}

@Composable
fun EmptyStateCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val colors = MiuixTheme.colorScheme
    HyperCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(54.dp)
                    .clip(CircleShape)
                    .background(colors.primary.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center,
            ) {
                Glyph(icon, colors.primary, size = 26.dp)
            }
            Text(
                text = title,
                fontSize = 16.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.onSurface,
                textAlign = TextAlign.Center,
            )
            Text(
                text = subtitle,
                fontSize = 13.5.sp,
                color = colors.onBackgroundVariant,
                textAlign = TextAlign.Center,
            )
            if (actionLabel != null && onAction != null) {
                Spacer(Modifier.height(4.dp))
                HyperPrimaryButton(text = actionLabel, onClick = onAction)
            }
        }
    }
}
