package id.parentguard.admin.data.local

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import id.parentguard.admin.BuildConfig
import java.security.MessageDigest

enum class ThemeMode(val key: String, val label: String) {
    SYSTEM("system", "Ikuti Sistem"),
    LIGHT("light", "Terang"),
    DARK("dark", "Gelap");

    companion object {
        fun fromKey(key: String?): ThemeMode = entries.firstOrNull { it.key == key } ?: SYSTEM
    }
}

class SecurePrefs(context: Context) {

    private val prefs: SharedPreferences = run {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            context,
            "pg_admin_secure_prefs",
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }

    var authToken: String?
        get() = prefs.getString(KEY_AUTH_TOKEN, null)
        set(value) = prefs.edit().putString(KEY_AUTH_TOKEN, value).apply()

    var baseUrl: String
        get() = prefs.getString(KEY_BASE_URL, BuildConfig.DEFAULT_BASE_URL)
            ?.takeIf { it.isNotBlank() }
            ?: BuildConfig.DEFAULT_BASE_URL
        set(value) {
            val trimmed = value.trim()
            val normalized = if (trimmed.endsWith("/")) trimmed else "$trimmed/"
            prefs.edit().putString(KEY_BASE_URL, normalized).apply()
        }

    var userName: String
        get() = prefs.getString(KEY_USER_NAME, "") ?: ""
        set(value) = prefs.edit().putString(KEY_USER_NAME, value).apply()

    var userEmail: String
        get() = prefs.getString(KEY_USER_EMAIL, "") ?: ""
        set(value) = prefs.edit().putString(KEY_USER_EMAIL, value).apply()

    var fcmToken: String?
        get() = prefs.getString(KEY_FCM_TOKEN, null)
        set(value) = prefs.edit().putString(KEY_FCM_TOKEN, value).apply()

    var biometricLockEnabled: Boolean
        get() = prefs.getBoolean(KEY_BIOMETRIC_ENABLED, false)
        set(value) = prefs.edit().putBoolean(KEY_BIOMETRIC_ENABLED, value).apply()

    var themeMode: ThemeMode
        get() = ThemeMode.fromKey(prefs.getString(KEY_THEME_MODE, ThemeMode.SYSTEM.key))
        set(value) = prefs.edit().putString(KEY_THEME_MODE, value.key).apply()

    var lastBackgroundAt: Long
        get() = prefs.getLong(KEY_LAST_BG_AT, 0L)
        set(value) = prefs.edit().putLong(KEY_LAST_BG_AT, value).apply()

    fun hasAppLockPin(): Boolean = !prefs.getString(KEY_LOCAL_PIN_HASH, null).isNullOrBlank()

    fun setAppLockPin(pin: String) {
        prefs.edit().putString(KEY_LOCAL_PIN_HASH, sha256(pin)).apply()
    }

    fun clearAppLockPin() {
        prefs.edit().remove(KEY_LOCAL_PIN_HASH).apply()
    }

    fun verifyAppLockPin(pin: String): Boolean {
        val stored = prefs.getString(KEY_LOCAL_PIN_HASH, null) ?: return false
        return stored == sha256(pin)
    }

    fun isAppLockActive(): Boolean = biometricLockEnabled || hasAppLockPin()

    fun clearSession() {
        prefs.edit()
            .remove(KEY_AUTH_TOKEN)
            .remove(KEY_USER_NAME)
            .remove(KEY_USER_EMAIL)
            .apply()
    }

    private fun sha256(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    companion object {
        private const val KEY_AUTH_TOKEN = "auth_token"
        private const val KEY_BASE_URL = "base_url"
        private const val KEY_USER_NAME = "user_name"
        private const val KEY_USER_EMAIL = "user_email"
        private const val KEY_FCM_TOKEN = "fcm_token"
        private const val KEY_BIOMETRIC_ENABLED = "biometric_enabled"
        private const val KEY_LOCAL_PIN_HASH = "local_pin_hash"
        private const val KEY_THEME_MODE = "theme_mode"
        private const val KEY_LAST_BG_AT = "last_bg_at"
    }
}
