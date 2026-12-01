package id.parentguard

import android.content.Context

/**
 * Abstraksi pengontrol kebijakan:
 * - RealPolicyController memanggil PolicyManager sungguhan (DevicePolicyManager Android).
 * - DecoyPolicyController hanya menyimpan status ke penyimpanan terpisah ("pg_decoy_state")
 *   tanpa pernah menyentuh DevicePolicyManager atau sistem keamanan perangkat.
 */
interface PolicyController {
    val isDecoy: Boolean
    fun isDeviceOwner(): Boolean
    fun getLockedPackages(): Set<String>
    fun setAppLocked(packageName: String, locked: Boolean): Boolean
    fun getActiveTimeLimitMinutes(packageName: String): Int?
    fun setAppTimeLimit(packageName: String, minutes: Int?)
    fun lockDeviceNow(): Boolean
    fun applyBaseline(): Boolean
    fun getFailedPinAttempts(): Int
    fun resetFailedPinAttempts()
    fun setPrivateDns(mode: String = PolicyManager.DNS_MODE_SPECIFIED, host: String? = null): Boolean
    fun getPrivateDnsHost(): String?
    fun getPrivateDnsMode(): String
    fun isPaired(): Boolean
    fun getPairingStatusText(): String
    fun getPairingToken(): String
    fun getServerUrl(): String
    fun savePairing(token: String, serverUrl: String): Boolean
    fun getLastSyncText(): String
    fun testConnection(customUrl: String? = null, customToken: String? = null): ConnectionTestResult
    fun sendTestPinAlert(): Boolean
    fun isUsbDebuggingLocked(): Boolean
    fun setUsbDebuggingLocked(locked: Boolean): Boolean
    fun isAccountsLocked(): Boolean
    fun setAccountsLocked(locked: Boolean): Boolean
    fun getWebFilterSummary(): String?
}

class RealPolicyController(private val context: Context) : PolicyController {
    private val policyManager = PolicyManager(context)

    override val isDecoy: Boolean = false

    override fun isDeviceOwner(): Boolean = policyManager.isOwner()

    override fun getLockedPackages(): Set<String> = policyManager.savedLocked()

    override fun setAppLocked(packageName: String, locked: Boolean): Boolean {
        val ok = policyManager.setAppLocked(packageName, locked)
        if (ok) {
            val tlm = TimeLimitManager(context)
            if (locked) {
                tlm.pauseLimitForBlock(packageName)
            } else {
                tlm.restoreLimitAfterUnblock(packageName)
            }
        }
        return ok
    }

    override fun getActiveTimeLimitMinutes(packageName: String): Int? =
        TimeLimitManager(context).getActiveLimitMinutes(packageName)

    override fun setAppTimeLimit(packageName: String, minutes: Int?) {
        val tlm = TimeLimitManager(context)
        if (minutes != null && minutes > 0) {
            policyManager.setAppLocked(packageName, false)
            tlm.upsertLimit(packageName, minutes)
        } else {
            tlm.removeLimit(packageName)
        }
    }

    override fun lockDeviceNow(): Boolean = policyManager.lockDeviceNow()

    override fun applyBaseline(): Boolean {
        policyManager.applyBaseline()
        return true
    }

    override fun getFailedPinAttempts(): Int = SecureStorage.getTotalFailedAttempts(context)

    override fun resetFailedPinAttempts() {
        SecureStorage.setTotalFailedAttempts(context, 0)
    }

    override fun setPrivateDns(mode: String, host: String?): Boolean =
        policyManager.setPrivateDns(mode, host)

    override fun getPrivateDnsHost(): String? = policyManager.savedDnsHost()

    override fun getPrivateDnsMode(): String = policyManager.savedDnsMode()

    override fun isPaired(): Boolean = SecureStorage.getDeviceToken(context).isNotBlank()

