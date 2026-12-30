package dev.finall.hyperkeepass.ui

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.autofill.AutofillManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import com.aritxonly.teak.common.material.LocalTeakBackdrop
import com.aritxonly.teak.common.material.TeakGlassIconButton
import com.aritxonly.teak.common.navigation.TeakFloatingTabBar
import com.aritxonly.teak.common.navigation.TeakFloatingTabBarDefaults
import com.aritxonly.teak.common.navigation.TeakFloatingTabItem
import com.aritxonly.teak.common.navigation.TeakFloatingTabLayout
import dev.finall.hyperkeepass.HyperKeePassApp
import dev.finall.hyperkeepass.ui.components.Glyph
import dev.finall.hyperkeepass.ui.screens.EntryDetailScreen
import dev.finall.hyperkeepass.ui.screens.EntryEditorScreen
import dev.finall.hyperkeepass.ui.screens.GeneratorScreen
import dev.finall.hyperkeepass.ui.screens.OtpScreen
import dev.finall.hyperkeepass.ui.screens.SearchScreen
import dev.finall.hyperkeepass.ui.screens.SettingsScreen
import dev.finall.hyperkeepass.ui.screens.UnlockScreen
import dev.finall.hyperkeepass.ui.screens.VaultScreen
import dev.finall.hyperkeepass.vault.QuickUnlockMethod
import dev.finall.hyperkeepass.vault.VaultState
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.util.UUID

private enum class RootTab(val key: String, val label: String) {
    VAULT("vault", "密码库"),
    OTP("otp", "验证码"),
    GENERATOR("generator", "生成器"),
}

private sealed interface SubRoute {
    data class Detail(val entryId: UUID) : SubRoute
    data class Editor(
        val entryId: UUID? = null,
        val defaultOtpOnly: Boolean = false,
        val prefillOtpUri: String? = null,
    ) : SubRoute
    data object Search : SubRoute
    data object Settings : SubRoute
}

class MainActivity : FragmentActivity() {

    private var pendingCreatePassword: String? = null
    private val pendingOtpUriState = mutableStateOf<String?>(null)
    private val editorScannedOtpState = mutableStateOf<String?>(null)
    private var scanTargetIsEditor = false
    private val biometricRevState = mutableStateOf(0)
    private var lastQuickUnlockMethod: QuickUnlockMethod? = null
    private val autofillEnabledState = mutableStateOf(false)

    private val qrScanLauncher = registerForActivityResult(
        com.journeyapps.barcodescanner.ScanContract(),
    ) { result ->
        val scanned = result.contents?.trim()
        if (!scanned.isNullOrBlank()) {
            if (scanTargetIsEditor) {
                editorScannedOtpState.value = scanned
            } else {
                pendingOtpUriState.value = scanned
            }
        }
    }

    private fun launchQrScanner(forEditor: Boolean) {
        scanTargetIsEditor = forEditor
        val options = com.journeyapps.barcodescanner.ScanOptions().apply {
            setCaptureActivity(PortraitCaptureActivity::class.java)
            setDesiredBarcodeFormats(com.journeyapps.barcodescanner.ScanOptions.QR_CODE)
            setPrompt("对准 2FA / OTP 二维码")
            setBeepEnabled(false)
            setOrientationLocked(true)
        }
        qrScanLauncher.launch(options)
    }

