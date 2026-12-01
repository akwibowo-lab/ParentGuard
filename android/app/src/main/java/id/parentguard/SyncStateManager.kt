package id.parentguard

import android.content.Context
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.Executors

/**
 * Sinkronisasi dua arah desired_state (server) <-> applied_state (HP anak).
 */
object SyncStateManager {
    private const val TAG = "SyncStateManager"
    private const val PREF_NAME = "pg_state"
    private const val KEY_SYNC_VERSION = "sync_version"
    private val executor = Executors.newSingleThreadExecutor()

    fun getSyncVersion(ctx: Context): Long =
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).getLong(KEY_SYNC_VERSION, 0L)

    fun setSyncVersion(ctx: Context, version: Long) {
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putLong(KEY_SYNC_VERSION, version)
            .apply()
    }

    fun syncLocalChangeAsync(ctx: Context) {
        val appCtx = ctx.applicationContext
        executor.execute { syncWithServer(appCtx, "device_local") }
    }

    fun syncWithServer(ctx: Context, source: String = "sync"): Boolean {
        if (SecureStorage.getDeviceToken(ctx).isBlank()) return false

        val policy = PolicyManager(ctx)
        val webFilter = WebFilterManager(ctx)
        val localLocked = policy.savedLocked().toList()
        val version = getSyncVersion(ctx)

        val appliedState = JSONObject().apply {
            put("locked_packages", JSONArray(localLocked))
            put("device_locked", policy.isRemoteDeviceLocked())
            put("usb_debugging_locked", policy.isUsbDebuggingLocked())
            put("web_filter", webFilter.currentAppliedSummary())
            put("school_time_active", SchoolTimeManager.isActive(ctx))
            put("school_time_until", SchoolTimeManager.getActiveWindowEndMs(ctx))
        }

        val payload = JSONObject().apply {
            put("applied_version", version)
            put("source", source)
            put("applied_state", appliedState)
            put("local_locked_packages", JSONArray(localLocked))
            put("app_version_code", BuildConfig.VERSION_CODE)
            put("app_version_name", BuildConfig.VERSION_NAME)
        }

        val rawResponse = ApiClient.postForResponse(ctx, "/device/sync", payload) ?: return false
        BatteryHelper.reportBatteryStatus(ctx)
        return try {
            val res = JSONObject(rawResponse)
            val desiredVersion = res.optLong("desired_version", version)
            val desiredState = res.optJSONObject("desired_state") ?: return false

            reconcileLockedPackages(policy, desiredState.optJSONArray("locked_packages"))
            val desiredDeviceLocked = desiredState.optBoolean("device_locked", false)
            if (desiredDeviceLocked != policy.isRemoteDeviceLocked()) {
                val suppressedByParentPin = desiredDeviceLocked && desiredVersion <= policy.getUnlockedAtDesiredVersion()
                if (!suppressedByParentPin) {
                    policy.setRemoteDeviceLocked(desiredDeviceLocked)
                    if (desiredDeviceLocked) {
                        DeviceLockActivity.launch(ctx)
                    }
                }
            }
            desiredState.optJSONObject("web_filter")?.let { wfJson ->
                webFilter.applyConfig(WebFilterManager.fromJson(wfJson), policy)
            }
            desiredState.optJSONObject("school_time")?.let { stJson ->
                SchoolTimeManager.applyRemoteConfig(ctx, stJson)
            }
            try {
                val remoteDowntimes = ApiClient.getDowntimes(ctx)
                if (remoteDowntimes != null) {
                    val downtimeManager = DowntimeManager(ctx)
                    downtimeManager.saveSchedules(remoteDowntimes)
                    downtimeManager.evaluateAndEnforce(policy)
                    TimeLimitAlarmReceiver.scheduleNextIfNeeded(ctx)
                }
            } catch (e: Exception) {
                Log.w(TAG, "Gagal sinkronisasi downtime saat sync: ${e.message}")
            }
            desiredState.optJSONObject("frp")?.let { frpJson ->
                val enabled = frpJson.optBoolean("enabled", false)
                val accArr = frpJson.optJSONArray("accounts")
                val accounts = mutableListOf<String>()
                if (accArr != null) {
                    for (i in 0 until accArr.length()) {
                        accArr.optString(i, "").trim().takeIf { it.isNotEmpty() }?.let { accounts.add(it) }
                    }
                }
                policy.setFactoryResetProtection(enabled, accounts)
            }
            setSyncVersion(ctx, desiredVersion)

            // Jika HP baru saja menerapkan versi lebih baru dari server, kirim konfirmasi applied_state terbaru
            if (desiredVersion > version) {
                val updatedApplied = JSONObject().apply {
                    put("locked_packages", JSONArray(policy.savedLocked().toList()))
                    put("device_locked", policy.isRemoteDeviceLocked())
                    put("usb_debugging_locked", policy.isUsbDebuggingLocked())
                    put("web_filter", webFilter.currentAppliedSummary())
                }
                val confirmPayload = JSONObject().apply {
                    put("applied_version", desiredVersion)
                    put("source", "sync")
                    put("applied_state", updatedApplied)
                }
                ApiClient.postForResponse(ctx, "/device/sync", confirmPayload)
            }
            true
        } catch (e: Exception) {
            Log.e(TAG, "Gagal parse respons sync: ${e.message}")
            false
        }
    }

    private fun reconcileLockedPackages(policy: PolicyManager, desiredArr: JSONArray?) {
        if (desiredArr == null) return
        val desiredSet = HashSet<String>()
        for (i in 0 until desiredArr.length()) {
            val pkg = desiredArr.optString(i, "").trim()
            if (pkg.isNotEmpty()) desiredSet.add(pkg)
        }
        val currentSet = policy.savedLocked()
        for (pkg in desiredSet) {
            if (!currentSet.contains(pkg)) {
                policy.setAppLocked(pkg, true)
            }
        }
        for (pkg in currentSet) {
            if (!desiredSet.contains(pkg)) {
                policy.setAppLocked(pkg, false)
            }
        }
    }
}
