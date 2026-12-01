package id.parentguard

import android.app.admin.DeviceAdminReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller

/**
 * Receiver Device Owner. Dipasang lewat:
 *   adb shell dpm set-device-owner id.parentguard/.AdminReceiver
 * (HP harus baru/factory reset dan belum ada akun Google terdaftar)
 */
class AdminReceiver : DeviceAdminReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == PolicyManager.ACTION_UNINSTALL_COMPLETE) {
            val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, -1)
            val pkg = intent.getStringExtra("package_name") ?: ""
            val msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
            val cmdId = intent.getLongExtra("command_id", -1L).takeIf { it > 0L }
            val ok = status == PackageInstaller.STATUS_SUCCESS
            if (cmdId != null) {
                ApiClient.ackCommandAsync(
                    context.applicationContext,
                    cmdId,
                    if (ok) "executed" else "failed",
                    if (ok) null else (msg ?: "Uninstall $pkg gagal (status $status)")
                )
            }
            if (ok) {
                SyncStateManager.syncLocalChangeAsync(context.applicationContext)
            }
            return
        }
        super.onReceive(context, intent)
    }

    override fun onEnabled(context: Context, intent: Intent) {
        super.onEnabled(context, intent)
        PolicyManager(context).applyBaseline()
    }

    // Dipanggil sebelum admin dilepas; di Device Owner mode ini tidak bisa
    // dibatalkan dari Settings oleh anak.
    override fun onDisableRequested(context: Context, intent: Intent): CharSequence {
        ApiClient.sendAlertAsync(
            context,
            "tamper_detected",
            "Upaya penonaktifan Device Admin terdeteksi dari pengaturan perangkat!"
        )
        return "ParentGuard dikelola oleh orang tua dan tidak dapat dinonaktifkan dari sini."
    }

    override fun onDisabled(context: Context, intent: Intent) {
        super.onDisabled(context, intent)
        ApiClient.sendAlertAsync(
            context,
            "tamper_detected",
            "PERINGATAN KRITIS: Hak Device Admin ParentGuard telah dinonaktifkan dari perangkat!"
        )
    }
}
