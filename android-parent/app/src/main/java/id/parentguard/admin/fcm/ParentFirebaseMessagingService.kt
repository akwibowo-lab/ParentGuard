package id.parentguard.admin.fcm

import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import id.parentguard.admin.MainActivity
import id.parentguard.admin.R
import id.parentguard.admin.data.local.SecurePrefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class ParentFirebaseMessagingService : FirebaseMessagingService() {

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        val prefs = SecurePrefs(applicationContext)
        prefs.fcmToken = token
        if (!prefs.authToken.isNullOrBlank()) {
            CoroutineScope(Dispatchers.IO).launch {
                PushTokenRegistrar.syncTokenToServer(applicationContext, token)
            }
        }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)
        NotificationChannels.ensureCreated(applicationContext)

        val data = message.data
        val type = data["type"] ?: "device_alert"

        when (type) {
            "time_extension_request" -> showTimeExtensionNotification(data)
            "chat_message" -> showChatNotification(data, message.notification?.title, message.notification?.body)
            "admin_app_update" -> showAdminUpdateNotification(data, message.notification?.title, message.notification?.body)
            else -> showAlertNotification(data, message.notification?.title, message.notification?.body)
        }
    }

    private fun showChatNotification(
        data: Map<String, String>,
        fallbackTitle: String?,
        fallbackBody: String?,
    ) {
        val deviceId = data["device_id"]?.toLongOrNull() ?: return
        val title = data["title"].orEmpty().ifBlank { fallbackTitle ?: "Pesan dari Anak" }
        val body = data["body"].orEmpty().ifBlank { fallbackBody ?: "Ada pesan baru." }

        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_DEVICE_ID, deviceId)
            putExtra(MainActivity.EXTRA_OPEN_CHAT, true)
        }
        val pi = PendingIntent.getActivity(
            this,
            (50000 + (deviceId % 1000)).toInt(),
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val builder = NotificationCompat.Builder(this, NotificationChannels.CHAT_MESSAGES)
            .setSmallIcon(R.drawable.ic_notification_admin)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pi)

        notifySafe((50000 + (deviceId % 1000)).toInt(), builder)
    }

    private fun showAdminUpdateNotification(
        data: Map<String, String>,
        fallbackTitle: String?,
        fallbackBody: String?,
    ) {
        val versionName = data["version_name"].orEmpty()
        val title = data["title"].orEmpty().ifBlank {
            fallbackTitle ?: if (versionName.isNotBlank()) "Update ParentGuard Admin v$versionName" else "Update ParentGuard Admin"
        }
        val body = data["body"].orEmpty().ifBlank {
            fallbackBody ?: "Ketuk untuk mengunduh dan memasang pembaruan."
        }

        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_OPEN_ADMIN_UPDATE, true)
        }
        val pi = PendingIntent.getActivity(
            this,
            51999,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val builder = NotificationCompat.Builder(this, NotificationChannels.STATUS_UPDATES)
            .setSmallIcon(R.drawable.ic_notification_admin)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pi)

        notifySafe(51999, builder)
    }

    private fun showTimeExtensionNotification(data: Map<String, String>) {
        val requestId = data["request_id"]?.toLongOrNull() ?: return
        val deviceId = data["device_id"]?.toLongOrNull() ?: return
        val appName = data["app_name"].orEmpty().ifBlank { data["package_name"].orEmpty() }
        val minutes = data["requested_minutes"]?.toIntOrNull() ?: 15
        val title = data["title"].orEmpty().ifBlank { "Permintaan Tambah Waktu (+$minutes mnt)" }
        val body = data["body"].orEmpty().ifBlank { "Meminta tambahan $minutes menit untuk $appName." }

        val notificationId = (NOTIFICATION_BASE_REQUEST + (requestId % 10000)).toInt()

        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_DEVICE_ID, deviceId)
        }
        val contentPi = PendingIntent.getActivity(
            this,
            notificationId,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val approveIntent = Intent(this, TimeExtensionActionReceiver::class.java).apply {
            action = TimeExtensionActionReceiver.ACTION_APPROVE
            putExtra(TimeExtensionActionReceiver.EXTRA_DEVICE_ID, deviceId)
            putExtra(TimeExtensionActionReceiver.EXTRA_REQUEST_ID, requestId)
            putExtra(TimeExtensionActionReceiver.EXTRA_APP_NAME, appName)
            putExtra(TimeExtensionActionReceiver.EXTRA_MINUTES, minutes)
            putExtra(TimeExtensionActionReceiver.EXTRA_NOTIFICATION_ID, notificationId)
        }
        val approvePi = PendingIntent.getBroadcast(
            this,
            notificationId * 2 + 1,
            approveIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val rejectIntent = Intent(this, TimeExtensionActionReceiver::class.java).apply {
            action = TimeExtensionActionReceiver.ACTION_REJECT
            putExtra(TimeExtensionActionReceiver.EXTRA_DEVICE_ID, deviceId)
            putExtra(TimeExtensionActionReceiver.EXTRA_REQUEST_ID, requestId)
            putExtra(TimeExtensionActionReceiver.EXTRA_APP_NAME, appName)
            putExtra(TimeExtensionActionReceiver.EXTRA_MINUTES, minutes)
            putExtra(TimeExtensionActionReceiver.EXTRA_NOTIFICATION_ID, notificationId)
        }
        val rejectPi = PendingIntent.getBroadcast(
            this,
            notificationId * 2 + 2,
            rejectIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val builder = NotificationCompat.Builder(this, NotificationChannels.TIME_REQUESTS)
            .setSmallIcon(R.drawable.ic_notification_admin)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(contentPi)
            .addAction(0, "Setujui (+${minutes}m)", approvePi)
            .addAction(0, "Tolak", rejectPi)

        notifySafe(notificationId, builder)
    }

    private fun showAlertNotification(
        data: Map<String, String>,
        fallbackTitle: String?,
        fallbackBody: String?,
    ) {
        val deviceId = data["device_id"]?.toLongOrNull() ?: -1L
        val alertId = data["alert_id"]?.toLongOrNull() ?: System.currentTimeMillis()
        val channel = data["channel"]?.takeIf {
            it == NotificationChannels.CRITICAL_ALERTS || it == NotificationChannels.STATUS_UPDATES
        } ?: NotificationChannels.CRITICAL_ALERTS

        val title = data["title"].orEmpty().ifBlank { fallbackTitle ?: "Peringatan ParentGuard" }
        val body = data["body"].orEmpty().ifBlank { fallbackBody ?: "Periksa status perangkat anak." }
        val notificationId = (NOTIFICATION_BASE_ALERT + (alertId % 10000)).toInt()

        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (deviceId > 0) putExtra(MainActivity.EXTRA_DEVICE_ID, deviceId)
        }
        val contentPi = PendingIntent.getActivity(
            this,
            notificationId,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val builder = NotificationCompat.Builder(this, channel)
            .setSmallIcon(R.drawable.ic_notification_admin)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(contentPi)

        notifySafe(notificationId, builder)
    }

    private fun notifySafe(id: Int, builder: NotificationCompat.Builder) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                android.Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }
        NotificationManagerCompat.from(this).notify(id, builder.build())
    }

    companion object {
        private const val NOTIFICATION_BASE_ALERT = 41000
        private const val NOTIFICATION_BASE_REQUEST = 51000
    }
}
