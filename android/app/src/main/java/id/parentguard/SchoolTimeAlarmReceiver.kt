package id.parentguard

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Menerima alarm eksak mulai/akhir School Time agar jadwal tetap berjalan meski app tertutup atau server mati.
 */
class SchoolTimeAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        SchoolTimeManager.evaluateAndApply(context.applicationContext)
    }
}
