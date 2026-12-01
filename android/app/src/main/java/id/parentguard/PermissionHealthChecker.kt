package id.parentguard

import android.Manifest
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import androidx.core.content.ContextCompat
import org.json.JSONObject

data class PermissionHealthStatus(
    val deviceOwner: Boolean,
    val usageStats: Boolean,
    val location: Boolean,
    val batteryOptimizationIgnored: Boolean,
    val alwaysOnVpn: Boolean,
) {
    val coreHealthyCount: Int
        get() = listOf(deviceOwner, usageStats, location, batteryOptimizationIgnored).count { it }

    val coreTotalCount: Int
        get() = 4

    val allCoreHealthy: Boolean
        get() = coreHealthyCount == coreTotalCount

    fun toMap(): Map<String, Boolean> = mapOf(
        "device_owner" to deviceOwner,
        "usage_stats" to usageStats,
        "location" to location,
        "battery_optimization" to batteryOptimizationIgnored,
        "always_on_vpn" to alwaysOnVpn,
    )

    fun toJson(): JSONObject = JSONObject().apply {
        toMap().forEach { (k, v) -> put(k, v) }
    }
}

/**
 * Mengumpulkan status kesehatan izin kritis perangkat anak untuk dilaporkan ke backend.
 */
object PermissionHealthChecker {
    fun collect(ctx: Context): PermissionHealthStatus {
        val dpm = ctx.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
        val isDeviceOwner = dpm?.isDeviceOwnerApp(ctx.packageName) == true
        val hasUsageStats = TimeLimitManager.hasUsageStatsPermission(ctx)
        val hasLocation = ContextCompat.checkSelfPermission(
            ctx,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        val pm = ctx.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val batteryIgnored = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            pm?.isIgnoringBatteryOptimizations(ctx.packageName) == true
        } else {
            true
        }

        val alwaysOnVpn = if (isDeviceOwner && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            try {
                val admin = ComponentName(ctx, AdminReceiver::class.java)
                !dpm?.getAlwaysOnVpnPackage(admin).isNullOrBlank()
            } catch (_: Exception) {
                false
            }
        } else {
            false
        }

        return PermissionHealthStatus(
            deviceOwner = isDeviceOwner,
            usageStats = hasUsageStats,
            location = hasLocation,
            batteryOptimizationIgnored = batteryIgnored,
            alwaysOnVpn = alwaysOnVpn,
        )
    }

    fun collectJson(ctx: Context): JSONObject = collect(ctx).toJson()
}
