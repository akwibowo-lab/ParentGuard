package id.parentguard.admin.fcm

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build

object NotificationChannels {
    const val CRITICAL_ALERTS = "pg_alerts_critical"
    const val TIME_REQUESTS = "pg_requests"
    const val STATUS_UPDATES = "pg_status"
    const val CHAT_MESSAGES = "pg_chat_parent"

    fun ensureCreated(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return

        val channels = listOf(
            NotificationChannel(
                CRITICAL_ALERTS,
                "Peringatan Keamanan Kritis",
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = "Keluar zona aman, PIN lockout, dan percobaan tamper pada HP anak."
                enableVibration(true)
            },
            NotificationChannel(
                TIME_REQUESTS,
                "Permintaan Tambah Waktu",
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = "Permintaan +15 menit dari HP anak dengan tombol Setujui/Tolak cepat."
                enableVibration(true)
            },
            NotificationChannel(
                STATUS_UPDATES,
                "Status Perangkat & Pembaruan",
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = "Baterai kritis, status pairing, dan pembaruan aplikasi."
            },
            NotificationChannel(
                CHAT_MESSAGES,
                "Pesan dari Anak",
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = "Pesan chat dan permintaan tambah waktu dari HP anak."
                enableVibration(true)
            },
        )
        manager.createNotificationChannels(channels)
    }
}
