package id.parentguard.admin.fcm

import android.content.Context
import android.os.Build
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging
import id.parentguard.admin.BuildConfig
import id.parentguard.admin.data.api.ApiClient
import id.parentguard.admin.data.local.SecurePrefs
import id.parentguard.admin.data.model.PushTokenRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

object PushTokenRegistrar {

    fun requestAndSync(context: Context) {
        val apps = try {
            FirebaseApp.getApps(context)
        } catch (_: Throwable) {
            emptyList()
        }
        if (apps.isEmpty()) return

        try {
            FirebaseMessaging.getInstance().token.addOnSuccessListener { token ->
                if (token.isNullOrBlank()) return@addOnSuccessListener
                val prefs = SecurePrefs(context)
                prefs.fcmToken = token
                CoroutineScope(Dispatchers.IO).launch {
                    syncTokenToServer(context, token)
                }
            }
        } catch (_: Throwable) {
            // Abaikan bila google-services.json belum dipasang
        }
    }

    suspend fun syncTokenToServer(context: Context, token: String) {
        val prefs = SecurePrefs(context)
        if (prefs.authToken.isNullOrBlank()) return
        runCatching {
            val deviceName = "${Build.MANUFACTURER} ${Build.MODEL}".trim()
            ApiClient.create(prefs).registerPushToken(
                PushTokenRequest(
                    fcmToken = token,
                    deviceName = deviceName,
                    appVersion = BuildConfig.VERSION_NAME,
                ),
            )
        }
    }
}
