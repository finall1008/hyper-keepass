package dev.finall.hyperkeepass.services

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.service.autofill.Dataset
import android.view.autofill.AutofillId
import android.view.autofill.AutofillManager
import android.view.autofill.AutofillValue
import android.widget.RemoteViews
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import com.aritxonly.teak.common.chrome.TeakChromeDefaults
import com.aritxonly.teak.common.chrome.TeakLargeTitle
import com.aritxonly.teak.common.chrome.TeakPageScaffold
import com.aritxonly.teak.common.chrome.TrackTeakPageScroll
import com.aritxonly.teak.common.chrome.rememberTeakPageScrollState
import dev.finall.hyperkeepass.HyperKeePassApp
import dev.finall.hyperkeepass.ui.HyperKeePassTheme
import dev.finall.hyperkeepass.ui.components.HyperSearchInput
import dev.finall.hyperkeepass.ui.components.SectionHeader
import dev.finall.hyperkeepass.ui.components.VaultEntryCard
import dev.finall.hyperkeepass.ui.screens.UnlockScreen
import dev.finall.hyperkeepass.vault.ClipboardHelper
import dev.finall.hyperkeepass.vault.TotpEngine
import dev.finall.hyperkeepass.vault.VaultEntry
import dev.finall.hyperkeepass.vault.VaultState
import kotlinx.coroutines.launch

class AutofillAuthActivity : FragmentActivity() {

    private var usernameId: AutofillId? = null
    private var passwordId: AutofillId? = null
    private var webDomain: String? = null
    private var targetPkg: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        usernameId = getParcelableExtraCompat(EXTRA_USERNAME_ID)
        passwordId = getParcelableExtraCompat(EXTRA_PASSWORD_ID)
        webDomain = intent.getStringExtra(EXTRA_WEB_DOMAIN)
        targetPkg = intent.getStringExtra(EXTRA_PACKAGE_NAME)

        val app = HyperKeePassApp.from(this)