    private val openDocLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri != null) {
            val app = HyperKeePassApp.from(this)
            app.vaultRepository.takePersistablePermission(uri)
            val name = app.vaultRepository.queryDisplayName(uri)
            app.settings.saveLastDatabase(uri.toString(), name)
            app.vaultRepository.lock()
            biometricRevState.value++
        }
    }

    private val createDocLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream"),
    ) { uri: Uri? ->
        val pwd = pendingCreatePassword
        pendingCreatePassword = null
        if (uri != null && !pwd.isNullOrEmpty()) {
            val app = HyperKeePassApp.from(this)
            kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main).launch {
                val res = app.vaultRepository.createNewDatabase(uri, pwd)
                if (res.isSuccess) {
                    Toast.makeText(this@MainActivity, "新密码库创建成功", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(
                        this@MainActivity,
                        "创建失败：${res.exceptionOrNull()?.message}",
                        Toast.LENGTH_LONG,
                    ).show()
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        extractOtpIntent(intent)

        val app = HyperKeePassApp.from(this)
        refreshAutofillStatus()

        setContent {
            val prefs by app.settings.state.collectAsState()
            val vaultState by app.vaultRepository.state.collectAsState()
            val isRefreshing by app.vaultRepository.isRefreshing.collectAsState()
            val oneDriveState by app.oneDriveClient.account.collectAsState()
            val bioRev by biometricRevState
            val isAutofillEnabled by autofillEnabledState
            val pendingOtpUri by pendingOtpUriState
            val editorScannedOtp by editorScannedOtpState
            val scope = rememberCoroutineScope()

            var isUnlocking by remember { mutableStateOf(false) }
            var unlockError by remember { mutableStateOf<String?>(null) }
            var oneDriveDeviceCode by remember { mutableStateOf<String?>(null) }

            fun connectOneDriveDirect() {
                if (oneDriveState.isConnected) {
                    val odUri = dev.finall.hyperkeepass.vault.OneDriveSyncClient.makeUriString()
                    app.settings.saveLastDatabase(odUri, "OneDrive · passwords.kdbx")
                    app.vaultRepository.lock()
                    biometricRevState.value++
                    Toast.makeText(this@MainActivity, "已切换到 OneDrive 原生直连同步", Toast.LENGTH_SHORT).show()
                    return
                }
                scope.launch {
                    val started = app.oneDriveClient.startDeviceAuth()
                    if (started.isFailure) {
                        Toast.makeText(
                            this@MainActivity,
                            started.exceptionOrNull()?.message ?: "连接 OneDrive 失败",
                            Toast.LENGTH_LONG,
                        ).show()
                        return@launch
                    }
                    val challenge = started.getOrThrow()
                    oneDriveDeviceCode = challenge.userCode
                    dev.finall.hyperkeepass.vault.ClipboardHelper.copySensitive(
                        this@MainActivity,
                        "OneDrive 授权码",
                        challenge.userCode,
                        clearAfterSeconds = 0,
                        isSensitive = false,
                    )
                    Toast.makeText(
                        this@MainActivity,
                        "授权码 ${challenge.userCode} 已复制，请在浏览器粘贴登录",
                        Toast.LENGTH_LONG,
                    ).show()
                    runCatching {
                        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(challenge.verificationUri)))
                    }
                    val polled = app.oneDriveClient.pollForToken(challenge)
                    oneDriveDeviceCode = null
                    if (polled.isSuccess) {
                        val odUri = dev.finall.hyperkeepass.vault.OneDriveSyncClient.makeUriString()
                        app.settings.saveLastDatabase(odUri, "OneDrive · passwords.kdbx")
                        app.vaultRepository.lock()
                        biometricRevState.value++
                        Toast.makeText(this@MainActivity, "OneDrive 直连同步已就绪，请解锁密码库", Toast.LENGTH_LONG).show()
                    } else {
                        Toast.makeText(
                            this@MainActivity,
                            polled.exceptionOrNull()?.message ?: "OneDrive 授权未完成",
                            Toast.LENGTH_LONG,
                        ).show()
                    }
                }
            }

            val boundUnlockMethod = remember(prefs.lastDatabaseUri, bioRev) {
                app.biometricStore.boundMethod(prefs.lastDatabaseUri)
            }
            val availableUnlockMethod = remember(bioRev) {
                app.biometricStore.availableMethod()
            }

            HyperKeePassTheme(themeMode = prefs.themeMode) {
                when (val vs = vaultState) {
                    VaultState.Locked -> {
                        UnlockScreen(
                            databaseName = prefs.lastDatabaseName,
                            databaseUri = prefs.lastDatabaseUri,
                            boundUnlockMethod = boundUnlockMethod,
                            availableUnlockMethod = availableUnlockMethod,
                            isUnlocking = isUnlocking,
                            errorMessage = unlockError,
                            oneDriveEmail = oneDriveState.accountEmail,
                            oneDriveDeviceCode = oneDriveDeviceCode,
                            onConnectOneDrive = { connectOneDriveDirect() },
                            onPickDatabase = {
                                openDocLauncher.launch(arrayOf("*/*"))
                            },
                            onCreateDatabase = { newPwd ->
                                pendingCreatePassword = newPwd
                                createDocLauncher.launch("passwords.kdbx")
                            },
                            onUnlockWithPassword = { pwd, bindBio ->
                                val uriStr = prefs.lastDatabaseUri
                                if (uriStr.isBlank()) return@UnlockScreen
                                isUnlocking = true
                                unlockError = null
                                scope.launch {
                                    val res = app.vaultRepository.openDatabase(Uri.parse(uriStr), pwd)
                                    isUnlocking = false
                                    if (res.isSuccess) {
                                        if (bindBio && availableUnlockMethod.isAvailable) {
                                            app.biometricStore.enrollBiometric(
                                                activity = this@MainActivity,
                                                databaseUri = uriStr,
                                                masterPassword = pwd,
                                                onSuccess = { enrolledMethod ->
                                                    biometricRevState.value++
                                                    Toast.makeText(
                                                        this@MainActivity,
                                                        "${enrolledMethod.displayName}解锁已绑定",
                                                        Toast.LENGTH_SHORT,
                                                    ).show()
                                                },
                                                onError = { msg ->
                                                    Toast.makeText(this@MainActivity, msg, Toast.LENGTH_SHORT).show()
                                                },
                                            )
                                        }
                                    } else {
                                        unlockError = "解密失败：请检查主密码或文件是否完整（${res.exceptionOrNull()?.message ?: ""}）"
                                    }
                                }
                            },
                            onUnlockWithBiometric = {
                                val uriStr = prefs.lastDatabaseUri
                                if (uriStr.isBlank()) return@UnlockScreen
                                val activeMethod = app.biometricStore.boundMethod(uriStr)
                                unlockError = null
                                app.biometricStore.decryptPassword(
                                    activity = this@MainActivity,
                                    databaseUri = uriStr,
                                    onSuccess = { decryptedPwd ->
                                        isUnlocking = true
                                        scope.launch {
                                            val res = app.vaultRepository.openDatabase(Uri.parse(uriStr), decryptedPwd)
                                            isUnlocking = false
                                            if (res.isFailure) {
                                                unlockError = "${activeMethod.displayName}解密后打开失败，请用主密码解锁"
                                            }
                                        }
                                    },
                                    onError = { msg ->
                                        unlockError = msg
                                        biometricRevState.value++
                                    },
                                )
                            },
                        )
                    }

                    is VaultState.Unlocked -> {
                        val snapshot = vs.snapshot
                        var activeTab by remember { mutableStateOf(RootTab.VAULT) }
                        val backStack = remember { mutableStateListOf<SubRoute>() }
                        var navForward by remember { mutableStateOf(true) }

                        fun push(route: SubRoute) {
                            navForward = true
                            backStack.add(route)
                        }

                        fun pop() {
                            if (backStack.isNotEmpty()) {
                                navForward = false
                                backStack.removeAt(backStack.lastIndex)
                            } else if (activeTab != RootTab.VAULT) {
                                activeTab = RootTab.VAULT
                            }
                        }

                        LaunchedEffect(pendingOtpUri) {
                            val uri = pendingOtpUri
                            if (!uri.isNullOrBlank()) {
                                pendingOtpUriState.value = null
                                push(SubRoute.Editor(defaultOtpOnly = true, prefillOtpUri = uri))
                            }
                        }

                        BackHandler(enabled = backStack.isNotEmpty() || activeTab != RootTab.VAULT) {
                            pop()
                        }

                        val bg = MiuixTheme.colorScheme.background
                        val shellBackdrop = rememberLayerBackdrop {
                            drawRect(bg)
                            drawContent()
                        }

                        Box(modifier = Modifier.fillMaxSize().background(bg)) {
                            Box(modifier = Modifier.fillMaxSize().layerBackdrop(shellBackdrop)) {
                                val currentTarget: Any = backStack.lastOrNull() ?: activeTab
                                AnimatedContent(
                                    targetState = currentTarget,
                                    transitionSpec = {
                                        if (targetState is RootTab && initialState is RootTab) {
                                            fadeIn(tween(180)) togetherWith fadeOut(tween(140))
                                        } else if (navForward) {
                                            (slideInHorizontally(tween(300)) { it } + fadeIn(tween(200))) togetherWith
                                                (slideOutHorizontally(tween(300)) { -it / 4 } + fadeOut(tween(240)))
                                        } else {
                                            (slideInHorizontally(tween(300)) { -it / 4 } + fadeIn(tween(220))) togetherWith
                                                (slideOutHorizontally(tween(300)) { it } + fadeOut(tween(180)))
                                        }
                                    },
                                    label = "hyperpass_nav",
                                ) { target ->
                                    when (target) {
                                        RootTab.VAULT -> VaultScreen(
                                            snapshot = snapshot,
                                            clipboardClearSeconds = prefs.clipboardClearSeconds,
                                            isRefreshing = isRefreshing,
                                            onRefresh = {
                                                scope.launch {
                                                    val changed = app.vaultRepository.refreshFromCloudIfChanged(manual = true)
                                                    Toast.makeText(
                                                        this@MainActivity,
                                                        if (changed) "已同步最新密码库" else "已是最新版本",
                                                        Toast.LENGTH_SHORT,
                                                    ).show()
                                                }
                                            },
                                            onOpenEntry = { push(SubRoute.Detail(it.id)) },
                                            onAddEntry = { push(SubRoute.Editor(defaultOtpOnly = false)) },
                                            onOpenSettings = { push(SubRoute.Settings) },
                                            onLock = { app.vaultRepository.lock() },
                                        )

                                        RootTab.OTP -> OtpScreen(
                                            entries = snapshot.entries,
                                            clipboardClearSeconds = prefs.clipboardClearSeconds,
                                            isRefreshing = isRefreshing,
                                            onRefresh = {
                                                scope.launch {
                                                    val changed = app.vaultRepository.refreshFromCloudIfChanged(manual = true)
                                                    Toast.makeText(
                                                        this@MainActivity,
                                                        if (changed) "已同步最新验证码" else "已是最新版本",
                                                        Toast.LENGTH_SHORT,
                                                    ).show()
                                                }
                                            },
                                            onScanOtp = { launchQrScanner(forEditor = false) },
                                            onAddOtpOnly = { push(SubRoute.Editor(defaultOtpOnly = true)) },
                                            onOpenEntry = { push(SubRoute.Detail(it.id)) },
                                            onOpenSettings = { push(SubRoute.Settings) },
                                        )

                                        RootTab.GENERATOR -> GeneratorScreen(
                                            clipboardClearSeconds = prefs.clipboardClearSeconds,
                                            onOpenSettings = { push(SubRoute.Settings) },
                                            onLock = { app.vaultRepository.lock() },
                                        )

                                        is SubRoute.Detail -> {
                                            val entry = snapshot.entries.firstOrNull { it.id == target.entryId }
                                            if (entry != null) {
                                                EntryDetailScreen(
                                                    entry = entry,
                                                    clipboardClearSeconds = prefs.clipboardClearSeconds,
                                                    onBack = { pop() },
                                                    onEdit = { push(SubRoute.Editor(entryId = entry.id)) },
                                                    onDelete = {
                                                        val id = entry.id
                                                        pop()
                                                        scope.launch {
                                                            val res = app.vaultRepository.deleteEntry(id)
                                                            if (res.isSuccess) {
                                                                Toast.makeText(this@MainActivity, "已删除条目", Toast.LENGTH_SHORT).show()
                                                            }
                                                        }
                                                    },
                                                )
                                            } else {
                                                LaunchedEffect(Unit) { pop() }
                                            }
                                        }

                                        is SubRoute.Editor -> {
                                            val existing = target.entryId?.let { id ->
                                                snapshot.entries.firstOrNull { it.id == id }
                                            }
                                            EntryEditorScreen(
                                                existing = existing,
                                                groups = snapshot.groups,
                                                defaultOtpOnly = target.defaultOtpOnly,
                                                prefillOtpUri = target.prefillOtpUri,
                                                scannedOtpResult = editorScannedOtp,
                                                onConsumeScannedOtp = { editorScannedOtpState.value = null },
                                                onScanOtp = { launchQrScanner(forEditor = true) },
                                                onBack = { pop() },
                                                onSave = { draft ->
                                                    scope.launch {
                                                        val res = app.vaultRepository.saveEntry(draft)
                                                        if (res.isSuccess) {
                                                            Toast.makeText(this@MainActivity, "已加密保存到密码库", Toast.LENGTH_SHORT).show()
                                                            pop()
                                                        } else {
                                                            Toast.makeText(
                                                                this@MainActivity,
                                                                "保存失败：${res.exceptionOrNull()?.message}",
                                                                Toast.LENGTH_LONG,
                                                            ).show()
                                                        }
                                                    }
                                                },
                                            )
                                        }

                                        SubRoute.Search -> SearchScreen(
                                            entries = snapshot.entries,
                                            clipboardClearSeconds = prefs.clipboardClearSeconds,
                                            onBack = { pop() },
                                            onOpenEntry = { push(SubRoute.Detail(it.id)) },
                                        )

                                        SubRoute.Settings -> SettingsScreen(
                                            prefs = prefs,
                                            databaseName = snapshot.databaseName,
                                            oneDriveEmail = oneDriveState.accountEmail,
                                            oneDriveConnected = oneDriveState.isConnected,
                                            oneDriveDeviceCode = oneDriveDeviceCode,
                                            availableUnlockMethod = availableUnlockMethod,
                                            boundUnlockMethod = boundUnlockMethod,
                                            isAutofillEnabled = isAutofillEnabled,
                                            onBack = { pop() },
                                            onConnectOneDrive = { connectOneDriveDirect() },
                                            onToggleBiometric = { enable ->
                                                val uriStr = prefs.lastDatabaseUri
                                                if (!enable) {
                                                    val previous = app.biometricStore.boundMethod(uriStr)
                                                    app.biometricStore.clearCredential(uriStr)
                                                    biometricRevState.value++
                                                    Toast.makeText(
                                                        this@MainActivity,
                                                        "已关闭${previous.displayName}解锁",
                                                        Toast.LENGTH_SHORT,
                                                    ).show()
                                                } else {
                                                    val master = app.vaultRepository.currentMasterPassword
                                                    if (master.isNullOrEmpty()) {
                                                        Toast.makeText(this@MainActivity, "请重新输入主密码后开启", Toast.LENGTH_SHORT).show()
                                                    } else {
                                                        app.biometricStore.enrollBiometric(
                                                            activity = this@MainActivity,
                                                            databaseUri = uriStr,
                                                            masterPassword = master,
                                                            onSuccess = { enrolledMethod ->
                                                                biometricRevState.value++
                                                                Toast.makeText(
                                                                    this@MainActivity,
                                                                    "${enrolledMethod.displayName}解锁绑定成功",
                                                                    Toast.LENGTH_SHORT,
                                                                ).show()
                                                            },
                                                            onError = { msg ->
                                                                Toast.makeText(this@MainActivity, msg, Toast.LENGTH_SHORT).show()
                                                            },
                                                        )
                                                    }
                                                }
                                            },
                                            onReloadDatabase = {
                                                scope.launch {
                                                    val res = app.vaultRepository.reloadDatabase()
                                                    Toast.makeText(
                                                        this@MainActivity,
                                                        if (res.isSuccess) "已同步最新密码库" else "重新加载失败：${res.exceptionOrNull()?.message}",
                                                        Toast.LENGTH_SHORT,
                                                    ).show()
                                                }
                                            },
                                            onSwitchDatabase = {
                                                openDocLauncher.launch(arrayOf("*/*"))
                                            },
                                            onOpenAutofillSettings = { openAutofillSettings() },
                                            onOpenCredentialSettings = { openCredentialSettings() },
                                            onUpdateAutoLockMinutes = { app.settings.setAutoLockMinutes(it) },
                                            onUpdateClipboardSeconds = { app.settings.setClipboardClearSeconds(it) },
                                            onToggleAutoCopyTotp = { app.settings.setAutoCopyTotpOnFill(it) },
                                            onUpdateThemeMode = { app.settings.setThemeMode(it) },
                                        )
                                    }
                                }
                            }

                            CompositionLocalProvider(LocalTeakBackdrop provides shellBackdrop) {
                                FloatingBottomDock(
                                    visible = backStack.isEmpty(),
                                    activeTab = activeTab,
                                    onSelectTab = { activeTab = it },
                                    onOpenSearch = { push(SubRoute.Search) },
                                    modifier = Modifier.align(Alignment.BottomCenter),
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        val app = HyperKeePassApp.from(this)
        val locked = app.vaultRepository.checkAutoLockIfExpired()
        app.vaultRepository.touchActivity()
        refreshAutofillStatus()
        val currentMethod = app.biometricStore.availableMethod()
        if (lastQuickUnlockMethod != null && lastQuickUnlockMethod != currentMethod) {
            biometricRevState.value++
        }
        lastQuickUnlockMethod = currentMethod
        if (!locked && app.vaultRepository.isUnlocked) {
            kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main).launch {
                app.vaultRepository.refreshFromCloudIfChanged(manual = false)
            }
        }
    }

    override fun onUserInteraction() {
        super.onUserInteraction()
        HyperKeePassApp.from(this).vaultRepository.touchActivity()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        extractOtpIntent(intent)
    }

    private fun extractOtpIntent(intent: Intent?) {
        val data = intent?.dataString
        if (!data.isNullOrBlank() && data.startsWith("otpauth://", ignoreCase = true)) {
            pendingOtpUriState.value = data
        }
    }

    private fun refreshAutofillStatus() {
        val afm = getSystemService(AutofillManager::class.java)
        autofillEnabledState.value = afm?.hasEnabledAutofillServices() == true
    }

    private fun openAutofillSettings() {
        runCatching {
            startActivity(
                Intent(Settings.ACTION_REQUEST_SET_AUTOFILL_SERVICE).apply {
                    data = Uri.parse("package:$packageName")
                },
            )
        }.onFailure {
            startActivity(Intent(Settings.ACTION_SETTINGS))
        }
    }

    private fun openCredentialSettings() {
        runCatching {
            startActivity(
                Intent("android.settings.CREDENTIAL_PROVIDER").apply {
                    data = Uri.parse("package:$packageName")
                },
            )
        }.onFailure {
            openAutofillSettings()
        }
    }
}

@Composable
private fun FloatingBottomDock(
    visible: Boolean,
    activeTab: RootTab,
    onSelectTab: (RootTab) -> Unit,
    onOpenSearch: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    val vaultIcon = rememberVectorPainter(PassIcons.ShieldKey)
    val otpIcon = rememberVectorPainter(PassIcons.ClockOtp)
    val genIcon = rememberVectorPainter(PassIcons.SparklesGen)

    val items = remember(vaultIcon, otpIcon, genIcon) {
        listOf(
            TeakFloatingTabItem(
                key = RootTab.VAULT.key,
                label = RootTab.VAULT.label,
                selectedIcon = vaultIcon,
                unselectedIcon = vaultIcon,
            ),
            TeakFloatingTabItem(
                key = RootTab.OTP.key,
                label = RootTab.OTP.label,
                selectedIcon = otpIcon,
                unselectedIcon = otpIcon,
            ),
            TeakFloatingTabItem(
                key = RootTab.GENERATOR.key,
                label = RootTab.GENERATOR.label,
                selectedIcon = genIcon,
                unselectedIcon = genIcon,
            ),
        )
    }

    val height = TeakFloatingTabBarDefaults.CurrentHeight
    val gap = TeakFloatingTabBarDefaults.DetachedSpacing

    AnimatedVisibility(
        visible = visible,
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 10.dp),
        enter = slideInVertically { it * 2 } + fadeIn(),
        exit = slideOutVertically { it * 2 } + fadeOut(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TeakFloatingTabBar(
                items = items,
                selectedKey = activeTab.key,
                onItemSelected = { item ->
                    RootTab.entries.firstOrNull { it.key == item.key }?.let(onSelectTab)
                },
                modifier = Modifier.weight(1f, fill = false),
                layout = TeakFloatingTabLayout.Stacked,
                selectedContentColor = PassColors.AccentLight,
            )

            Spacer(Modifier.width(gap))

            TeakGlassIconButton(
                onClick = onOpenSearch,
                size = height,
            ) {
                Glyph(
                    icon = PassIcons.Search,
                    tint = colors.onSurface,
                    size = TeakFloatingTabBarDefaults.DetachedIconSize,
                )
            }
        }
    }
}
