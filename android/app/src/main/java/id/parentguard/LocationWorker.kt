package id.parentguard

import android.content.Context
import android.util.Log
import androidx.work.*
import java.util.concurrent.TimeUnit

/**
 * Worker periodik untuk sinkronisasi lokasi berkala ke backend.
 * Bekerja sama dengan LocationHelper untuk memastikan transparansi notifikasi.
 */
class LocationWorker(ctx: Context, params: WorkerParameters) : Worker(ctx, params) {

    private val tag = "LocationWorker"

    override fun doWork(): Result {
        Log.i(tag, "Menjalankan sinkronisasi lokasi berkala transparan...")

        LocationHelper.createNotificationChannel(applicationContext)
        val ok = LocationHelper.fetchAndReportLocation(applicationContext)

        // Perbarui status baterai secara berkala bersama sinkronisasi lokasi
        try {
            BatteryHelper.reportBatteryStatus(applicationContext)
        } catch (e: Exception) {
            Log.w(tag, "Gagal sinkronisasi status baterai berkala: ${e.message}")
        }

        return if (ok) {
            Result.success()
        } else {
            Result.retry()
        }
    }

    companion object {
        fun schedule(ctx: Context) {
            val req = PeriodicWorkRequestBuilder<LocationWorker>(15, TimeUnit.MINUTES)
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build()
                )
                .build()

            WorkManager.getInstance(ctx)
                .enqueueUniquePeriodicWork("pg_location_periodic", ExistingPeriodicWorkPolicy.KEEP, req)
        }

        fun runNow(ctx: Context) {
            val req = OneTimeWorkRequestBuilder<LocationWorker>().build()
            WorkManager.getInstance(ctx).enqueue(req)
        }
    }
}

