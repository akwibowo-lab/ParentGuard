package id.parentguard

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

/**
 * Menerima perintah remote dari orang tua via FCM data message dan meneruskannya ke CommandExecutor.
 */
class CommandService : FirebaseMessagingService() {

    override fun onNewToken(token: String) {
        Thread { ApiClient.registerFcm(applicationContext, token) }.start()
    }

    override fun onMessageReceived(msg: RemoteMessage) {
        if (msg.data["cmd"] == "chat_message") {
            handleIncomingChatPush()
            return
        }

        val cmdId = msg.data["command_id"]?.toLongOrNull() ?: -1L
        try {
            CommandExecutor.execute(applicationContext, msg.data)
            if (cmdId > 0L) {
                ApiClient.ackCommand(applicationContext, cmdId, "executed")
            }
        } catch (e: Exception) {
            if (cmdId > 0L) {
                ApiClient.ackCommand(applicationContext, cmdId, "failed", e.message ?: "Gagal eksekusi")
            }
        }
    }

    private fun handleIncomingChatPush() {
        val ctx = applicationContext
        sendBroadcast(Intent(ACTION_CHAT_UPDATED).setPackage(ctx.packageName))

        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHAT_CHANNEL_ID,
                "Pesan dari Orang Tua",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                lockscreenVisibility = android.app.Notification.VISIBILITY_PRIVATE
                setBypassDnd(true)
                enableVibration(true)
                vibrationPattern = longArrayOf(0L, 180L)
            }
            nm.createNotificationChannel(channel)
        }

        ChatUnreadStore.increment(ctx)
        vibrateGently(ctx)

        val tapIntent = Intent(ctx, ChatActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pi = PendingIntent.getActivity(
            ctx,
            4301,
            tapIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val publicNotif = NotificationCompat.Builder(ctx, CHAT_CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("ParentGuard")
            .setContentText("Ada pesan baru")
            .build()

        val notif = NotificationCompat.Builder(ctx, CHAT_CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Pesan baru dari Orang tua")
            .setContentText("Ketuk untuk membuka chat")
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(publicNotif)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()

        nm.notify(4302, notif)
    }

    @Suppress("DEPRECATION")
    private fun vibrateGently(ctx: Context) {
        try {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = ctx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? android.os.VibratorManager
                vm?.defaultVibrator
            } else {
                ctx.getSystemService(Context.VIBRATOR_SERVICE) as? android.os.Vibrator
            } ?: return
            if (!vibrator.hasVibrator()) return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(android.os.VibrationEffect.createOneShot(180L, android.os.VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                vibrator.vibrate(180L)
            }
        } catch (_: Exception) {
        }
    }

    companion object {
        const val CHAT_CHANNEL_ID = "pg_chat_child_v2"
        const val ACTION_CHAT_UPDATED = "id.parentguard.ACTION_CHAT_UPDATED"
    }
}

object ChatUnreadStore {
    private const val PREF = "pg_chat_unread"
    private const val KEY = "unread_count"

    fun get(ctx: Context): Int =
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getInt(KEY, 0).coerceAtLeast(0)

    fun increment(ctx: Context) {
        val prefs = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        prefs.edit().putInt(KEY, (prefs.getInt(KEY, 0) + 1).coerceAtLeast(1)).apply()
    }

    fun clear(ctx: Context) {
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putInt(KEY, 0).apply()
    }
}
