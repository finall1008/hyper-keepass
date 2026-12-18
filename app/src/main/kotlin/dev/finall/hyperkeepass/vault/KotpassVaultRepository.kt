package dev.finall.hyperkeepass.vault

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import app.keemobile.kotpass.constants.BasicField
import app.keemobile.kotpass.cryptography.EncryptedValue
import app.keemobile.kotpass.database.Credentials
import app.keemobile.kotpass.database.KeePassDatabase
import app.keemobile.kotpass.database.decode
import app.keemobile.kotpass.database.encode
import app.keemobile.kotpass.database.modifiers.modifyEntry
import app.keemobile.kotpass.database.modifiers.modifyGroup
import app.keemobile.kotpass.database.modifiers.modifyParentGroup
import app.keemobile.kotpass.database.modifiers.removeEntry
import app.keemobile.kotpass.models.Entry
import app.keemobile.kotpass.models.EntryFields
import app.keemobile.kotpass.models.EntryValue
import app.keemobile.kotpass.models.Group
import app.keemobile.kotpass.models.Meta
import app.keemobile.kotpass.models.TimeData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.Instant
import java.util.UUID

sealed interface VaultState {
    data object Locked : VaultState
    data class Unlocked(val snapshot: VaultSnapshot) : VaultState
}

class KotpassVaultRepository(
    private val context: Context,
    private val settings: AppSettings,
    private val oneDriveClient: OneDriveSyncClient,
) {
    private val mutex = Mutex()
    private val persistScope = kotlinx.coroutines.CoroutineScope(
        kotlinx.coroutines.SupervisorJob() + Dispatchers.IO,
    )
    private val persistMutex = Mutex()
    private val dirtyPrefs = context.applicationContext.getSharedPreferences("hyper_keepass_sync", Context.MODE_PRIVATE)

    private var activeDb: KeePassDatabase? = null
    private var activeUri: Uri? = null
    private var activeName: String = ""
    private var activeMasterPassword: String? = null
    private var lastActivityMillis: Long = System.currentTimeMillis()
    private var lastSavedAtMillis: Long? = null
    private var lastLoadedSha256: String? = null
    private var lastRefreshCheckMillis: Long = 0L
    private var syncWarning: String? = null

    private val _state = MutableStateFlow<VaultState>(VaultState.Locked)
    val state: StateFlow<VaultState> = _state.asStateFlow()

    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    val currentMasterPassword: String? get() = activeMasterPassword
    val isUnlocked: Boolean get() = activeDb != null

    fun touchActivity() {
        lastActivityMillis = System.currentTimeMillis()
    }

    fun checkAutoLockIfExpired(): Boolean {
        val mins = settings.current.autoLockMinutes
        if (mins <= 0 || activeDb == null) return false
        val elapsed = System.currentTimeMillis() - lastActivityMillis
        if (elapsed >= mins * 60_000L) {
            lock()
            return true
        }
        return false
    }

    fun lock() {
        activeDb = null
        activeMasterPassword = null
        lastLoadedSha256 = null
        syncWarning = null
        NativeKdfProvider.clearCache()
        _state.value = VaultState.Locked
    }

    fun takePersistablePermission(uri: Uri) {
        if (uri.scheme.equals(OneDriveSyncClient.SCHEME, ignoreCase = true)) return
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        runCatching {
            context.contentResolver.takePersistableUriPermission(uri, flags)
        }.onFailure {
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
    }

    fun queryDisplayName(uri: Uri): String {
        if (uri.scheme.equals(OneDriveSyncClient.SCHEME, ignoreCase = true)) {
            val remotePath = OneDriveSyncClient.extractRemotePath(uri.toString())
            return "OneDrive · ${remotePath.substringAfterLast('/')}"
        }
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) {
                        val name = c.getString(idx)
                        if (!name.isNullOrBlank()) return name
                    }
                }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/')?.ifBlank { "passwords.kdbx" } ?: "passwords.kdbx"
    }

    suspend fun openDatabase(uri: Uri, masterPassword: String, forceRemote: Boolean = false): Result<VaultSnapshot> = withContext(Dispatchers.IO) {
        mutex.withLock {
            runCatching {
                takePersistablePermission(uri)
                val name = queryDisplayName(uri)
                val mirror = mirrorFileFor(uri)
                val isOneDrive = uri.scheme.equals(OneDriveSyncClient.SCHEME, ignoreCase = true)
                val openedFromLocalCache = !forceRemote && isOneDrive && mirror.isFile
                val bytes = if (openedFromLocalCache) {
                    mirror.readBytes()
                } else {
                    readBytesSafely(uri, forceRemote)
                }
                val creds = Credentials.from(EncryptedValue.fromString(masterPassword))
                val db = KeePassDatabase.decode(
                    inputStream = ByteArrayInputStream(bytes),
                    credentials = creds,
                    kdfProvider = NativeKdfProvider,
                )

                if (!openedFromLocalCache && !isMirrorDirty(uri)) {
                    writeLocalMirror(uri, bytes)
                }
                lastLoadedSha256 = sha256Hex(bytes)
                // If opened from local cache, allow immediate background cloud refresh right after unlock
                lastRefreshCheckMillis = if (openedFromLocalCache) 0L else System.currentTimeMillis()
                activeDb = db
                activeUri = uri
                activeName = name
                activeMasterPassword = masterPassword
                lastActivityMillis = System.currentTimeMillis()
                settings.saveLastDatabase(uri.toString(), name)

                val snap = buildSnapshot(db, name, uri.toString())
                _state.value = VaultState.Unlocked(snap)

                if (openedFromLocalCache) {
                    persistScope.launch {
                        refreshFromCloudIfChanged(manual = false)
                    }
                }
                snap
            }
        }
    }

    /**
     * Silently pulls the latest remote .kdbx when unlocked and clean (no pending local edits).
     * Skips KDF decryption entirely (0ms) if the remote SHA-256 matches what is already loaded.
     */
    suspend fun refreshFromCloudIfChanged(manual: Boolean = false): Boolean = withContext(Dispatchers.IO) {
        val uri = activeUri ?: return@withContext false
        val pwd = activeMasterPassword ?: return@withContext false
        if (activeDb == null) return@withContext false

        val now = System.currentTimeMillis()
        if (!manual && now - lastRefreshCheckMillis < 3_000L) return@withContext false
        if (!manual && (isMirrorDirty(uri) || persistMutex.isLocked)) return@withContext false

        _isRefreshing.value = true
        lastRefreshCheckMillis = now
        try {
            val remote = if (uri.scheme.equals(OneDriveSyncClient.SCHEME, ignoreCase = true)) {
                oneDriveClient.downloadFile(OneDriveSyncClient.extractRemotePath(uri.toString()))
            } else {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: error("无法读取文件")
                }
            }
            val bytes = remote.getOrNull() ?: return@withContext false
            val newHash = sha256Hex(bytes)
            if (newHash == lastLoadedSha256 && !manual) {
                return@withContext false
            }

            mutex.withLock {
                if (activeDb == null) return@withLock false
                if (!manual && isMirrorDirty(uri)) return@withLock false
                if (newHash == lastLoadedSha256) {
                    syncWarning = null
                    return@withLock false
                }
                val creds = Credentials.from(EncryptedValue.fromString(pwd))
                val db = KeePassDatabase.decode(
                    inputStream = ByteArrayInputStream(bytes),
                    credentials = creds,
                    kdfProvider = NativeKdfProvider,
                )
                writeLocalMirror(uri, bytes)
                clearMirrorDirty(uri)
                lastLoadedSha256 = newHash
                activeDb = db
                syncWarning = null
                _state.value = VaultState.Unlocked(buildSnapshot(db, activeName, uri.toString()))
                true
            }
        } catch (e: Throwable) {
            android.util.Log.w("HyperPassSync", "Auto-refresh skipped/failed: ${e.message}")
            false
        } finally {
            _isRefreshing.value = false
        }
    }

    suspend fun reloadDatabase(): Result<VaultSnapshot> {
        val uri = activeUri ?: settings.current.lastDatabaseUri.takeIf { it.isNotBlank() }?.let { Uri.parse(it) }
            ?: return Result.failure(IllegalStateException("尚未选择密码库文件"))
        val pwd = activeMasterPassword ?: return Result.failure(IllegalStateException("密码库已锁定"))
        clearMirrorDirty(uri)
        return openDatabase(uri, pwd, forceRemote = true)
    }

    suspend fun createNewDatabase(uri: Uri, masterPassword: String): Result<VaultSnapshot> = withContext(Dispatchers.IO) {
        mutex.withLock {
            runCatching {
                takePersistablePermission(uri)
                val name = queryDisplayName(uri)
                val creds = Credentials.from(EncryptedValue.fromString(masterPassword))
                val meta = Meta(
                    generator = "HyperPass",
                    name = name.removeSuffix(".kdbx"),
                    description = "Created by HyperPass",
                )
                val db = KeePassDatabase.Ver4x.create(
                    rootName = "Root",
                    meta = meta,
                    credentials = creds,
                )
                persistDatabaseLocked(db, uri)
                activeDb = db
                activeUri = uri
                activeName = name
                activeMasterPassword = masterPassword
                lastActivityMillis = System.currentTimeMillis()
                settings.saveLastDatabase(uri.toString(), name)

                val snap = buildSnapshot(db, name, uri.toString())
                _state.value = VaultState.Unlocked(snap)
                snap
            }
        }
    }

    suspend fun saveEntry(draft: EntryDraft): Result<VaultSnapshot> = withContext(Dispatchers.IO) {
        mutex.withLock {
            runCatching {
                val db = activeDb ?: error("密码库已锁定")
                val uri = activeUri ?: error("未绑定数据库文件")
                val now = Instant.now()

                val updatedDb = if (draft.id != null) {
                    db.modifyEntry(draft.id) {
                        val nextFields = mergeEntryFields(fields, draft)
                        copy(
                            fields = nextFields,
                            times = times?.copy(lastModificationTime = now, lastAccessTime = now)
                                ?: TimeData.create(),
                        )
                    }
                } else {
                    val targetGroupId = draft.groupId ?: db.content.group.uuid
                    val newEntry = Entry(
                        uuid = UUID.randomUUID(),
                        fields = mergeEntryFields(EntryFields(emptyMap()), draft),
                        times = TimeData.create(),
                    )
                    if (targetGroupId == db.content.group.uuid) {
                        db.modifyParentGroup {
                            copy(entries = entries + newEntry)
                        }
                    } else {
                        db.modifyGroup(targetGroupId) {
                            copy(entries = entries + newEntry)
                        }
                    }
                }

                activeDb = updatedDb
                lastActivityMillis = System.currentTimeMillis()
                val snap = buildSnapshot(updatedDb, activeName, uri.toString())
                _state.value = VaultState.Unlocked(snap)
                schedulePersistAsync(updatedDb, uri)
                snap
            }
        }
    }

    suspend fun savePasskey(record: PasskeyRecord, titleHint: String): Result<VaultSnapshot> = withContext(Dispatchers.IO) {
        mutex.withLock {
            runCatching {
                val db = activeDb ?: error("密码库已锁定")
                val uri = activeUri ?: error("未绑定数据库文件")

                val existingSnap = buildSnapshot(db, activeName, uri.toString())
                // Try attaching to an existing entry matching RP + username without overwriting an existing different passkey
                val matchedEntry = existingSnap.entries.firstOrNull { e ->
                    e.passkey == null &&
                        domainMatches(e.url, record.relyingParty) &&
                        (record.username.isBlank() || e.username.equals(record.username, ignoreCase = true))
                }

                val passkeyFields = PasskeyCodec.toCustomFields(record)
                val updatedDb = if (matchedEntry != null) {
                    db.modifyEntry(matchedEntry.id) {
                        val map = LinkedHashMap<String, EntryValue>(fields)
                        passkeyFields.forEach { (k, v) ->
                            map[k] = if (k == PasskeyCodec.FIELD_PRIVATE_KEY_PEM) {
                                EntryValue.Encrypted(EncryptedValue.fromString(v))
                            } else {
                                EntryValue.Plain(v)
                            }
                        }
                        copy(fields = EntryFields(map))
                    }
                } else {
                    val map = LinkedHashMap<String, EntryValue>()
                    map[BasicField.Title.key] = EntryValue.Plain(titleHint.ifBlank { record.relyingParty })
                    map[BasicField.UserName.key] = EntryValue.Plain(record.username)
                    map[BasicField.Password.key] = EntryValue.Encrypted(EncryptedValue.fromString(""))
                    map[BasicField.Url.key] = EntryValue.Plain("https://${record.relyingParty}")
                    passkeyFields.forEach { (k, v) ->
                        map[k] = if (k == PasskeyCodec.FIELD_PRIVATE_KEY_PEM) {
                            EntryValue.Encrypted(EncryptedValue.fromString(v))
                        } else {
                            EntryValue.Plain(v)
                        }
                    }
                    val newEntry = Entry(
                        uuid = UUID.randomUUID(),
                        fields = EntryFields(map),
                        times = TimeData.create(),
                    )
                    db.modifyParentGroup {
                        copy(entries = entries + newEntry)
                    }
                }

                persistDatabaseLocked(updatedDb, uri)
                activeDb = updatedDb
                lastActivityMillis = System.currentTimeMillis()
                val snap = buildSnapshot(updatedDb, activeName, uri.toString())
                _state.value = VaultState.Unlocked(snap)
                snap
            }
        }
    }

    suspend fun deleteEntry(entryId: UUID): Result<VaultSnapshot> = withContext(Dispatchers.IO) {
        mutex.withLock {
            runCatching {
                val db = activeDb ?: error("密码库已锁定")
                val uri = activeUri ?: error("未绑定数据库文件")
                val updatedDb = db.removeEntry(entryId)
                activeDb = updatedDb
                lastActivityMillis = System.currentTimeMillis()
                val snap = buildSnapshot(updatedDb, activeName, uri.toString())
                _state.value = VaultState.Unlocked(snap)
                schedulePersistAsync(updatedDb, uri)
                snap
            }
        }
    }

    fun findMatchingEntries(webDomain: String?, packageName: String?): List<VaultEntry> {
        val snap = (_state.value as? VaultState.Unlocked)?.snapshot ?: return emptyList()
        val domain = webDomain?.lowercase()?.trim().orEmpty()
        val pkg = packageName?.lowercase()?.trim().orEmpty()
        val pkgTokens = pkg.split('.').filter { it.length >= 3 && it !in setOf("com", "org", "net", "android", "app") }

        return snap.entries
            .filter { it.username.isNotBlank() || it.password.isNotBlank() }
            .mapNotNull { entry ->
                var score = 0
                if (domain.isNotEmpty()) {
                    if (domainMatches(entry.url, domain)) score += 100
                    if (entry.title.lowercase().contains(domain.substringBefore('.'))) score += 40
                    if (entry.passkey?.relyingParty?.let { domainMatches(it, domain) } == true) score += 80
                }
                if (pkg.isNotEmpty()) {
                    if (entry.url.lowercase().contains("androidapp://$pkg")) score += 120
                    if (pkgTokens.any { tok -> entry.title.lowercase().contains(tok) || entry.url.lowercase().contains(tok) }) {
                        score += 35
                    }
                }
                if (score > 0) score to entry else null
            }
            .sortedByDescending { it.first }
            .map { it.second }
    }

    fun findMatchingPasskeys(rpId: String, allowCredentialIds: Set<String> = emptySet()): List<VaultEntry> {
        val snap = (_state.value as? VaultState.Unlocked)?.snapshot ?: return emptyList()
        val targetRp = extractHost(rpId).lowercase().trim()
        val normalizedAllowIds = allowCredentialIds
            .map(::normalizeCredentialId)
            .filter { it.isNotEmpty() }
            .toSet()
        return snap.entries.filter { entry ->
            val pk = entry.passkey ?: return@filter false
            val entryRp = extractHost(pk.relyingParty).lowercase().trim()
            val rpMatches = targetRp.isNotEmpty() && (
                entryRp == targetRp ||
                    targetRp.endsWith(".$entryRp") ||
                    entryRp.endsWith(".$targetRp")
                )
            val idMatches = normalizedAllowIds.isEmpty() ||
                normalizeCredentialId(pk.credentialId) in normalizedAllowIds
            rpMatches && idMatches
        }
    }

    private fun mergeEntryFields(existing: EntryFields, draft: EntryDraft): EntryFields {
        val map = LinkedHashMap<String, EntryValue>(existing)
        map[BasicField.Title.key] = EntryValue.Plain(draft.title)
        map[BasicField.UserName.key] = EntryValue.Plain(draft.username)
        map[BasicField.Password.key] = EntryValue.Encrypted(EncryptedValue.fromString(draft.password))
        map[BasicField.Url.key] = EntryValue.Plain(draft.url)
        map[BasicField.Notes.key] = EntryValue.Plain(draft.notes)

        val otpRaw = draft.otpInput.trim()
        if (otpRaw.isNotEmpty()) {
            val parsed = TotpEngine.parse(otpRaw)
            val normalizedUri = parsed?.toOtpAuthUri(draft.title, draft.username) ?: otpRaw
            map["otp"] = EntryValue.Encrypted(EncryptedValue.fromString(normalizedUri))
        } else {
            map.remove("otp")
            map.remove("TOTP Seed")
            map.remove("TOTP Settings")
        }

        draft.customFields.forEach { (k, v) ->
            if (k !in BasicField.entries.map { it.key }) {
                map[k] = EntryValue.Plain(v)
            }
        }
        return EntryFields(map)
    }

    private fun schedulePersistAsync(db: KeePassDatabase, uri: Uri) {
        persistScope.launch {
            persistMutex.withLock {
                // Only persist the latest in-memory DB snapshot
                val latest = activeDb ?: db
                persistDatabaseLocked(latest, uri)
                if (activeDb != null) {
                    _state.value = VaultState.Unlocked(buildSnapshot(latest, activeName, uri.toString()))
                }
            }
        }
    }

    private fun persistDatabaseLocked(db: KeePassDatabase, uri: Uri) {
        val out = ByteArrayOutputStream()
        db.encode(out, kdfProvider = NativeKdfProvider)
        val bytes = out.toByteArray()
        writeLocalMirror(uri, bytes)
        lastLoadedSha256 = sha256Hex(bytes)
        val wroteRemote = if (uri.scheme.equals(OneDriveSyncClient.SCHEME, ignoreCase = true)) {
            val remotePath = OneDriveSyncClient.extractRemotePath(uri.toString())
            kotlinx.coroutines.runBlocking { oneDriveClient.uploadFile(bytes, remotePath) }
        } else {
            writeToSafUri(uri, bytes)
        }
        if (wroteRemote.isSuccess) {
            lastSavedAtMillis = System.currentTimeMillis()
            clearMirrorDirty(uri)
            syncWarning = null
        } else {
            lastSavedAtMillis = System.currentTimeMillis()
            markMirrorDirty(uri)
            val err = wroteRemote.exceptionOrNull()
            android.util.Log.e("HyperPassSync", "Write back failed for $uri", err)
            val isOneDriveReadOnly = uri.authority.orEmpty().contains("skydrive", ignoreCase = true)
            syncWarning = if (isOneDriveReadOnly) {
                "改动已保存在本机镜像。请点击设置中的「直连 OneDrive 双向同步」替代系统只读文件接口。"
            } else {
                "改动已保存在本机镜像，同步云端失败：${err?.message ?: err?.javaClass?.simpleName}"
            }
        }
    }

    /**
     * OneDrive's Android OneDriveDocumentsProvider rejects "wt"/"rwt" and expects openOutputStream(uri, "w").
     * Local / other providers prefer "rwt" or "wt" so shorter files get truncated cleanly.
     */
    private fun writeToSafUri(uri: Uri, bytes: ByteArray): Result<Unit> {
        val authority = uri.authority.orEmpty().lowercase()
        val isCloudPipe = authority.contains("skydrive") ||
            authority.contains("onedrive") ||
            authority.contains("google") ||
            authority.contains("dropbox")

        val modes = if (isCloudPipe) listOf("w", "rwt", "wt") else listOf("rwt", "wt", "w")
        var lastError: Throwable? = null
        for (mode in modes) {
            val attempt = runCatching {
                val stream = context.contentResolver.openOutputStream(uri, mode)
                    ?: error("openOutputStream($mode) 返回空")
                stream.use { out ->
                    out.write(bytes)
                    out.flush()
                }
            }
            if (attempt.isSuccess) {
                android.util.Log.i("HyperPassSync", "Write back succeeded with mode=$mode (${bytes.size} bytes) to $authority")
                return Result.success(Unit)
            }
            lastError = attempt.exceptionOrNull()
            android.util.Log.w("HyperPassSync", "Write mode=$mode failed on $authority: ${lastError?.message}")
        }
        return Result.failure(lastError ?: IllegalStateException("无法写入目标文件"))
    }

    private fun readBytesSafely(uri: Uri, forceRemote: Boolean): ByteArray {
        val mirror = mirrorFileFor(uri)
        if (!forceRemote && isMirrorDirty(uri) && mirror.isFile) {
            syncWarning = "已优先加载本机未同步改动（防止被云端旧文件覆盖）。如需放弃本机改动请到设置中点重新加载。"
            return mirror.readBytes()
        }
        val remote = if (uri.scheme.equals(OneDriveSyncClient.SCHEME, ignoreCase = true)) {
            val remotePath = OneDriveSyncClient.extractRemotePath(uri.toString())
            kotlinx.coroutines.runBlocking { oneDriveClient.downloadFile(remotePath) }
        } else {
            runCatching {
                context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: error("无法打开文件读取流")
            }
        }
        if (remote.isSuccess) {
            syncWarning = null
            return remote.getOrThrow()
        }
        if (mirror.isFile) {
            syncWarning = "当前离线或云端连接失败，已从本地镜像打开。"
            return mirror.readBytes()
        }
        throw remote.exceptionOrNull() ?: IllegalStateException("无法读取密码库文件")
    }

    private fun dirtyKey(uri: Uri): String = "dirty_${uri.toString().hashCode().toUInt().toString(16)}"

    private fun isMirrorDirty(uri: Uri): Boolean = dirtyPrefs.getBoolean(dirtyKey(uri), false)

    private fun markMirrorDirty(uri: Uri) {
        dirtyPrefs.edit().putBoolean(dirtyKey(uri), true).apply()
    }

    private fun clearMirrorDirty(uri: Uri) {
        dirtyPrefs.edit().remove(dirtyKey(uri)).apply()
    }

    private fun sha256Hex(bytes: ByteArray): String =
        java.security.MessageDigest.getInstance("SHA-256")
            .digest(bytes)
            .joinToString("") { "%02x".format(it) }

    private fun writeLocalMirror(uri: Uri, bytes: ByteArray) {
        runCatching {
            val file = mirrorFileFor(uri)
            file.parentFile?.mkdirs()
            val tmp = File(file.parentFile, "${file.name}.tmp")
            tmp.writeBytes(bytes)
            tmp.renameTo(file)
        }
    }

    private fun mirrorFileFor(uri: Uri): File {
        val hash = uri.toString().hashCode().toUInt().toString(16)
        return File(context.filesDir, "vault_mirrors/db_$hash.kdbx")
    }

    private fun buildSnapshot(db: KeePassDatabase, dbName: String, dbUri: String): VaultSnapshot {
        val groups = mutableListOf<VaultGroup>()
        val entries = mutableListOf<VaultEntry>()
        val recycleBinId = db.content.meta.recycleBinUuid

        fun walk(group: Group, parentId: UUID?) {
            if (recycleBinId != null && group.uuid == recycleBinId && parentId != null) return
            groups.add(
                VaultGroup(
                    id = group.uuid,
                    name = group.name.ifBlank { "根目录" },
                    parentId = parentId,
                    entryCount = group.entries.size,
                ),
            )
            for (e in group.entries) {
                entries.add(toDomainEntry(e, group))
            }
            for (child in group.groups) {
                walk(child, group.uuid)
            }
        }

        walk(db.content.group, null)
        entries.sortByDescending { it.modifiedAtMillis }

        return VaultSnapshot(
            databaseName = dbName,
            databaseUri = dbUri,
            rootGroupId = db.content.group.uuid,
            groups = groups,
            entries = entries,
            lastSavedAtMillis = lastSavedAtMillis,
            syncWarning = syncWarning,
        )
    }

    companion object {
        private val STANDARD_KEYS = BasicField.entries.map { it.key }.toSet()

        fun upgradeToFastArgon2id(db: KeePassDatabase): KeePassDatabase {
            val random = java.security.SecureRandom()
            val salt = ByteArray(32).also { random.nextBytes(it) }
            val fastKdf = app.keemobile.kotpass.database.header.KdfParameters.Argon2(
                variant = app.keemobile.kotpass.database.header.KdfParameters.Argon2.Variant.Argon2id,
                salt = okio.ByteString.of(*salt),
                parallelism = 4u,
                memory = 16UL * 1024UL * 1024UL,
                iterations = 3UL,
                version = 0x13u,
                secretKey = null,
                associatedData = null,
            )
            return when (db) {
                is KeePassDatabase.Ver4x -> db.copy(header = db.header.copy(kdfParameters = fastKdf))
                else -> {
                    val header = app.keemobile.kotpass.database.header.DatabaseHeader.Ver4x.create(random)
                        .copy(kdfParameters = fastKdf)
                    val innerHeader = app.keemobile.kotpass.database.header.DatabaseInnerHeader.create(random)
                    KeePassDatabase.Ver4x(
                        credentials = db.credentials,
                        header = header,
                        content = db.content,
                        innerHeader = innerHeader,
                    )
                }
            }
        }

        fun toDomainEntry(entry: Entry, group: Group): VaultEntry {
            val fields = entry.fields
            val title = fields.title?.content.orEmpty()
            val username = fields.userName?.content.orEmpty()
            val password = fields.password?.content.orEmpty()
            val url = fields.url?.content.orEmpty()
            val notes = fields.notes?.content.orEmpty()

            val custom = LinkedHashMap<String, String>()
            for ((k, v) in fields) {
                if (k !in STANDARD_KEYS) {
                    custom[k] = v.content
                }
            }
            val otpUri = custom["otp"] ?: custom["OTP"]
            val totp = TotpEngine.parse(otpUri, custom)
            val passkey = PasskeyCodec.fromCustomFields(custom)
            val modMillis = entry.times?.lastModificationTime?.toEpochMilli()
                ?: entry.times?.creationTime?.toEpochMilli()
                ?: 0L

            return VaultEntry(
                id = entry.uuid,
                groupId = group.uuid,
                groupName = group.name.ifBlank { "根目录" },
                title = title,
                username = username,
                password = password,
                url = url,
                notes = notes,
                otpUri = otpUri,
                totp = totp,
                passkey = passkey,
                customFields = custom,
                modifiedAtMillis = modMillis,
            )
        }

        fun domainMatches(urlOrDomain: String, targetDomain: String): Boolean {
            if (urlOrDomain.isBlank() || targetDomain.isBlank()) return false
            val host = extractHost(urlOrDomain).lowercase()
            val target = targetDomain.lowercase().removePrefix("www.")
            val cleanHost = host.removePrefix("www.")
            if (cleanHost.isEmpty()) return false
            return cleanHost == target || cleanHost.endsWith(".$target") || target.endsWith(".$cleanHost")
        }

        private fun extractHost(raw: String): String {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return ""
            val normalized = if ("://" in trimmed) trimmed else "https://$trimmed"
            return runCatching { java.net.URI(normalized).host.orEmpty() }
                .getOrDefault("")
                .ifBlank { trimmed.substringBefore('/').substringBefore(':') }
        }

        internal fun normalizeCredentialId(id: String): String =
            id.trim().replace('+', '-').replace('/', '_').trimEnd('=')
    }
}
