package id.parentguard

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import java.util.concurrent.TimeUnit

/**
 * Memicu evaluasi & pengiriman sisa waktu aplikasi berbatas tiap 5 menit saat layar menyala.
 */
object ScreenTimeMonitor {
    private val intervalMs = TimeUnit.MINUTES.toMillis(5)
    private val handler = Handler(Looper.getMainLooper())
    private var initialized = false
    private var appCtx: Context? = null

    private val tick = object : Runnable {
        override fun run() {
            val ctx = appCtx ?: return
            val pm = ctx.getSystemService(Context.POWER_SERVICE) as? PowerManager
            if (pm?.isInteractive == true) {
                TimeLimitWorker.runNow(ctx)
                handler.postDelayed(this, intervalMs)
            }
        }
    }

    fun start(ctx: Context) {
        if (initialized) return
        initialized = true
        appCtx = ctx.applicationContext

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
        }
        appCtx?.registerReceiver(object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                when (intent?.action) {
                    Intent.ACTION_SCREEN_ON -> scheduleNext(triggerNow = true)
                    Intent.ACTION_SCREEN_OFF -> {
                        handler.removeCallbacks(tick)
                        appCtx?.let { TimeLimitAlarmReceiver.cancel(it) }
                    }
                }
            }
        }, filter)

        val pm = appCtx?.getSystemService(Context.POWER_SERVICE) as? PowerManager
        if (pm?.isInteractive == true) {
            scheduleNext(triggerNow = false)
        }
    }

    private fun scheduleNext(triggerNow: Boolean) {
        handler.removeCallbacks(tick)
        if (triggerNow) {
            appCtx?.let { TimeLimitWorker.runNow(it) }
        }
        appCtx?.let { TimeLimitAlarmReceiver.scheduleNextIfNeeded(it) }
        handler.postDelayed(tick, intervalMs)
    }
}
