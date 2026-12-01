package id.parentguard.admin.fcm

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import id.parentguard.admin.R
import id.parentguard.admin.data.api.ApiClient
import id.parentguard.admin.data.local.SecurePrefs

class TimeExtensionActionWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val prefs = SecurePrefs(applicationContext)
        if (prefs.authToken.isNullOrBlank()) return Result.failure()

        val approve = inputData.getBoolean(KEY_APPROVE, false)
        val deviceId = inputData.getLong(KEY_DEVICE_ID, -1L)
        val requestId = inputData.getLong(KEY_REQUEST_ID, -1L)
        val appName = inputData.getString(KEY_APP_NAME).orEmpty().ifBlank { "aplikasi" }
        val minutes = inputData.getInt(KEY_MINUTES, 15)
        val notificationId = inputData.getInt(KEY_NOTIFICATION_ID, 0)

        if (deviceId <= 0 || requestId <= 0) return Result.failure()

        val api = ApiClient.create(prefs)
        return try {
            val res = if (approve) {
                api.approveTimeExtension(deviceId, requestId)
            } else {
                api.rejectTimeExtension(deviceId, requestId)
            }

            if (res.isSuccessful) {
                val summary = if (approve) {
                    "Disetujui: +$minutes mnt untuk $appName"
                } else {
                    "Ditolak: permintaan tambah waktu $appName"
                }
                updateNotification(notificationId, summary)
                Result.success()
            } else {
                Result.retry()
            }
        } catch (_: Exception) {
            Result.retry()
        }
    }

    private fun updateNotification(notificationId: Int, text: String) {
        if (notificationId <= 0) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                applicationContext,
                android.Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }
        val builder = NotificationCompat.Builder(applicationContext, NotificationChannels.STATUS_UPDATES)
            .setSmallIcon(R.drawable.ic_parentguard_admin_logo)
            .setContentTitle("Permintaan Diproses")
            .setContentText(text)
            .setAutoCancel(true)
        NotificationManagerCompat.from(applicationContext).notify(notificationId, builder.build())
    }

    companion object {
        const val KEY_APPROVE = "approve"
        const val KEY_DEVICE_ID = "device_id"
        const val KEY_REQUEST_ID = "request_id"
        const val KEY_APP_NAME = "app_name"
        const val KEY_MINUTES = "minutes"
        const val KEY_NOTIFICATION_ID = "notification_id"
    }
}
