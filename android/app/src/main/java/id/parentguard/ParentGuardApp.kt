package id.parentguard

import android.app.Application

class ParentGuardApp : Application() {
    override fun onCreate() {
        super.onCreate()
        UiHelper.applySavedTheme(this)
        ApiClient.init(this)
        ApiClient.syncFcmToken(this)
        AuthSession.registerScreenOffReceiver(this)
        ScreenTimeMonitor.start(this)
        UpdateWorker.schedule(this)
    }
}
