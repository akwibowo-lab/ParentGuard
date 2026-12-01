package id.parentguard

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import androidx.core.app.NotificationCompat

/**
 * Memutar nada dering keras (USAGE_ALARM) dan getar selama 30 detik untuk membantu
 * orang tua menemukan HP anak yang terselip, menembus mode senyap/getar.
 */
object BeaconManager {
    private const val TAG = "BeaconManager"
    private const val CHANNEL_ID = "pg_beacon"
    private const val NOTIF_ID = 3002
    private const val DEFAULT_DURATION_MS = 30_000L

    private val handler = Handler(Looper.getMainLooper())
    private var mediaPlayer: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    private var previousAlarmVolume: Int? = null
    private val autoStopRunnable = Runnable {
        appContextRef?.let { stopBeacon(it) }
    }
    private var appContextRef: Context? = null

    @Synchronized
    fun startBeacon(context: Context, durationMs: Long = DEFAULT_DURATION_MS) {
        val appCtx = context.applicationContext
        stopBeacon(appCtx)
        appContextRef = appCtx

        try {
            val audioManager = appCtx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            if (audioManager != null) {
                previousAlarmVolume = audioManager.getStreamVolume(AudioManager.STREAM_ALARM)
                val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_ALARM)
                audioManager.setStreamVolume(AudioManager.STREAM_ALARM, maxVol, 0)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Gagal mengatur volume alarm: ${e.message}")
        }

        try {
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            if (uri != null) {
                mediaPlayer = MediaPlayer().apply {
                    setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ALARM)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    setDataSource(appCtx, uri)
                    isLooping = true
                    prepare()
                    start()
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Gagal memutar suara beacon: ${e.message}")
        }

        try {
            vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (appCtx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                appCtx.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            val pattern = longArrayOf(0, 600, 400)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator?.vibrate(VibrationEffect.createWaveform(pattern, 0))
            } else {
                @Suppress("DEPRECATION")
                vibrator?.vibrate(pattern, 0)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Gagal mengaktifkan getar beacon: ${e.message}")
        }

        showStopNotification(appCtx)
        handler.postDelayed(autoStopRunnable, durationMs)
    }

    @Synchronized
    fun stopBeacon(context: Context) {
        val appCtx = context.applicationContext
        handler.removeCallbacks(autoStopRunnable)

        try {
            mediaPlayer?.stop()
        } catch (_: Exception) {
        }
        try {
            mediaPlayer?.release()
        } catch (_: Exception) {
        }
        mediaPlayer = null

        try {
            vibrator?.cancel()
        } catch (_: Exception) {
        }
        vibrator = null

        val prevVol = previousAlarmVolume
        previousAlarmVolume = null
        if (prevVol != null) {
            try {
                val audioManager = appCtx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                audioManager?.setStreamVolume(AudioManager.STREAM_ALARM, prevVol, 0)
            } catch (_: Exception) {
            }
        }

        val nm = appCtx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        nm?.cancel(NOTIF_ID)
    }

    private fun showStopNotification(ctx: Context) {
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    "Pencarian HP (Bunyikan)",
                    NotificationManager.IMPORTANCE_HIGH
                )
            )
        }

        val stopIntent = Intent(ctx, BeaconStopReceiver::class.java)
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        val stopPending = PendingIntent.getBroadcast(ctx, 0, stopIntent, flags)

        val notif = NotificationCompat.Builder(ctx, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("ParentGuard: Mencari HP")
            .setContentText("Orang tua membunyikan HP ini agar mudah ditemukan.")
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setOngoing(true)
            .addAction(0, "Matikan Suara", stopPending)
            .build()

        nm.notify(NOTIF_ID, notif)
    }
}

class BeaconStopReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        BeaconManager.stopBeacon(context)
    }
}
