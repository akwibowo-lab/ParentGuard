package id.parentguard.admin.fcm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.work.Data
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager

class TimeExtensionActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != ACTION_APPROVE && action != ACTION_REJECT) return

        val deviceId = intent.getLongExtra(EXTRA_DEVICE_ID, -1L)
        val requestId = intent.getLongExtra(EXTRA_REQUEST_ID, -1L)
        if (deviceId <= 0 || requestId <= 0) return

        val input = Data.Builder()
            .putBoolean(TimeExtensionActionWorker.KEY_APPROVE, action == ACTION_APPROVE)
            .putLong(TimeExtensionActionWorker.KEY_DEVICE_ID, deviceId)
            .putLong(TimeExtensionActionWorker.KEY_REQUEST_ID, requestId)
            .putString(TimeExtensionActionWorker.KEY_APP_NAME, intent.getStringExtra(EXTRA_APP_NAME).orEmpty())
            .putInt(TimeExtensionActionWorker.KEY_MINUTES, intent.getIntExtra(EXTRA_MINUTES, 15))
            .putInt(TimeExtensionActionWorker.KEY_NOTIFICATION_ID, intent.getIntExtra(EXTRA_NOTIFICATION_ID, 0))
            .build()

        val work = OneTimeWorkRequestBuilder<TimeExtensionActionWorker>()
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .setInputData(input)
            .build()

        WorkManager.getInstance(context).enqueue(work)
    }

    companion object {
        const val ACTION_APPROVE = "id.parentguard.admin.ACTION_APPROVE_EXTENSION"
        const val ACTION_REJECT = "id.parentguard.admin.ACTION_REJECT_EXTENSION"
        const val EXTRA_DEVICE_ID = "extra_device_id"
        const val EXTRA_REQUEST_ID = "extra_request_id"
        const val EXTRA_APP_NAME = "extra_app_name"
        const val EXTRA_MINUTES = "extra_minutes"
        const val EXTRA_NOTIFICATION_ID = "extra_notification_id"
    }
}
