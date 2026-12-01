package id.parentguard

import android.content.Context
import android.util.Base64
import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

enum class PinAuthResult {
    REAL,
    DECOY,
    INVALID,
    LOCKED_OUT
}

sealed class PinSetupResult {
    object Success : PinSetupResult()
    data class Error(val message: String) : PinSetupResult()
}

/**
 * Memverifikasi input PIN untuk membedakan akses ke Dashboard Asli vs Dashboard Palsu (Decoy).
 * Dilengkapi pengamanan PBKDF2-SHA256 (100.000 iterasi), salt acak 16-byte,
 * verifikasi constant-time tanpa short-circuit, dan proteksi lockout bertingkat.
 */
class PinAuthManager(
    private val context: Context,
    private val alertSender: ((type: String, message: String, details: JSONObject) -> Unit)? = null
) {
    private val onAlertTriggered = alertSender ?: { type, message, details ->
        ApiClient.sendAlertAsync(context, type, message, details)
    }

    fun isPinConfigured(): Boolean = SecureStorage.isPinConfigured(context)

    fun getRemainingLockoutSeconds(): Long {
        val until = SecureStorage.getLockoutUntil(context)
        val diff = until - System.currentTimeMillis()
        return if (diff > 0) (diff + 999) / 1000L else 0L
    }

    fun setupPins(
        realPin: String,
        confirmReal: String,
        decoyPin: String,
        confirmDecoy: String
    ): PinSetupResult {
        if (isPinConfigured()) {
            return PinSetupResult.Error("Setup ditolak: PIN sudah pernah dikonfigurasi.")
        }
        return validateAndSavePins(realPin, confirmReal, decoyPin, confirmDecoy)
    }

    fun changePins(
        newRealPin: String,
        confirmNewReal: String,
        newDecoyPin: String,
        confirmNewDecoy: String
    ): PinSetupResult {
        return validateAndSavePins(newRealPin, confirmNewReal, newDecoyPin, confirmNewDecoy)
    }

    private fun validateAndSavePins(
        realPin: String,
        confirmReal: String,
        decoyPin: String,
        confirmDecoy: String
    ): PinSetupResult {
        val trimmedReal = realPin.trim()
        val trimmedConfirmReal = confirmReal.trim()
        val trimmedDecoy = decoyPin.trim()
        val trimmedConfirmDecoy = confirmDecoy.trim()

        if (trimmedReal.length != REAL_PIN_LENGTH || !trimmedReal.all { it.isDigit() }) {
            return PinSetupResult.Error("PIN asli harus tepat 7 digit angka.")
        }
        if (trimmedReal != trimmedConfirmReal) {
            return PinSetupResult.Error("Konfirmasi PIN asli tidak cocok.")
        }
        if (trimmedDecoy.length != DECOY_PIN_LENGTH || !trimmedDecoy.all { it.isDigit() }) {
            return PinSetupResult.Error("PIN decoy harus tepat 6 digit angka.")
        }
        if (trimmedDecoy != trimmedConfirmDecoy) {
            return PinSetupResult.Error("Konfirmasi PIN decoy tidak cocok.")
        }
        if (trimmedReal == trimmedDecoy) {
            return PinSetupResult.Error("PIN asli dan PIN decoy harus berbeda.")
        }

        val rng = SecureRandom()
        val realSaltBytes = ByteArray(SALT_LENGTH).also { rng.nextBytes(it) }
        val decoySaltBytes = ByteArray(SALT_LENGTH).also { rng.nextBytes(it) }

        val realHashBytes = hashPin(trimmedReal, realSaltBytes)
        val decoyHashBytes = hashPin(trimmedDecoy, decoySaltBytes)

        SecureStorage.savePinCredentials(
            context,
            realHash = Base64.encodeToString(realHashBytes, Base64.NO_WRAP),
            realSalt = Base64.encodeToString(realSaltBytes, Base64.NO_WRAP),
            decoyHash = Base64.encodeToString(decoyHashBytes, Base64.NO_WRAP),
            decoySalt = Base64.encodeToString(decoySaltBytes, Base64.NO_WRAP)
        )
        SecureStorage.setConsecutiveFailedAttempts(context, 0)
        SecureStorage.setLockoutUntil(context, 0L)

        return PinSetupResult.Success
    }

    fun authenticate(inputPin: String): PinAuthResult {
        val now = System.currentTimeMillis()
        val lockoutUntil = SecureStorage.getLockoutUntil(context)
        if (lockoutUntil > now) {
            return PinAuthResult.LOCKED_OUT
        }

        val trimmed = inputPin.trim()
        val realSaltStr = SecureStorage.getRealPinSalt(context)
        val realHashStr = SecureStorage.getRealPinHash(context)
        val decoySaltStr = SecureStorage.getDecoyPinSalt(context)
        val decoyHashStr = SecureStorage.getDecoyPinHash(context)

        val hasValidConfig = !realSaltStr.isNullOrEmpty() &&
            !realHashStr.isNullOrEmpty() &&
            !decoySaltStr.isNullOrEmpty() &&
            !decoyHashStr.isNullOrEmpty()

        // Hitung kedua hash tanpa short-circuit untuk constant-time resistance
        val realSaltBytes = if (hasValidConfig) Base64.decode(realSaltStr, Base64.NO_WRAP) else DUMMY_SALT
        val decoySaltBytes = if (hasValidConfig) Base64.decode(decoySaltStr, Base64.NO_WRAP) else DUMMY_SALT

        val computedReal = hashPin(trimmed, realSaltBytes)
        val computedDecoy = hashPin(trimmed, decoySaltBytes)

        val storedReal = if (hasValidConfig) Base64.decode(realHashStr, Base64.NO_WRAP) else DUMMY_HASH
        val storedDecoy = if (hasValidConfig) Base64.decode(decoyHashStr, Base64.NO_WRAP) else DUMMY_HASH

        val isRealMatch = MessageDigest.isEqual(computedReal, storedReal) && hasValidConfig
        val isDecoyMatch = MessageDigest.isEqual(computedDecoy, storedDecoy) && hasValidConfig

        return when {
            isRealMatch -> {
                SecureStorage.setConsecutiveFailedAttempts(context, 0)
                SecureStorage.setLockoutUntil(context, 0L)
                PinAuthResult.REAL
            }
            isDecoyMatch -> {
                SecureStorage.setConsecutiveFailedAttempts(context, 0)
                SecureStorage.setLockoutUntil(context, 0L)
                val details = JSONObject().apply {
                    put("timestamp_ms", now)
                }
                onAlertTriggered(
                    "decoy_login",
                    "PIN umpan (decoy) digunakan untuk membuka dashboard di HP anak.",
                    details
                )
                PinAuthResult.DECOY
            }
            else -> {
                val consecutiveFails = SecureStorage.getConsecutiveFailedAttempts(context) + 1
                SecureStorage.setConsecutiveFailedAttempts(context, consecutiveFails)

                val totalFails = SecureStorage.getTotalFailedAttempts(context) + 1
                SecureStorage.setTotalFailedAttempts(context, totalFails)

                if (consecutiveFails >= LOCKOUT_THRESHOLD) {
                    val exponent = consecutiveFails - LOCKOUT_THRESHOLD
                    val durationSec = if (exponent >= 7) {
                        MAX_LOCKOUT_SECONDS
                    } else {
                        minOf(BASE_LOCKOUT_SECONDS * (1L shl exponent), MAX_LOCKOUT_SECONDS)
                    }
                    SecureStorage.setLockoutUntil(context, now + durationSec * 1000L)

                    val details = JSONObject().apply {
                        put("consecutive_fails", consecutiveFails)
                        put("lockout_seconds", durationSec)
                        put("total_fails", totalFails)
                    }
                    val alertMessage = "Percobaan PIN salah berulang ($consecutiveFails kali). Lockout $durationSec detik."
                    onAlertTriggered("pin_lockout", alertMessage, details)

                    PinAuthResult.LOCKED_OUT
                } else {
                    PinAuthResult.INVALID
                }
            }
        }
    }

    private fun hashPin(pin: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(pin.toCharArray(), salt, ITERATIONS, KEY_LENGTH_BITS)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        return factory.generateSecret(spec).encoded
    }

    companion object {
        const val REAL_PIN_LENGTH = 7
        const val DECOY_PIN_LENGTH = 6
        const val PIN_LENGTH = REAL_PIN_LENGTH
        const val ITERATIONS = 100_000
        const val KEY_LENGTH_BITS = 256
        const val SALT_LENGTH = 16
        const val LOCKOUT_THRESHOLD = 5
        const val BASE_LOCKOUT_SECONDS = 30L
        const val MAX_LOCKOUT_SECONDS = 3600L

        private val DUMMY_SALT = ByteArray(SALT_LENGTH)
        private val DUMMY_HASH = ByteArray(KEY_LENGTH_BITS / 8)
    }
}