    override fun getPairingStatusText(): String {
        return if (isPaired()) {
            "Terhubung ke ParentGuard Cloud"
        } else {
            "Belum Terhubung (Menunggu QR / Kode Pairing)"
        }
    }

    override fun getPairingToken(): String = ""

    override fun getServerUrl(): String =
        SecureStorage.getServerUrl(context).ifBlank { ApiClient.DEFAULT_BASE_URL }

    override fun savePairing(token: String, serverUrl: String): Boolean {
        return ApiClient.exchangePairingCode(context, token, serverUrl.ifBlank { null }).ok
    }

    override fun getLastSyncText(): String {
        val ts = SecureStorage.getLastSyncAt(context)
        if (ts <= 0L) return "Belum pernah sinkron"
        val diffMinutes = ((System.currentTimeMillis() - ts) / 60_000L).coerceAtLeast(0L)
        val clock = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date(ts))
        return when {
            diffMinutes < 1L -> "Baru saja ($clock)"
            diffMinutes < 60L -> "$diffMinutes mnt lalu ($clock)"
            else -> java.text.SimpleDateFormat("dd MMM HH:mm", java.util.Locale.getDefault()).format(java.util.Date(ts))
        }
    }

    override fun testConnection(customUrl: String?, customToken: String?): ConnectionTestResult =
        ApiClient.testConnection(context, customUrl, customToken)

    override fun sendTestPinAlert(): Boolean {
        return ApiClient.sendAlert(
            context,
            "pin_lockout",
            "Uji coba manual peringatan keamanan PIN Lockout dari perangkat anak",
            org.json.JSONObject().put("test", true)
        )
    }

    override fun isUsbDebuggingLocked(): Boolean = policyManager.isUsbDebuggingLocked()

    override fun setUsbDebuggingLocked(locked: Boolean): Boolean =
        policyManager.setUsbDebuggingLocked(locked)

    override fun isAccountsLocked(): Boolean = policyManager.isAccountsLocked()

    override fun setAccountsLocked(locked: Boolean): Boolean =
        policyManager.setAccountsLocked(locked)

    override fun getWebFilterSummary(): String? {
        val cfg = WebFilterManager(context).getSavedConfig()
        return when (cfg.mode) {
            WebFilterConfig.MODE_BLOCK -> "Blokir ${cfg.domains.size} situs"
            WebFilterConfig.MODE_ALLOW -> "Whitelist ${cfg.domains.size} situs"
            else -> null
        }
    }
}

class DecoyPolicyController(private val context: Context) : PolicyController {
    private val prefs = context.getSharedPreferences("pg_decoy_state", Context.MODE_PRIVATE)

    override val isDecoy: Boolean = true

    // Decoy dashboard selalu menampilkan status aktif agar anak yakin dashboard ini nyata
    override fun isDeviceOwner(): Boolean = true

    override fun getLockedPackages(): Set<String> {
        if (!prefs.getBoolean("decoy_locked_initialized", false)) {
            val realLocked = context.getSharedPreferences("pg_state", Context.MODE_PRIVATE)
                .getStringSet("locked", emptySet()) ?: emptySet()
            prefs.edit()
                .putStringSet("decoy_locked", realLocked.toSet())
                .putBoolean("decoy_locked_initialized", true)
                .apply()
            return realLocked.toSet()
        }
        return prefs.getStringSet("decoy_locked", emptySet()) ?: emptySet()
    }

    override fun setAppLocked(packageName: String, locked: Boolean): Boolean {
        val current = getLockedPackages().toMutableSet()
        if (locked) {
            current.add(packageName)
            val activeMin = prefs.getInt("decoy_limit_$packageName", 0)
            if (activeMin > 0) {
                prefs.edit()
                    .remove("decoy_limit_$packageName")
                    .putInt("decoy_paused_limit_$packageName", activeMin)
                    .apply()
            }
        } else {
            current.remove(packageName)
            val pausedMin = prefs.getInt("decoy_paused_limit_$packageName", 0)
            if (pausedMin > 0) {
                prefs.edit()
                    .remove("decoy_paused_limit_$packageName")
                    .putInt("decoy_limit_$packageName", pausedMin)
                    .apply()
            }
        }
        prefs.edit()
            .putStringSet("decoy_locked", current)
            .putBoolean("decoy_locked_initialized", true)
            .apply()
        return true
    }

