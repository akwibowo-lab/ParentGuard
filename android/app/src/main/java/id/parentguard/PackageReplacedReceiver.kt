package id.parentguard

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.util.Log
import org.json.JSONObject
import java.util.concurrent.Executors

/**
 * Menerima MY_PACKAGE_REPLACED setelah OTA update selesai agar kebijakan Device Owner
 * dan worker terjadwal langsung aktif kembali tanpa perlu user membuka aplikasi.
 */
class PackageReplacedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val appCtx = context.applicationContext

        if (action == OtaUpdater.ACTION_INSTALL_STATUS) {
            val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, -1)
            val msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
            Log.i(TAG, "PackageInstaller status=$status msg=$msg")
            if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                executor.execute {
                    ApiClient.post(
                        appCtx,
                        "/device/app/status",
                        JSONObject().apply {
                            put("status", "installing")
                            put("message", "Menunggu layar HP aktif atau konfirmasi sistem")
                        }
                    )
                }
            } else if (status != PackageInstaller.STATUS_SUCCESS) {
                executor.execute {
                    ApiClient.post(
                        appCtx,
                        "/device/app/status",
                        JSONObject().apply {
                            put("status", "failed")
                            put("message", (msg ?: "Install gagal ($status)").take(250))
                        }
                    )
                }
            }
            return
        }

        if (action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            Log.i(TAG, "ParentGuard selesai diperbarui ke v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
            val policy = PolicyManager(appCtx)
            policy.applyBaseline()
            ReportWorker.schedule(appCtx)
            TimeLimitWorker.schedule(appCtx)
            LocationWorker.schedule(appCtx)
            UpdateWorker.schedule(appCtx)

            executor.execute {
                ApiClient.post(
                    appCtx,
                    "/device/app/status",
                    JSONObject().apply {
                        put("status", "installed")
                        put("version_code", BuildConfig.VERSION_CODE)
                        put("version_name", BuildConfig.VERSION_NAME)
                        put("message", "Pembaruan selesai")
                    }
                )
                SyncStateManager.syncWithServer(appCtx, "sync")
            }
        }
    }

    companion object {
        private const val TAG = "PackageReplacedReceiver"
        private val executor = Executors.newSingleThreadExecutor()
    }
}
