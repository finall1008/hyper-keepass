package dev.finall.hyperkeepass.ui.screens

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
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
import dev.finall.hyperkeepass.ui.components.EmptyStateCard
import dev.finall.hyperkeepass.ui.components.Glyph
import dev.finall.hyperkeepass.ui.components.HyperCard
import dev.finall.hyperkeepass.ui.components.SectionHeader
import dev.finall.hyperkeepass.ui.components.VaultEntryCard
import dev.finall.hyperkeepass.vault.ClipboardHelper
import dev.finall.hyperkeepass.vault.TotpEngine
import dev.finall.hyperkeepass.vault.VaultEntry
import dev.finall.hyperkeepass.vault.VaultSnapshot
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.util.UUID

private enum class QuickFilter(val label: String) {
    ALL("全部"),
    PASSKEYS("通行密钥"),
    OTP("验证码"),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VaultScreen(
    snapshot: VaultSnapshot,
    clipboardClearSeconds: Int,
    isRefreshing: Boolean = false,
    onRefresh: () -> Unit = {},
    onOpenEntry: (VaultEntry) -> Unit,
    onAddEntry: () -> Unit,
    onOpenSettings: () -> Unit,
    onLock: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val context = LocalContext.current
    val pageState = rememberTeakPageScrollState()
    val listState = rememberLazyListState()

    var selectedFilter by remember { mutableStateOf(QuickFilter.ALL) }
    var selectedGroupId by remember { mutableStateOf<UUID?>(null) }

    val visibleEntries = remember(snapshot.entries, selectedFilter, selectedGroupId) {
        snapshot.entries.filter { entry ->
            val groupMatch = selectedGroupId == null || entry.groupId == selectedGroupId
            val filterMatch = when (selectedFilter) {
                QuickFilter.ALL -> true
                QuickFilter.PASSKEYS -> entry.hasPasskey
                QuickFilter.OTP -> entry.hasTotp
            }
            groupMatch && filterMatch
        }
    }

    val passkeyCount = remember(snapshot.entries) { snapshot.entries.count { it.hasPasskey } }
    val otpCount = remember(snapshot.entries) { snapshot.entries.count { it.hasTotp } }
    val subtitle = buildString {
        append(snapshot.databaseName)
        append(" · ${snapshot.entries.size} 项")
        if (passkeyCount > 0) append(" · $passkeyCount 通行密钥")
        if (otpCount > 0) append(" · $otpCount OTP")
        if (isRefreshing) append(" · 同步中...")
    }

    TeakPageScaffold(
        title = "密码库",
        onBack = {},
        showBackButton = false,
        pageState = pageState,
        topBarActions = {
            TeakTopGlassButton(onClick = onAddEntry) {
                Glyph(PassIcons.Plus, colors.onSurface, size = 21.dp)
            }
            TeakTopGlassButton(onClick = onLock) {
                Glyph(PassIcons.Lock, colors.onSurface, size = 20.dp)
            }
            TeakTopGlassButton(onClick = onOpenSettings) {
                Glyph(PassIcons.Settings, colors.onSurface, size = 20.dp)
            }
        },
    ) {
        TrackTeakPageScroll(listState, pageState)
        PullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = onRefresh,
            modifier = Modifier.fillMaxSize(),
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(11.dp),
                contentPadding = PaddingValues(
                    top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() +
                        TeakChromeDefaults.ContentTopPadding,
                    bottom = 148.dp,
                ),
            ) {
            item(key = "title") {
                TeakLargeTitle(
                    title = "密码库",
                    subtitle = subtitle,
                    pageState = pageState,
                    modifier = Modifier.padding(horizontal = TeakChromeDefaults.ContentHorizontalPadding),
                )
            }

            if (!snapshot.syncWarning.isNullOrBlank()) {
                item(key = "sync_warn") {
                    HyperCard {
                        Text(
                            text = snapshot.syncWarning,
                            fontSize = 13.sp,
                            color = PassColors.Warning,
                        )
                    }
                }
            }

            item(key = "filters") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    QuickFilter.entries.forEach { f ->
                        val active = selectedFilter == f && selectedGroupId == null
                        FilterPill(
                            text = f.label,
                            selected = active,
                            onClick = {
                                selectedFilter = f
                                selectedGroupId = null
                            },
                        )
                    }
                    snapshot.groups
                        .filter { it.id != snapshot.rootGroupId && it.entryCount > 0 }
                        .forEach { grp ->
                            val active = selectedGroupId == grp.id
                            FilterPill(
                                text = "${grp.name} (${grp.entryCount})",
                                selected = active,
                                onClick = {
                                    selectedFilter = QuickFilter.ALL
                                    selectedGroupId = if (active) null else grp.id
                                },
                            )
                        }
                }
            }