    override fun getActiveTimeLimitMinutes(packageName: String): Int? {
        val v = prefs.getInt("decoy_limit_$packageName", 0)
        return if (v > 0) v else null
    }

    override fun setAppTimeLimit(packageName: String, minutes: Int?) {
        if (minutes != null && minutes > 0) {
            val current = getLockedPackages().toMutableSet()
            current.remove(packageName)
            prefs.edit()
                .putStringSet("decoy_locked", current)
                .putInt("decoy_limit_$packageName", minutes.coerceIn(1, 1440))
                .remove("decoy_paused_limit_$packageName")
                .apply()
        } else {
            prefs.edit()
                .remove("decoy_limit_$packageName")
                .remove("decoy_paused_limit_$packageName")
                .apply()
        }
    }

    override fun lockDeviceNow(): Boolean {
        // Dummy simulasi lock - tidak mengeksekusi DevicePolicyManager.lockNow()
        return true
    }

    override fun applyBaseline(): Boolean {
        // Dummy simulasi baseline
        return true
    }

    // Decoy dashboard selalu menampilkan 0 agar tidak membocorkan adanya percobaan salah
    override fun getFailedPinAttempts(): Int = 0

    override fun resetFailedPinAttempts() {
        // No-op: Decoy dashboard tidak boleh mengubah data keamanan riil
    }

    override fun setPrivateDns(mode: String, host: String?): Boolean {
        prefs.edit().putString("decoy_dns_mode", mode).putString("decoy_dns_host", host).apply()
        return true
    }

    override fun getPrivateDnsHost(): String? = prefs.getString("decoy_dns_host", null)

    override fun getPrivateDnsMode(): String =
        prefs.getString("decoy_dns_mode", PolicyManager.DNS_MODE_OPPORTUNISTIC) ?: PolicyManager.DNS_MODE_OPPORTUNISTIC

    override fun isPaired(): Boolean = true

    override fun getPairingStatusText(): String = "Terhubung (Token: pg_decoy_xxxx...)"

    override fun getPairingToken(): String = prefs.getString("decoy_token", "pg_decoy_sample_token") ?: ""

    override fun getServerUrl(): String = prefs.getString("decoy_server_url", ApiClient.DEFAULT_BASE_URL) ?: ApiClient.DEFAULT_BASE_URL

    override fun savePairing(token: String, serverUrl: String): Boolean {
        prefs.edit().putString("decoy_token", token.trim()).putString("decoy_server_url", serverUrl.trim()).apply()
        return true
    }

    override fun getLastSyncText(): String {
        val clock = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date())
        return "Baru saja ($clock)"
    }

    override fun testConnection(customUrl: String?, customToken: String?): ConnectionTestResult =
        ConnectionTestResult(true, 200, 118L, "Terhubung ke server")

    override fun sendTestPinAlert(): Boolean = true

    override fun isUsbDebuggingLocked(): Boolean = prefs.getBoolean("decoy_usb_debugging_locked", true)

    override fun setUsbDebuggingLocked(locked: Boolean): Boolean {
        prefs.edit().putBoolean("decoy_usb_debugging_locked", locked).apply()
        return true
    }

    override fun isAccountsLocked(): Boolean = prefs.getBoolean("decoy_accounts_locked", true)

    override fun setAccountsLocked(locked: Boolean): Boolean {
        prefs.edit().putBoolean("decoy_accounts_locked", locked).apply()
        return true
    }

    override fun getWebFilterSummary(): String? = null
}
