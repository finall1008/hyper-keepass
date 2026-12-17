package dev.finall.hyperkeepass.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aritxonly.teak.common.chrome.TeakContinuousCornerShape
import dev.finall.hyperkeepass.ui.PassColors
import dev.finall.hyperkeepass.ui.PassIcons
import dev.finall.hyperkeepass.vault.TotpCode
import dev.finall.hyperkeepass.vault.VaultEntry
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

val CardShape: Shape = TeakContinuousCornerShape(22.dp)
val PillShape: Shape = TeakContinuousCornerShape(10.dp)
val ButtonShape: Shape = TeakContinuousCornerShape(16.dp)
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
fun Modifier.pressScale(interaction: MutableInteractionSource, pressed: Float = 0.97f): Modifier {
    val isPressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) pressed else 1f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 550f),
        label = "press_scale",
    )
    return graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

@Composable
fun HyperCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val isDark = colors.background.luminance() < 0.5f
    val borderColor = if (isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.05f)
    val interaction = remember { MutableInteractionSource() }

    val base = modifier
        .fillMaxWidth()
        .padding(horizontal = 16.dp)
        .let { if (onClick != null) it.pressScale(interaction) else it }
        .clip(CardShape)
        .background(colors.surfaceContainer)
        .border(0.5.dp, borderColor, CardShape)
        .let {
            if (onClick != null) {
                it.clickable(interactionSource = interaction, indication = null, onClick = onClick)
            } else {
                it
            }
        }
        .padding(16.dp)

    Box(modifier = base) {
        content()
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
            .padding(horizontal = 24.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = text,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Medium,
            color = colors.onBackgroundVariant,
        )
        if (!trailing.isNullOrBlank()) {
            Text(
                text = trailing,
                fontSize = 12.sp,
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
    contentColor: Color = Color.White,
    leadingIcon: ImageVector? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    val alpha = if (enabled) 1f else 0.45f
    Row(
        modifier = modifier
            .pressScale(interaction, pressed = 0.96f)
            .clip(ButtonShape)
            .background(containerColor.copy(alpha = alpha))
            .clickable(
                enabled = enabled,
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 18.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leadingIcon != null) {
            Glyph(leadingIcon, contentColor, size = 18.dp)
            Spacer(Modifier.width(8.dp))
        }
        Text(
            text = text,
            color = contentColor,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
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
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier = modifier
            .pressScale(interaction, pressed = 0.96f)
            .clip(ButtonShape)
            .background(colors.surfaceVariant)
            .clickable(
                enabled = enabled,
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 16.dp, vertical = 13.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leadingIcon != null) {
            Glyph(leadingIcon, tint, size = 18.dp)
            Spacer(Modifier.width(8.dp))
        }
        Text(
            text = text,
            color = tint,
            fontSize = 14.5.sp,
            fontWeight = FontWeight.Medium,
        )
    }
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
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(colors.surfaceVariant)
                        .clickable(onClick = onQuickCopy),
                    contentAlignment = Alignment.Center,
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
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(barColor.copy(alpha = 0.14f))
                        .padding(horizontal = 9.dp, vertical = 3.dp),
                ) {
                    Text(
                        text = "${totpCode.remainingSeconds}s",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = barColor,
                    )
                }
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

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(RoundedCornerShape(50))
                    .background(colors.surfaceVariant),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(totpCode.progress.coerceIn(0.02f, 1f))
                        .height(4.dp)
                        .clip(RoundedCornerShape(50))
                        .background(barColor),
                )
            }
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
            )
            Text(
                text = subtitle,
                fontSize = 13.5.sp,
                color = colors.onBackgroundVariant,
            )
            if (actionLabel != null && onAction != null) {
                Spacer(Modifier.height(4.dp))
                HyperPrimaryButton(text = actionLabel, onClick = onAction)
            }
        }
    }
}
