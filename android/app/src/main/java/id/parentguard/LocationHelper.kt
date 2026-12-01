package id.parentguard

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat

/**
 * Pengelola lokasi & notifikasi transparan.
 * Prinsip: Notifikasi foreground transparan WAJIB terlihat oleh anak
 * setiap kali lokasi dipantau atau dilaporkan ke orang tua.
 */
object LocationHelper {
    private const val TAG = "LocationHelper"
    const val CHANNEL_ID = "pg_location_channel"
    const val NOTIFICATION_ID = 2001

    fun createNotificationChannel(ctx: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Pemantauan Lokasi (Transparan)",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Notifikasi transparan bahwa lokasi dibagikan kepada orang tua"
            }
            nm?.createNotificationChannel(channel)
        }
    }

    fun buildTransparentNotification(ctx: Context): Notification {
        createNotificationChannel(ctx)
        return NotificationCompat.Builder(ctx, CHANNEL_ID)
            .setContentTitle("ParentGuard: Pemantauan Lokasi Aktif")
            .setContentText("Lokasi perangkat dipantau secara transparan demi keselamatan anak.")
            .setSmallIcon(R.mipmap.ic_launcher)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .build()
    }

    @android.annotation.SuppressLint("MissingPermission")
    fun getBestLocation(ctx: Context): Location? {
        val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
        var bestLocation: Location? = null
        val providers = listOf(
            LocationManager.GPS_PROVIDER,
            LocationManager.NETWORK_PROVIDER,
            LocationManager.PASSIVE_PROVIDER
        )

        for (provider in providers) {
            try {
                if (lm.isProviderEnabled(provider)) {
                    val loc = lm.getLastKnownLocation(provider) ?: continue
                    if (bestLocation == null || loc.time > bestLocation.time) {
                        bestLocation = loc
                    }
                }
            } catch (e: SecurityException) {
                Log.w(TAG, "Izin lokasi belum diberikan untuk $provider: ${e.message}")
            } catch (e: Exception) {
                Log.w(TAG, "Gagal mengambil lokasi dari $provider: ${e.message}")
            }
        }

        return bestLocation
    }

    fun reportLocation(ctx: Context, location: Location): Boolean {
        return ApiClient.sendLocation(
            ctx = ctx,
            latitude = location.latitude,
            longitude = location.longitude,
            accuracy = if (location.hasAccuracy()) location.accuracy else null,
            provider = location.provider,
            recordedAt = location.time
        )
    }

    fun fetchAndReportLocation(ctx: Context): Boolean {
        val location = getBestLocation(ctx)
        if (location == null) {
            Log.w(TAG, "Tidak ada data lokasi yang tersedia untuk dilaporkan")
            return false
        }
        TamperDetector.checkMockLocation(ctx, location)
        return reportLocation(ctx, location)
    }
}

