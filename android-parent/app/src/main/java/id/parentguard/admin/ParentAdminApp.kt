package id.parentguard.admin

import android.app.Application
import id.parentguard.admin.fcm.NotificationChannels

class ParentAdminApp : Application() {
    override fun onCreate() {
        super.onCreate()
        NotificationChannels.ensureCreated(this)
    }
}
