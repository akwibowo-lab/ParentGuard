package id.parentguard

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import org.json.JSONObject

/**
 * Jaring pengaman: setiap aplikasi baru yang terpasang otomatis dikunci oleh Device Owner
 * dan dilaporkan ke backend orang tua. Pembaruan aplikasi (EXTRA_REPLACING) diabaikan.
 */
class PackageAddedReceiver(
    private val policyFactory: (Context) -> PolicyManager = { PolicyManager(it) },
    private val alertSender: (Context, String, String, JSONObject) -> Unit = { ctx, type, msg, details ->
        ApiClient.sendAlertAsync(ctx, type, msg, details)
    }
) : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != Intent.ACTION_PACKAGE_ADDED) return
        if (intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)) return

        val pkg = intent.data?.schemeSpecificPart?.trim().orEmpty()
        if (pkg.isEmpty() || pkg == context.packageName) return

        val policy = policyFactory(context)
        if (!policy.isOwner()) return

        val locked = policy.setAppLocked(pkg, true)
        Log.i(TAG, "Auto-lock aplikasi baru $pkg: $locked")

        val details = JSONObject().apply {
            put("package", pkg)
            put("auto_locked", locked)
        }
        alertSender(
            context,
            "new_app_installed",
            "Aplikasi baru terpasang dan otomatis dikunci: $pkg",
            details
        )
    }

    companion object {
        private const val TAG = "PackageAddedReceiver"
    }
}
