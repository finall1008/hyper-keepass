package dev.finall.hyperkeepass.vault

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class OneDriveAccountState(
    val isConnected: Boolean = false,
    val accountEmail: String = "",
    val remotePath: String = OneDriveSyncClient.DEFAULT_REMOTE_PATH,
)

data class DeviceAuthChallenge(
    val deviceCode: String,
    val userCode: String,
    val verificationUri: String,
    val intervalSeconds: Int,
    val expiresInSeconds: Int,
)

/**
 * Direct Microsoft Graph API OneDrive client for HyperPass.
 * Bypasses Android OneDrive's read-only SAF provider completely so reads are always fresh
 * and writes truly upload back to OneDrive in real time.
 */
class OneDriveSyncClient(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(25, TimeUnit.SECONDS)
        .build()

    private val _account = MutableStateFlow(loadAccountState())
    val account: StateFlow<OneDriveAccountState> = _account.asStateFlow()

    val isConnected: Boolean get() = _account.value.isConnected

    private fun loadAccountState(): OneDriveAccountState {
        val refresh = prefs.getString(KEY_REFRESH_TOKEN, "").orEmpty()
        val email = prefs.getString(KEY_EMAIL, "").orEmpty()
        val path = prefs.getString(KEY_REMOTE_PATH, DEFAULT_REMOTE_PATH) ?: DEFAULT_REMOTE_PATH
        return OneDriveAccountState(
            isConnected = refresh.isNotBlank(),
            accountEmail = email,
            remotePath = path,
        )
    }

    fun setRemotePath(path: String) {
        val normalized = normalizePath(path)
        prefs.edit().putString(KEY_REMOTE_PATH, normalized).apply()
        _account.value = _account.value.copy(remotePath = normalized)
    }

    fun disconnect() {
        prefs.edit()
            .remove(KEY_ACCESS_TOKEN)
            .remove(KEY_REFRESH_TOKEN)
            .remove(KEY_EXPIRES_AT)
            .remove(KEY_EMAIL)
            .apply()
        _account.value = _account.value.copy(isConnected = false, accountEmail = "")
    }

    suspend fun startDeviceAuth(): Result<DeviceAuthChallenge> = withContext(Dispatchers.IO) {
        runCatching {
            val body = FormBody.Builder()
                .add("client_id", CLIENT_ID)
                .add("scope", SCOPES)
                .build()
            val req = Request.Builder()
                .url("$AUTH_BASE/devicecode")
                .post(body)
                .build()
            http.newCall(req).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("请求 OneDrive 授权码失败 (${resp.code}): $text")
                val json = JSONObject(text)
                DeviceAuthChallenge(
                    deviceCode = json.getString("device_code"),
                    userCode = json.getString("user_code"),
                    verificationUri = json.optString("verification_uri", "https://www.microsoft.com/link"),
                    intervalSeconds = json.optInt("interval", 5).coerceAtLeast(3),
                    expiresInSeconds = json.optInt("expires_in", 600),
                )
            }
        }
    }

    suspend fun pollForToken(challenge: DeviceAuthChallenge): Result<OneDriveAccountState> = withContext(Dispatchers.IO) {
        runCatching {
            val deadline = System.currentTimeMillis() + challenge.expiresInSeconds * 1000L
            var intervalMs = challenge.intervalSeconds * 1000L
            while (System.currentTimeMillis() < deadline) {
                delay(intervalMs)
                val body = FormBody.Builder()
                    .add("grant_type", "urn:ietf:params:oauth:grant-type:device_code")
                    .add("client_id", CLIENT_ID)
                    .add("device_code", challenge.deviceCode)
                    .build()
                val req = Request.Builder()
                    .url("$AUTH_BASE/token")
                    .post(body)
                    .build()
                val result = http.newCall(req).execute().use { resp ->
                    resp.code to resp.body?.string().orEmpty()
                }
                val json = runCatching { JSONObject(result.second) }.getOrNull()
                if (result.first in 200..299 && json != null && json.has("access_token")) {
                    saveTokens(json)
                    val email = fetchUserEmail(json.getString("access_token")).orEmpty()
                    prefs.edit().putString(KEY_EMAIL, email).apply()
                    val state = loadAccountState()
                    _account.value = state
                    return@runCatching state
                }
                val err = json?.optString("error").orEmpty()
                when (err) {
                    "authorization_pending" -> continue
                    "slow_down" -> intervalMs += 3000L
                    "expired_token" -> error("授权码已过期，请重试")
                    "access_denied" -> error("已取消授权")
                    else -> error(json?.optString("error_description")?.ifBlank { err } ?: "授权失败 (${result.first})")
                }
            }
            error("等待授权超时，请重试")
        }
    }

    suspend fun downloadFile(remotePath: String = _account.value.remotePath): Result<ByteArray> = withContext(Dispatchers.IO) {
        runCatching {
            val token = getValidAccessToken()
            val url = buildContentUrl(remotePath)
            val req = Request.Builder()
                .url(url)
                .header("Authorization", "Bearer $token")
                .get()
                .build()
            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    val body = resp.body?.string().orEmpty().take(200)
                    error("下载 OneDrive 文件失败 (${resp.code}): $body")
                }
                val bytes = resp.body?.bytes() ?: error("OneDrive 返回空内容")
                Log.i(TAG, "Downloaded $remotePath (${bytes.size} bytes)")
                bytes
            }
        }
    }

    suspend fun uploadFile(bytes: ByteArray, remotePath: String = _account.value.remotePath): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val token = getValidAccessToken()
            val url = buildContentUrl(remotePath)
            val req = Request.Builder()
                .url(url)
                .header("Authorization", "Bearer $token")
                .put(bytes.toRequestBody("application/octet-stream".toMediaType()))
                .build()
            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    val body = resp.body?.string().orEmpty().take(200)
                    error("上传 OneDrive 文件失败 (${resp.code}): $body")
                }
                Log.i(TAG, "Uploaded $remotePath (${bytes.size} bytes, HTTP ${resp.code})")
                Unit
            }
        }
    }

    fun getValidAccessToken(): String {
        val now = System.currentTimeMillis()
        val cached = prefs.getString(KEY_ACCESS_TOKEN, "").orEmpty()
        val expiresAt = prefs.getLong(KEY_EXPIRES_AT, 0L)
        if (cached.isNotBlank() && now < expiresAt - 60_000L) {
            return cached
        }
        val refresh = prefs.getString(KEY_REFRESH_TOKEN, "").orEmpty()
        if (refresh.isBlank()) error("尚未登录 OneDrive 账号")

        val body = FormBody.Builder()
            .add("client_id", CLIENT_ID)
            .add("grant_type", "refresh_token")
            .add("refresh_token", refresh)
            .add("scope", SCOPES)
            .build()
        val req = Request.Builder()
            .url("$AUTH_BASE/token")
            .post(body)
            .build()
        http.newCall(req).execute().use { resp ->
            val text = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                if (resp.code == 400 || resp.code == 401) {
                    disconnect()
                }
                error("刷新 OneDrive 登录态失败 (${resp.code})")
            }
            val json = JSONObject(text)
            saveTokens(json)
            return json.getString("access_token")
        }
    }

    private fun saveTokens(json: JSONObject) {
        val access = json.getString("access_token")
        val refresh = json.optString("refresh_token", prefs.getString(KEY_REFRESH_TOKEN, "").orEmpty())
        val expiresIn = json.optLong("expires_in", 3600L)
        prefs.edit()
            .putString(KEY_ACCESS_TOKEN, access)
            .putString(KEY_REFRESH_TOKEN, refresh)
            .putLong(KEY_EXPIRES_AT, System.currentTimeMillis() + expiresIn * 1000L)
            .apply()
    }

    private fun fetchUserEmail(token: String): String? = runCatching {
        val req = Request.Builder()
            .url("https://graph.microsoft.com/v1.0/me")
            .header("Authorization", "Bearer $token")
            .get()
            .build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return null
            val j = JSONObject(resp.body?.string().orEmpty())
            j.optString("userPrincipalName").ifBlank { j.optString("mail") }.ifBlank { j.optString("displayName") }
        }
    }.getOrNull()

    private fun buildContentUrl(remotePath: String): String {
        val normalized = normalizePath(remotePath)
        val encodedSegments = normalized.split('/')
            .filter { it.isNotBlank() }
            .joinToString("/") { URLEncoder.encode(it, "UTF-8").replace("+", "%20") }
        return "https://graph.microsoft.com/v1.0/me/drive/root:/$encodedSegments:/content"
    }

    companion object {
        const val SCHEME = "onedrive"
        const val DEFAULT_REMOTE_PATH = "Vault/passwords.kdbx"

        private const val TAG = "HyperPassOneDrive"
        private const val PREFS_NAME = "hyper_keepass_onedrive"
        private const val KEY_ACCESS_TOKEN = "access_token"
        private const val KEY_REFRESH_TOKEN = "refresh_token"
        private const val KEY_EXPIRES_AT = "expires_at"
        private const val KEY_EMAIL = "account_email"
        private const val KEY_REMOTE_PATH = "remote_path"
        private const val AUTH_BASE = "https://login.microsoftonline.com/consumers/oauth2/v2.0"
        private const val CLIENT_ID = "d50ca740-c83f-4d1b-b616-12c519384f0c"
        private const val SCOPES = "Files.ReadWrite offline_access User.Read"

        fun normalizePath(path: String): String =
            path.trim().removePrefix("/").ifBlank { DEFAULT_REMOTE_PATH }

        fun makeUriString(remotePath: String = DEFAULT_REMOTE_PATH): String =
            "$SCHEME:///${normalizePath(remotePath)}"

        fun extractRemotePath(uriString: String): String =
            uriString.removePrefix("$SCHEME:///").removePrefix("$SCHEME://").removePrefix("/").ifBlank { DEFAULT_REMOTE_PATH }
    }
}
