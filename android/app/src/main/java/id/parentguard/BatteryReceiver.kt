package id.parentguard

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

/**
 * BroadcastReceiver untuk perubahan daya:
 * - ACTION_BATTERY_LOW: baterai turun ke ambang batas kritis
 * - ACTION_POWER_CONNECTED: pengisi daya tersambung
 * - ACTION_POWER_DISCONNECTED: pengisi daya dilepas
 */
class BatteryReceiver : BroadcastReceiver() {

    private val tag = "BatteryReceiver"

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        Log.i(tag, "Menerima broadcast daya: $action")

        when (action) {
            Intent.ACTION_BATTERY_LOW,
            Intent.ACTION_POWER_CONNECTED,
            Intent.ACTION_POWER_DISCONNECTED -> {
                BatteryHelper.reportBatteryStatusAsync(context)
            }
        }
    }
}

