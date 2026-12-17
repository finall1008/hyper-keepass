package dev.finall.hyperkeepass.vault

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class UserPrefs(
    val lastDatabaseUri: String = "",
    val lastDatabaseName: String = "",
    val autoLockMinutes: Int = 5,
    val clipboardClearSeconds: Int = 20,
    val autoCopyTotpOnFill: Boolean = true,
    val themeMode: Int = 0, // 0 = system, 1 = light, 2 = dark
)

class AppSettings(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("hyper_keepass_prefs", Context.MODE_PRIVATE)

    private val _state = MutableStateFlow(load())
    val state: StateFlow<UserPrefs> = _state.asStateFlow()

    val current: UserPrefs get() = _state.value

    private fun load(): UserPrefs = UserPrefs(
        lastDatabaseUri = prefs.getString("last_db_uri", "") ?: "",
        lastDatabaseName = prefs.getString("last_db_name", "") ?: "",
        autoLockMinutes = prefs.getInt("auto_lock_minutes", 5),
        clipboardClearSeconds = prefs.getInt("clipboard_clear_seconds", 20),
        autoCopyTotpOnFill = prefs.getBoolean("auto_copy_totp", true),
        themeMode = prefs.getInt("theme_mode", 0),
    )

    fun saveLastDatabase(uri: String, displayName: String) {
        prefs.edit()
            .putString("last_db_uri", uri)
            .putString("last_db_name", displayName)
            .apply()
        _state.value = _state.value.copy(lastDatabaseUri = uri, lastDatabaseName = displayName)
    }

    fun setAutoLockMinutes(minutes: Int) {
        prefs.edit().putInt("auto_lock_minutes", minutes).apply()
        _state.value = _state.value.copy(autoLockMinutes = minutes)
    }

    fun setClipboardClearSeconds(seconds: Int) {
        prefs.edit().putInt("clipboard_clear_seconds", seconds).apply()
        _state.value = _state.value.copy(clipboardClearSeconds = seconds)
    }

    fun setAutoCopyTotpOnFill(enabled: Boolean) {
        prefs.edit().putBoolean("auto_copy_totp", enabled).apply()
        _state.value = _state.value.copy(autoCopyTotpOnFill = enabled)
    }

    fun setThemeMode(mode: Int) {
        prefs.edit().putInt("theme_mode", mode).apply()
        _state.value = _state.value.copy(themeMode = mode)
    }
}
