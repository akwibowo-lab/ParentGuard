package id.parentguard

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/**
 * Penyimpanan kredensial sensitif: device_token dan hash PIN kontrol orang tua.
 * Menggunakan EncryptedSharedPreferences dengan kunci AES-256 via Android Keystore.
 */
object SecureStorage {
    private const val TAG = "SecureStorage"
    private const val PREFS_FILE = "pg_secure_prefs"
    private const val FALLBACK_PREFS_FILE = "pg_secure_prefs_fallback"

    private const val KEY_DEVICE_TOKEN = "device_token"
    private const val KEY_SERVER_URL = "server_url"
    private const val KEY_LAST_SYNC_AT = "last_sync_timestamp"
    private const val KEY_REAL_PIN_HASH = "real_pin_hash"
    private const val KEY_REAL_PIN_SALT = "real_pin_salt"
    private const val KEY_DECOY_PIN_HASH = "decoy_pin_hash"
    private const val KEY_DECOY_PIN_SALT = "decoy_pin_salt"

    private const val KEY_CONSECUTIVE_FAILED = "consecutive_failed_attempts"
    private const val KEY_TOTAL_FAILED = "total_failed_attempts"
    private const val KEY_LOCKOUT_UNTIL = "lockout_until_timestamp"

    private fun getPrefs(context: Context): SharedPreferences {
        return try {
            val masterKey = MasterKey.Builder(context)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()

            EncryptedSharedPreferences.create(
                context,
                PREFS_FILE,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        } catch (e: Exception) {
            Log.w(TAG, "EncryptedSharedPreferences gagal diinisialisasi, beralih ke fallback: ${e.message}")
            context.getSharedPreferences(FALLBACK_PREFS_FILE, Context.MODE_PRIVATE)
        }
    }

    fun getDeviceToken(context: Context): String {
        return (getPrefs(context).getString(KEY_DEVICE_TOKEN, "") ?: "").trim()
    }

    fun setDeviceToken(context: Context, token: String) {
        getPrefs(context).edit().putString(KEY_DEVICE_TOKEN, token.trim()).apply()
    }

    fun getServerUrl(context: Context): String {
        return (getPrefs(context).getString(KEY_SERVER_URL, "") ?: "").trim()
    }

    fun setServerUrl(context: Context, url: String) {
        getPrefs(context).edit().putString(KEY_SERVER_URL, url.trim()).apply()
    }

    fun getLastSyncAt(context: Context): Long {
        return getPrefs(context).getLong(KEY_LAST_SYNC_AT, 0L)
    }

    fun setLastSyncAt(context: Context, timestampMs: Long) {
        getPrefs(context).edit().putLong(KEY_LAST_SYNC_AT, timestampMs).apply()
    }

    fun isPinConfigured(context: Context): Boolean {
        val prefs = getPrefs(context)
        val realHash = prefs.getString(KEY_REAL_PIN_HASH, null)
        val decoyHash = prefs.getString(KEY_DECOY_PIN_HASH, null)
        return !realHash.isNullOrEmpty() && !decoyHash.isNullOrEmpty()
    }

    fun savePinCredentials(
        context: Context,
        realHash: String,
        realSalt: String,
        decoyHash: String,
        decoySalt: String
    ) {
        getPrefs(context).edit()
            .putString(KEY_REAL_PIN_HASH, realHash)
            .putString(KEY_REAL_PIN_SALT, realSalt)
            .putString(KEY_DECOY_PIN_HASH, decoyHash)
            .putString(KEY_DECOY_PIN_SALT, decoySalt)
            .apply()
    }

    fun getRealPinHash(context: Context): String? = getPrefs(context).getString(KEY_REAL_PIN_HASH, null)
    fun getRealPinSalt(context: Context): String? = getPrefs(context).getString(KEY_REAL_PIN_SALT, null)
    fun getDecoyPinHash(context: Context): String? = getPrefs(context).getString(KEY_DECOY_PIN_HASH, null)
    fun getDecoyPinSalt(context: Context): String? = getPrefs(context).getString(KEY_DECOY_PIN_SALT, null)

    fun getConsecutiveFailedAttempts(context: Context): Int =
        getPrefs(context).getInt(KEY_CONSECUTIVE_FAILED, 0)

    fun setConsecutiveFailedAttempts(context: Context, count: Int) {
        getPrefs(context).edit().putInt(KEY_CONSECUTIVE_FAILED, count).apply()
    }

    fun getTotalFailedAttempts(context: Context): Int =
        getPrefs(context).getInt(KEY_TOTAL_FAILED, 0)

    fun setTotalFailedAttempts(context: Context, count: Int) {
        getPrefs(context).edit().putInt(KEY_TOTAL_FAILED, count).apply()
    }

    fun getLockoutUntil(context: Context): Long =
        getPrefs(context).getLong(KEY_LOCKOUT_UNTIL, 0L)

    fun setLockoutUntil(context: Context, timestampMs: Long) {
        getPrefs(context).edit().putLong(KEY_LOCKOUT_UNTIL, timestampMs).apply()
    }

    fun resetFailedAttempts(context: Context) {
        getPrefs(context).edit()
            .putInt(KEY_CONSECUTIVE_FAILED, 0)
            .putInt(KEY_TOTAL_FAILED, 0)
            .putLong(KEY_LOCKOUT_UNTIL, 0L)
            .apply()
    }

    fun clearAllPins(context: Context) {
        getPrefs(context).edit()
            .remove(KEY_REAL_PIN_HASH)
            .remove(KEY_REAL_PIN_SALT)
            .remove(KEY_DECOY_PIN_HASH)
            .remove(KEY_DECOY_PIN_SALT)
            .remove(KEY_CONSECUTIVE_FAILED)
            .remove(KEY_TOTAL_FAILED)
            .remove(KEY_LOCKOUT_UNTIL)
            .apply()
    }
}
