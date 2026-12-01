package id.parentguard

import android.content.Context
import android.util.Log
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Worker periodik (6 jam) dan on-demand untuk memeriksa, mengunduh, memverifikasi, dan memasang update OTA.
 */
class UpdateWorker(ctx: Context, params: WorkerParameters) : Worker(ctx, params) {

    override fun doWork(): Result {
        val appCtx = applicationContext
        if (SecureStorage.getDeviceToken(appCtx).isBlank()) {
            return Result.success()
        }

        val currentCode = BuildConfig.VERSION_CODE.toLong()
        val currentName = BuildConfig.VERSION_NAME
        val raw = ApiClient.get(
            appCtx,
            "/device/app/latest?channel=stable&current_version_code=$currentCode&current_version_name=$currentName"
        ) ?: return Result.retry()

        val release = OtaUpdater.parseLatestResponse(raw)
        if (release == null || !OtaUpdater.isNewerVersion(currentCode, release.versionCode)) {
            reportStatus(appCtx, "up_to_date", currentCode, currentName, null)
            return Result.success()
        }

        reportStatus(appCtx, "downloading", release.versionCode, release.versionName, null)
        val apkFile = File(appCtx.cacheDir, "parentguard-ota-${release.versionCode}.apk")
        try {
            val downloaded = ApiClient.downloadAuthenticatedFile(appCtx, release.downloadUrl, apkFile)
            if (!downloaded) {
                reportStatus(appCtx, "failed", release.versionCode, release.versionName, "Gagal mengunduh APK")
                return Result.retry()
            }

            reportStatus(appCtx, "downloaded", release.versionCode, release.versionName, null)
            val validation = OtaUpdater.verifyDownloadedApk(appCtx, apkFile, release.versionCode, release.sha256)
            if (validation is OtaValidationResult.Rejected) {
                Log.w(TAG, "APK OTA ditolak: ${validation.reason}")
                reportStatus(appCtx, "failed", release.versionCode, release.versionName, validation.reason)
                return Result.success()
            }

            reportStatus(appCtx, "installing", release.versionCode, release.versionName, null)
            val (ok, err) = OtaUpdater.installApkSilently(appCtx, apkFile)
            if (!ok) {
                reportStatus(appCtx, "failed", release.versionCode, release.versionName, err)
                return Result.retry()
            }
            return Result.success()
        } finally {
            if (apkFile.exists()) {
                apkFile.delete()
            }
        }
    }

    private fun reportStatus(
        ctx: Context,
        status: String,
        versionCode: Long,
        versionName: String,
        message: String?
    ) {
        val body = JSONObject().apply {
            put("status", status)
            put("version_code", versionCode)
            put("version_name", versionName)
            if (!message.isNullOrBlank()) {
                put("message", message.take(250))
            }
        }
        ApiClient.post(ctx, "/device/app/status", body)
    }

    companion object {
        private const val TAG = "UpdateWorker"
        private const val PERIODIC_NAME = "pg_ota_update_periodic"
        private const val ONETIME_NAME = "pg_ota_update_once"

        fun schedule(ctx: Context) {
            try {
                val req = PeriodicWorkRequestBuilder<UpdateWorker>(6, TimeUnit.HOURS)
                    .setConstraints(
                        Constraints.Builder()
                            .setRequiredNetworkType(NetworkType.CONNECTED)
                            .build()
                    )
                    .build()
                WorkManager.getInstance(ctx).enqueueUniquePeriodicWork(
                    PERIODIC_NAME,
                    ExistingPeriodicWorkPolicy.KEEP,
                    req
                )
            } catch (_: IllegalStateException) {
                // WorkManager belum diinisialisasi pada lingkungan unit test Robolectric
            }
        }

        fun runNow(ctx: Context) {
            try {
                val req = OneTimeWorkRequestBuilder<UpdateWorker>()
                    .setConstraints(
                        Constraints.Builder()
                            .setRequiredNetworkType(NetworkType.CONNECTED)
                            .build()
                    )
                    .build()
                WorkManager.getInstance(ctx).enqueueUniqueWork(
                    ONETIME_NAME,
                    ExistingWorkPolicy.REPLACE,
                    req
                )
            } catch (_: IllegalStateException) {
            }
        }
    }
}
