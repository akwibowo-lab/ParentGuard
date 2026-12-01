package id.parentguard

import android.app.usage.UsageStatsManager
import android.content.Context
import android.util.Log
import androidx.work.*
import java.util.concurrent.TimeUnit

/**
 * Worker periodik untuk memeriksa pemakaian jam layar harian dan
 * mengunci/membuka app sesuai aturan batas waktu.
 */
class TimeLimitWorker(ctx: Context, params: WorkerParameters) : Worker(ctx, params) {

    private val tag = "TimeLimitWorker"

    override fun doWork(): Result {
        val manager = TimeLimitManager(applicationContext)
        val downtimeManager = DowntimeManager(applicationContext)
        val policy = PolicyManager(applicationContext)

        // 1. Sinkronkan aturan batas waktu & jadwal downtime dari backend bila koneksi tersedia
        try {
            val payload = ApiClient.getTimeLimitsPayload(applicationContext)
            if (payload != null) {
                manager.saveRules(payload.rules)
                manager.saveBonusTime(payload.bonusMinutesToday, payload.bonusDate)
                Log.d(tag, "Berhasil sinkronisasi ${payload.rules.size} aturan batas waktu (bonus=${payload.bonusMinutesToday}m)")
            }
        } catch (e: Exception) {
            Log.w(tag, "Gagal sinkronisasi aturan batas waktu: ${e.message}")
        }

        try {
            val remoteDowntimes = ApiClient.getDowntimes(applicationContext)
            if (remoteDowntimes != null) {
                downtimeManager.saveSchedules(remoteDowntimes)
                Log.d(tag, "Berhasil sinkronisasi ${remoteDowntimes.size} jadwal downtime")
            }
        } catch (e: Exception) {
            Log.w(tag, "Gagal sinkronisasi jadwal downtime: ${e.message}")
        }

        // 2. Reset tengah malam bila hari berganti, lalu ambil pemakaian app hari ini via queryEvents
        manager.resetIfNewDay(policy)
        val usm = applicationContext.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
        val usageSeconds = manager.queryUsageSecondsToday(usm)
        val usageMinutes = usageSeconds.mapValues { (_, sec) -> sec / 60L }

        manager.notifyFiveMinuteWarnings(usageSeconds)
        ApiClient.postTimeLimitUsage(applicationContext, manager.getRules(), usageSeconds)

        val result = manager.evaluateAndEnforce(usageMinutes, policy)
        if (result.newlyLocked.isNotEmpty() || result.newlyUnlocked.isNotEmpty()) {
            Log.i(tag, "Batas jam layar diterapkan: terkunci=${result.newlyLocked}, dibuka=${result.newlyUnlocked}")
        }

        // 3. Evaluasi dan terapkan jadwal istirahat/belajar (downtime)
        val downtimeResult = downtimeManager.evaluateAndEnforce(policy)
        if (downtimeResult.newlyLocked.isNotEmpty() || downtimeResult.newlyUnlocked.isNotEmpty()) {
            Log.i(tag, "Downtime terjadwal diterapkan: terkunci=${downtimeResult.newlyLocked}, dibuka=${downtimeResult.newlyUnlocked}")
        }

        // 4. Periksa integritas kebijakan dan pemulihan otomatis (tamper detection)
        try {
            TamperDetector.checkIntegrity(applicationContext)
        } catch (e: Exception) {
            Log.w(tag, "Gagal menjalankan TamperDetector: ${e.message}")
        }

        // 5. Jadwalkan alarm ringan 1 menit jika layar menyala & masih ada aturan aktif
        TimeLimitAlarmReceiver.scheduleNextIfNeeded(applicationContext)

        return Result.success()
    }

    companion object {
        fun schedule(ctx: Context) {
            val req = PeriodicWorkRequestBuilder<TimeLimitWorker>(15, TimeUnit.MINUTES)
                .build()
            WorkManager.getInstance(ctx)
                .enqueueUniquePeriodicWork("pg_timelimit", ExistingPeriodicWorkPolicy.KEEP, req)
        }

        fun runNow(ctx: Context) {
            val req = OneTimeWorkRequestBuilder<TimeLimitWorker>().build()
            WorkManager.getInstance(ctx).enqueue(req)
        }
    }
}

