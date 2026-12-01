package id.parentguard

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat

/**
 * Eksekutor terpadu untuk perintah remote dari orang tua (baik via FCM maupun HTTPS polling).
 */
object CommandExecutor {
    private const val TAG = "CommandExecutor"

    fun execute(context: Context, data: Map<String, String>) {
        val appCtx = context.applicationContext
        val policy = PolicyManager(appCtx)
        val command = CommandParser.parse(data)
        Log.i(TAG, "Menjalankan perintah: $command")

        when (command) {
            is RemoteCommand.LockApp -> policy.setAppLocked(command.packageName, true)
            is RemoteCommand.UnlockApp -> policy.setAppLocked(command.packageName, false)
            is RemoteCommand.HideApp -> policy.setAppHidden(command.packageName, true)
            is RemoteCommand.UnhideApp -> policy.setAppHidden(command.packageName, false)
            is RemoteCommand.UninstallApp -> {
                val cmdId = data["command_id"]?.toLongOrNull()
                val (ok, reason) = policy.uninstallAppWithResult(command.packageName, cmdId)
                if (!ok && cmdId != null) {
                    ApiClient.ackCommandAsync(appCtx, cmdId, "failed", reason)
                }
            }
            is RemoteCommand.LockDevice -> {
                policy.setRemoteDeviceLocked(true)
                policy.lockDeviceNow()
                DeviceLockActivity.launch(appCtx)
                SyncStateManager.syncWithServer(appCtx, "sync")
            }
            is RemoteCommand.UnlockDevice -> {
                policy.setRemoteDeviceLocked(false)
                SyncStateManager.syncWithServer(appCtx, "sync")
            }
            is RemoteCommand.ReportNow -> ReportWorker.runNow(appCtx)
            is RemoteCommand.SyncRules -> {
                SyncStateManager.syncWithServer(appCtx, "sync")
                TimeLimitWorker.runNow(appCtx)
            }
            is RemoteCommand.LocateNow -> LocationService.start(appCtx)
            is RemoteCommand.SetDns -> policy.setPrivateDns(command.mode ?: PolicyManager.DNS_MODE_SPECIFIED, command.host)
            is RemoteCommand.SetUsbDebuggingLocked -> {
                policy.setUsbDebuggingLocked(command.locked)
                SyncStateManager.syncWithServer(appCtx, "sync")
            }
            is RemoteCommand.CheckUpdate -> UpdateWorker.runNow(appCtx)
            is RemoteCommand.EndSchoolTime -> SchoolTimeManager.endSessionOverride(appCtx)
            is RemoteCommand.RingBeacon -> BeaconManager.startBeacon(appCtx)
            is RemoteCommand.StopBeacon -> BeaconManager.stopBeacon(appCtx)
            is RemoteCommand.Unpair -> handleUnpair(appCtx)
            is RemoteCommand.Unknown -> Log.w(TAG, "Perintah tidak dikenal: ${command.rawCmd}")
        }
    }

    private fun handleUnpair(ctx: Context) {
        Log.w(TAG, "Menerima perintah unpair dari orang tua. Menghapus kredensial pairing...")
        SecureStorage.setDeviceToken(ctx, "")

        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val channelId = "pg_system_alerts"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "Pemberitahuan Sistem ParentGuard",
                NotificationManager.IMPORTANCE_HIGH
            )
            nm.createNotificationChannel(channel)
        }

        val notification = NotificationCompat.Builder(ctx, channelId)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("ParentGuard: Hubungan Diputus")
            .setContentText("Orang tua telah memutuskan hubungan perangkat ini dari ParentGuard.")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .build()

        nm.notify(3001, notification)
    }
}