        setContent {
            val prefs by app.settings.state.collectAsState()
            val vaultState by app.vaultRepository.state.collectAsState()
            val scope = rememberCoroutineScope()
            var isUnlocking by remember { mutableStateOf(false) }
            var errorMsg by remember { mutableStateOf<String?>(null) }

            HyperKeePassTheme(themeMode = prefs.themeMode) {
                when (val vs = vaultState) {
                    VaultState.Locked -> {
                        UnlockScreen(
                            databaseName = prefs.lastDatabaseName,
                            databaseUri = prefs.lastDatabaseUri,
                            hasBiometricBound = app.biometricStore.hasBoundCredential(prefs.lastDatabaseUri),
                            biometricAvailable = app.biometricStore.isBiometricAvailable(),
                            isUnlocking = isUnlocking,
                            errorMessage = errorMsg,
                            onPickDatabase = { finishCanceled() },
                            onCreateDatabase = { finishCanceled() },
                            onUnlockWithPassword = { pwd, bindBio ->
                                val uriStr = prefs.lastDatabaseUri
                                if (uriStr.isBlank()) return@UnlockScreen
                                isUnlocking = true
                                errorMsg = null
                                scope.launch {
                                    val res = app.vaultRepository.openDatabase(Uri.parse(uriStr), pwd)
                                    isUnlocking = false
                                    if (res.isSuccess) {
                                        if (bindBio) {
                                            app.biometricStore.enrollBiometric(
                                                activity = this@AutofillAuthActivity,
                                                databaseUri = uriStr,
                                                masterPassword = pwd,
                                                onSuccess = {},
                                                onError = {},
                                            )
                                        }
                                    } else {
                                        errorMsg = "主密码错误或无法打开密码库"
                                    }
                                }
                            },
                            onUnlockWithBiometric = {
                                val uriStr = prefs.lastDatabaseUri
                                if (uriStr.isBlank()) return@UnlockScreen
                                app.biometricStore.decryptPassword(
                                    activity = this@AutofillAuthActivity,
                                    databaseUri = uriStr,
                                    onSuccess = { pwd ->
                                        isUnlocking = true
                                        errorMsg = null
                                        scope.launch {
                                            val res = app.vaultRepository.openDatabase(Uri.parse(uriStr), pwd)
                                            isUnlocking = false
                                            if (res.isFailure) errorMsg = "指纹解锁失败，请用主密码"
                                        }
                                    },
                                    onError = { msg -> errorMsg = msg },
                                )
                            },
                        )
                    }

                    is VaultState.Unlocked -> {
                        var query by remember { mutableStateOf(webDomain?.substringBefore('.') ?: "") }
                        val matched = remember(vs.snapshot.entries, webDomain, targetPkg) {
                            app.vaultRepository.findMatchingEntries(webDomain, targetPkg)
                        }
                        val allFiltered = remember(vs.snapshot.entries, query) {
                            val q = query.trim().lowercase()
                            if (q.isEmpty()) vs.snapshot.entries
                            else vs.snapshot.entries.filter {
                                it.title.lowercase().contains(q) ||
                                    it.username.lowercase().contains(q) ||
                                    it.url.lowercase().contains(q)
                            }
                        }
                        val pageState = rememberTeakPageScrollState()
                        val listState = rememberLazyListState()
                        val focusManager = LocalFocusManager.current

                        TeakPageScaffold(
                            title = "选择要填充的账号",
                            onBack = { finishCanceled() },
                            showBackButton = true,
                            pageState = pageState,
                        ) {
                            TrackTeakPageScroll(listState, pageState)
                            LazyColumn(
                                state = listState,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .imePadding(),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                contentPadding = PaddingValues(
                                    top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() +
                                        TeakChromeDefaults.ContentTopPadding,
                                    bottom = 48.dp,
                                ),
                            ) {
                                item(key = "title") {
                                    TeakLargeTitle(
                                        title = "选择要填充的账号",
                                        subtitle = webDomain ?: targetPkg ?: "浏览密码库",
                                        pageState = pageState,
                                        modifier = Modifier.padding(horizontal = TeakChromeDefaults.ContentHorizontalPadding),
                                    )
                                }
                                item(key = "q") {
                                    Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                                        HyperSearchInput(
                                            query = query,
                                            onQueryChange = { query = it },
                                            onSearch = { focusManager.clearFocus() },
                                            label = "搜索账号",
                                        )
                                    }
                                }
                                if (matched.isNotEmpty() && query.isBlank()) {
                                    item(key = "h_m") { SectionHeader("推荐匹配", "${matched.size} 项") }
                                    items(matched, key = { "m_${it.id}" }) { entry ->
                                        VaultEntryCard(
                                            entry = entry,
                                            onClick = { returnDataset(entry, app) },
                                            onQuickCopy = { returnDataset(entry, app) },
                                        )
                                    }
                                }
                                item(key = "h_a") { SectionHeader("全部条目", "${allFiltered.size} 项") }
                                items(allFiltered, key = { it.id }) { entry ->
                                    VaultEntryCard(
                                        entry = entry,
                                        onClick = { returnDataset(entry, app) },
                                        onQuickCopy = { returnDataset(entry, app) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private fun returnDataset(entry: VaultEntry, app: HyperKeePassApp) {
        if (app.settings.current.autoCopyTotpOnFill && entry.totp != null) {
            val code = TotpEngine.generate(entry.totp)
            ClipboardHelper.copySensitive(this, "OTP ${entry.title}", code.code, app.settings.current.clipboardClearSeconds)
        }
        val rv = RemoteViews(packageName, android.R.layout.simple_list_item_2).apply {
            setTextViewText(android.R.id.text1, entry.title.ifBlank { entry.username })
            setTextViewText(android.R.id.text2, entry.username)
        }
        val builder = Dataset.Builder(rv)
        usernameId?.let { builder.setValue(it, AutofillValue.forText(entry.username)) }
        passwordId?.let { builder.setValue(it, AutofillValue.forText(entry.password)) }

        val reply = Intent().apply {
            putExtra(AutofillManager.EXTRA_AUTHENTICATION_RESULT, builder.build())
        }
        setResult(Activity.RESULT_OK, reply)
        finish()
    }

    private fun finishCanceled() {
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
    }
}
