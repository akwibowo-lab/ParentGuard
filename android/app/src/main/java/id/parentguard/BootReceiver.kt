package id.parentguard

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val policy = PolicyManager(context)
        policy.applyBaseline()
        TamperDetector.checkIntegrity(context)
        ReportWorker.schedule(context)
        TimeLimitWorker.schedule(context)
        TimeLimitWorker.runNow(context)
        LocationWorker.schedule(context)
        UpdateWorker.schedule(context)
        SchoolTimeManager.ensureCleanStateAtBoot(context)
        if (policy.isAnyDeviceLocked()) {
            DeviceLockActivity.launch(context)
        } else if (!SchoolTimeManager.isActive(context)) {
            policy.setRemoteDeviceLocked(false)
            policy.setDowntimeDeviceLocked(false)
        }
    }
}
