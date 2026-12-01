package id.parentguard

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import java.util.concurrent.Executors

/**
 * Foreground Service untuk pelaporan lokasi transparan.
 * Menampilkan notifikasi persisten agar anak selalu tahu jika lokasi sedang dipantau.
 */
class LocationService : Service() {

    private val executor = Executors.newSingleThreadExecutor()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val notification = LocationHelper.buildTransparentNotification(this)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                LocationHelper.NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
            )
        } else {
            startForeground(LocationHelper.NOTIFICATION_ID, notification)
        }

        executor.execute {
            try {
                LocationHelper.fetchAndReportLocation(this)
            } catch (e: Exception) {
                Log.e("LocationService", "Gagal memperbarui lokasi: ${e.message}")
            } finally {
                stopSelf(startId)
            }
        }

        return START_NOT_STICKY
    }

    companion object {
        fun start(ctx: Context) {
            val intent = Intent(ctx, LocationService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ctx.startForegroundService(intent)
            } else {
                ctx.startService(intent)
            }
        }
    }
}

