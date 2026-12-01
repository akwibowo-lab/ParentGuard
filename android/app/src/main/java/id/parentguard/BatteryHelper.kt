package id.parentguard

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.util.Log
import org.json.JSONObject
import java.util.concurrent.Executors

data class BatteryStatus(
    val level: Int,
    val isCharging: Boolean,
    val plugged: Int
)

/**
 * Helper untuk monitoring level baterai & status pengisian daya anak.
 * Mendeteksi baterai lemah (<15%) dan mengirimkan alert dengan mekanisme throttling 30 menit.
 */
object BatteryHelper {
    private const val TAG = "BatteryHelper"
    private const val PREFS_NAME = "pg_state"
    private const val KEY_LAST_ALERT_TIME = "last_low_battery_alert_time"
    private const val KEY_LAST_ALERT_LEVEL = "last_low_battery_alert_level"

    const val CRITICAL_BATTERY_THRESHOLD = 15
    const val THROTTLE_COOLDOWN_MS = 30 * 60 * 1000L // 30 menit

    private val executor = Executors.newSingleThreadExecutor()

    fun getBatteryStatus(context: Context): BatteryStatus {
        val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        val intent = context.registerReceiver(null, filter)

        val rawLevel = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val level = if (rawLevel >= 0 && scale > 0) {
            (rawLevel * 100) / scale
        } else {
            -1
        }

        val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                status == BatteryManager.BATTERY_STATUS_FULL

        val plugged = intent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, -1) ?: -1

        return BatteryStatus(
            level = level,
            isCharging = isCharging,
            plugged = plugged
        )
    }

    fun reportBatteryStatus(context: Context): Boolean {
        val status = getBatteryStatus(context)
        if (status.level < 0) {
            Log.w(TAG, "Tidak dapat membaca level baterai saat ini")
            return false
        }

        val (networkType, networkDetail) = getNetworkDetail(context)
        val permissionHealth = PermissionHealthChecker.collectJson(context)
        Log.i(TAG, "Melaporkan status baterai: ${status.level}%, isCharging=${status.isCharging}, net=$networkType ($networkDetail)")
        val reported = ApiClient.sendBatteryStatus(
            context,
            status.level,
            status.isCharging,
            networkType,
            networkDetail,
            permissionHealth
        )

        checkAndSendAlertIfNeeded(context, status)

        return reported
    }

    fun reportBatteryStatusAsync(context: Context, onComplete: ((Boolean) -> Unit)? = null) {
        executor.execute {
            val ok = reportBatteryStatus(context)
            onComplete?.invoke(ok)
        }
    }

    fun checkAndSendAlertIfNeeded(context: Context, status: BatteryStatus): Boolean {
        if (status.level in 0..CRITICAL_BATTERY_THRESHOLD && !status.isCharging) {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val lastTime = prefs.getLong(KEY_LAST_ALERT_TIME, 0L)
            val now = System.currentTimeMillis()

            if (now - lastTime >= THROTTLE_COOLDOWN_MS) {
                Log.w(TAG, "Baterai kritis (${status.level}%), mengirim alert low_battery...")
                val details = JSONObject().apply {
                    put("battery_level", status.level)
                    put("is_charging", false)
                    put("plugged", status.plugged)
                }

                val ok = ApiClient.sendAlert(
                    context,
                    type = "low_battery",
                    message = "Baterai HP anak kritis (${status.level}%) dan tidak sedang diisi daya.",
                    details = details
                )

                if (ok) {
                    prefs.edit()
                        .putLong(KEY_LAST_ALERT_TIME, now)
                        .putInt(KEY_LAST_ALERT_LEVEL, status.level)
                        .apply()
                }
                return ok
            } else {
                Log.i(TAG, "Alert low_battery di-throttle (terakhir dikirim ${(now - lastTime) / 60000} menit lalu)")
            }
        }
        return false
    }

    fun getNetworkType(context: Context): String = getNetworkDetail(context).first

    @Suppress("DEPRECATION")
    fun getNetworkDetail(context: Context): Pair<String, String?> {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? android.net.ConnectivityManager
            ?: return "none" to null
        val active = cm.activeNetwork ?: return "none" to null
        val caps = cm.getNetworkCapabilities(active) ?: return "none" to null
        return when {
            caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) -> {
                var ssid: String? = null
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                    val info = caps.transportInfo as? android.net.wifi.WifiInfo
                    ssid = info?.ssid
                }
                if (ssid.isNullOrBlank() || ssid == "<unknown ssid>") {
                    try {
                        val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? android.net.wifi.WifiManager
                        ssid = wm?.connectionInfo?.ssid
                    } catch (_: Exception) {
                    }
                }
                val cleanSsid = ssid?.trim()?.removeSurrounding("\"")
                    ?.takeIf { it.isNotBlank() && it != "<unknown ssid>" }
                "wifi" to cleanSsid
            }
            caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_CELLULAR) -> {
                var strengthLabel: String? = null
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                    try {
                        val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as? android.telephony.TelephonyManager
                        val level = tm?.signalStrength?.level
                        strengthLabel = when (level) {
                            0, 1 -> "Lemah"
                            2 -> "Sedang"
                            3, 4 -> "Kuat"
                            else -> null
                        }
                    } catch (_: Exception) {
                    }
                }
                "cellular" to strengthLabel
            }
            caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_ETHERNET) -> "ethernet" to null
            else -> "none" to null
        }
    }
}

