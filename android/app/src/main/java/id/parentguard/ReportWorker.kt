package id.parentguard

import android.app.usage.UsageStatsManager
import android.content.Context
import android.util.Log
import androidx.work.*
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** Kirim ringkasan pemakaian app 24 jam terakhir ke backend. */
class ReportWorker(ctx: Context, params: WorkerParameters) : Worker(ctx, params) {

    private val tag = "ReportWorker"

    override fun doWork(): Result {
        val usm = applicationContext.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
        val end = System.currentTimeMillis()
        val start = end - TimeUnit.DAYS.toMillis(1)

        val apps = JSONArray()
        if (usm != null) {
            val stats = try {
                usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, start, end) ?: emptyList()
            } catch (e: Exception) {
                Log.w(tag, "Gagal query usage stats: ${e.message}")
                emptyList()
            }

            stats.filter { it.totalTimeInForeground > 0 }
                .sortedByDescending { it.totalTimeInForeground }
                .forEach {
                    apps.put(
                        JSONObject()
                            .put("package", it.packageName)
                            .put("seconds", it.totalTimeInForeground / 1000)
                    )
                }
        }

        val locked = PolicyManager(applicationContext).savedLocked().toList()
        val payload = JSONObject()
            .put("from", start)
            .put("to", end)
            .put("apps", apps)
            .put("locked", JSONArray(locked))

        val ok = ApiClient.post(applicationContext, "/device/report", payload)
        ApiClient.postInstalledApps(applicationContext)
        SyncStateManager.syncWithServer(applicationContext, "sync")
        ApiClient.pollAndExecuteCommands(applicationContext)
        return if (ok) Result.success() else Result.retry()
    }

    companion object {
        fun schedule(ctx: Context) {
            val req = PeriodicWorkRequestBuilder<ReportWorker>(1, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(ctx)
                .enqueueUniquePeriodicWork("pg_report", ExistingPeriodicWorkPolicy.KEEP, req)
        }

        fun runNow(ctx: Context) {
            WorkManager.getInstance(ctx).enqueue(OneTimeWorkRequestBuilder<ReportWorker>().build())
        }
    }
}
