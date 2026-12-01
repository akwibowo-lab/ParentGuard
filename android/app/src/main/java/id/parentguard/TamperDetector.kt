package id.parentguard

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.location.Location
import android.os.Build
import android.os.UserManager
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject

data class TamperCheckResult(
    val isCompromised: Boolean,
    val violations: List<String>,
    val autoRemedied: Boolean
)

object TamperDetector {
    private const val TAG = "TamperDetector"

    val REQUIRED_BASE_RESTRICTIONS = listOf(
        UserManager.DISALLOW_FACTORY_RESET,
        UserManager.DISALLOW_SAFE_BOOT,
        UserManager.DISALLOW_ADD_USER,
        UserManager.DISALLOW_REMOVE_USER,
        UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES,
        UserManager.DISALLOW_UNINSTALL_APPS,
        UserManager.DISALLOW_APPS_CONTROL,
        UserManager.DISALLOW_CONFIG_VPN
    )

    fun checkIntegrity(
        context: Context,
        autoRemedy: Boolean = true,
        notifyServer: Boolean = true
    ): TamperCheckResult {
        val violations = mutableListOf<String>()
        val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
        val admin = ComponentName(context, AdminReceiver::class.java)
        val userManager = context.getSystemService(Context.USER_SERVICE) as? UserManager

        val isOwner = dpm?.isDeviceOwnerApp(context.packageName) ?: false
        if (!isOwner) {
            violations.add("not_device_owner")
        }

        val isAdminActive = dpm?.isAdminActive(admin) ?: false
        if (!isAdminActive) {
            violations.add("admin_not_active")
        }

        if (dpm != null && isOwner) {
            try {
                if (!dpm.isUninstallBlocked(admin, context.packageName)) {
                    violations.add("uninstall_not_blocked")
                }
            } catch (e: Exception) {
                Log.w(TAG, "Gagal memeriksa status blokir uninstall: ${e.message}")
            }
        }

        if (userManager != null) {
            val userRestrictions = userManager.userRestrictions
            for (restriction in REQUIRED_BASE_RESTRICTIONS) {
                if (!userRestrictions.getBoolean(restriction, false)) {
                    violations.add("restriction_missing:$restriction")
                }
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                if (!userRestrictions.getBoolean(UserManager.DISALLOW_CONFIG_DATE_TIME, false)) {
                    violations.add("restriction_missing:${UserManager.DISALLOW_CONFIG_DATE_TIME}")
                }
            }

            val policyManager = PolicyManager(context)
            if (policyManager.isUsbDebuggingLocked()) {
                if (!userRestrictions.getBoolean(UserManager.DISALLOW_DEBUGGING_FEATURES, false)) {
                    violations.add("restriction_missing:${UserManager.DISALLOW_DEBUGGING_FEATURES}")
                }
            }
            if (policyManager.isAccountsLocked()) {
                if (!userRestrictions.getBoolean(UserManager.DISALLOW_MODIFY_ACCOUNTS, false)) {
                    violations.add("restriction_missing:${UserManager.DISALLOW_MODIFY_ACCOUNTS}")
                }
            }
        }

        val isCompromised = violations.isNotEmpty()
        var autoRemedied = false

        if (isCompromised && autoRemedy && isOwner) {
            try {
                Log.w(TAG, "Integritas terganggu (${violations.size} pelanggaran). Melakukan auto-remedy baseline...")
                PolicyManager(context).applyBaseline()
                autoRemedied = true
            } catch (e: Exception) {
                Log.e(TAG, "Gagal melakukan auto-remedy: ${e.message}")
            }
        }

        if (isCompromised && notifyServer) {
            try {
                val details = JSONObject().apply {
                    put("violations", JSONArray(violations))
                    put("auto_remedied", autoRemedied)
                }
                ApiClient.sendAlertAsync(
                    context,
                    "tamper_detected",
                    "Pelanggaran integritas kebijakan terdeteksi: ${violations.joinToString(", ")}",
                    details
                )
            } catch (e: Exception) {
                Log.e(TAG, "Gagal mengirim alert tamper_detected: ${e.message}")
            }
        }

        return TamperCheckResult(
            isCompromised = isCompromised,
            violations = violations,
            autoRemedied = autoRemedied
        )
    }

    fun isLocationMocked(location: Location): Boolean {
        if (location.provider.equals("mock", ignoreCase = true) ||
            location.provider.equals("fake_gps", ignoreCase = true) ||
            location.extras?.getBoolean("mockLocation", false) == true
        ) {
            return true
        }
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            location.isMock
        } else {
            @Suppress("DEPRECATION")
            location.isFromMockProvider
        }
    }

    fun checkMockLocation(context: Context, location: Location): Boolean {
        if (isLocationMocked(location)) {
            Log.w(TAG, "Mock location terdeteksi dari provider ${location.provider}")
            val details = JSONObject().apply {
                put("violation", "mock_location")
                put("provider", location.provider)
                put("latitude", location.latitude)
                put("longitude", location.longitude)
            }
            ApiClient.sendAlertAsync(
                context,
                "tamper_detected",
                "Penggunaan lokasi tiruan (Fake GPS / Mock Location) terdeteksi pada perangkat anak",
                details
            )
            return true
        }
        return false
    }
}