            if (visibleEntries.isEmpty()) {
                item(key = "empty") {
                    EmptyStateCard(
                        icon = PassIcons.ShieldKey,
                        title = "暂无条目",
                        subtitle = "点击右上角 + 添加账号密码或纯 OTP 验证码，或通过浏览器/系统自动填充创建通行密钥。",
                        actionLabel = "新建条目",
                        onAction = onAddEntry,
                    )
                }
            } else {
                item(key = "sec_hdr") {
                    SectionHeader(
                        text = if (selectedGroupId != null) {
                            snapshot.groups.firstOrNull { it.id == selectedGroupId }?.name ?: "分组"
                        } else {
                            selectedFilter.label
                        },
                        trailing = "${visibleEntries.size} 项",
                    )
                }
                items(visibleEntries, key = { it.id }) { entry ->
                    VaultEntryCard(
                        entry = entry,
                        onClick = { onOpenEntry(entry) },
                        onQuickCopy = {
                            if (entry.password.isNotBlank()) {
                                ClipboardHelper.copySensitive(context, entry.title, entry.password, clipboardClearSeconds)
                                Toast.makeText(context, "已复制 ${entry.title} 的密码", Toast.LENGTH_SHORT).show()
                            } else if (entry.totp != null) {
                                val code = TotpEngine.generate(entry.totp)
                                ClipboardHelper.copySensitive(context, entry.title, code.code, clipboardClearSeconds)
                                Toast.makeText(context, "已复制验证码 ${code.formattedCode}", Toast.LENGTH_SHORT).show()
                            }
                        },
                    )
                }
            }
            }
        }
    }
}

@Composable
private fun FilterPill(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) colors.primary else colors.surfaceContainer)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) colors.onPrimary else colors.onSurface,
        )
    }
}

@Composable
fun SearchScreen(
    entries: List<VaultEntry>,
    clipboardClearSeconds: Int,
    onBack: () -> Unit,
    onOpenEntry: (VaultEntry) -> Unit,
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val colors = MiuixTheme.colorScheme
    val pageState = rememberTeakPageScrollState()
    val listState = rememberLazyListState()
    val focusRequester = remember { FocusRequester() }
    var query by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    val filtered = remember(entries, query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) entries
        else entries.filter { e ->
            e.title.lowercase().contains(q) ||
                e.username.lowercase().contains(q) ||
                e.url.lowercase().contains(q) ||
                e.notes.lowercase().contains(q) ||
                e.groupName.lowercase().contains(q) ||
                (e.passkey?.relyingParty?.lowercase()?.contains(q) == true)
        }
    }

    TeakPageScaffold(
        title = "搜索",
        onBack = onBack,
        showBackButton = true,
        pageState = pageState,
    ) {
        TrackTeakPageScroll(listState, pageState)
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(11.dp),
            contentPadding = PaddingValues(
                top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() +
                    TeakChromeDefaults.ContentTopPadding,
                bottom = 80.dp,
            ),
        ) {
            item(key = "page_title") {
                TeakLargeTitle(
                    title = "搜索",
                    subtitle = "共匹配 ${filtered.size} 项",
                    pageState = pageState,
                    modifier = Modifier.padding(horizontal = TeakChromeDefaults.ContentHorizontalPadding),
                )
            }

            item(key = "search_bar") {
                Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                    TextField(
                        value = query,
                        onValueChange = { query = it },
                        label = "搜索标题、账号、网址、域名或备注",
                        singleLine = true,
                        trailingIcon = if (query.isNotEmpty()) {
                            {
                                Box(
                                    modifier = Modifier
                                        .padding(end = 10.dp)
                                        .clickable { query = "" },
                                ) {
                                    Glyph(PassIcons.Close, colors.onBackgroundVariant, size = 18.dp)
                                }
                            }
                        } else {
                            null
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(focusRequester),
                    )
                }
            }

            item(key = "count") {
                SectionHeader(text = "搜索结果", trailing = "${filtered.size} 项")
            }

            items(filtered, key = { it.id }) { entry ->
                VaultEntryCard(
                    entry = entry,
                    onClick = { onOpenEntry(entry) },
                    onQuickCopy = {
                        if (entry.password.isNotBlank()) {
                            ClipboardHelper.copySensitive(context, entry.title, entry.password, clipboardClearSeconds)
                            Toast.makeText(context, "已复制密码", Toast.LENGTH_SHORT).show()
                        } else if (entry.totp != null) {
                            val code = TotpEngine.generate(entry.totp)
                            ClipboardHelper.copySensitive(context, entry.title, code.code, clipboardClearSeconds)
                            Toast.makeText(context, "已复制验证码 ${code.formattedCode}", Toast.LENGTH_SHORT).show()
                        }
                    },
                )
            }
        }
    }
}
