package id.parentguard

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PowerManager
import android.util.Log
import java.util.concurrent.TimeUnit

/**
 * Alarm periodik ringan (1 menit saat layar menyala & ada aturan batas waktu)
 * agar evaluasi timer tetap berjalan walau proses app dibekukan oleh OS/One UI.
 */
class TimeLimitAlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val appCtx = context.applicationContext
        val pm = appCtx.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val hasActiveTimers = TimeLimitManager(appCtx).getRules().isNotEmpty() ||
            DowntimeManager(appCtx).getSchedules().isNotEmpty()
        if (pm?.isInteractive == true && hasActiveTimers) {
            TimeLimitWorker.runNow(appCtx)
            scheduleNextIfNeeded(appCtx)
        } else {
            cancel(appCtx)
        }
    }

    companion object {
        private const val TAG = "TimeLimitAlarm"
        private const val REQ_CODE = 4201
        private val INTERVAL_MS = TimeUnit.MINUTES.toMillis(1)

        private fun pendingIntent(ctx: Context): PendingIntent {
            val intent = Intent(ctx, TimeLimitAlarmReceiver::class.java)
            return PendingIntent.getBroadcast(
                ctx,
                REQ_CODE,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        fun scheduleNextIfNeeded(ctx: Context) {
            val appCtx = ctx.applicationContext
            val pm = appCtx.getSystemService(Context.POWER_SERVICE) as? PowerManager
            val hasActiveTimers = TimeLimitManager(appCtx).getRules().isNotEmpty() ||
                DowntimeManager(appCtx).getSchedules().isNotEmpty()
            if (pm?.isInteractive != true || !hasActiveTimers) {
                cancel(appCtx)
                return
            }

            val am = appCtx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            val triggerAt = System.currentTimeMillis() + INTERVAL_MS
            val pi = pendingIntent(appCtx)
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !am.canScheduleExactAlarms()) {
                    am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
                } else {
                    am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
                }
            } catch (e: SecurityException) {
                Log.w(TAG, "Exact alarm ditolak, fallback setAndAllowWhileIdle: ${e.message}")
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
            }
        }

        fun cancel(ctx: Context) {
            val am = ctx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            am.cancel(pendingIntent(ctx))
        }
    }
}
