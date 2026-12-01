package id.parentguard

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PairingIntegrationTest {

    @Test
    fun testEndToEndPairingAndAlertDispatchToBackend() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val testToken = "pg_test_pairing_token_0123456789abcdef"
        val serverUrl = "http://10.0.2.2:8000/api"

        // 1. Eksekusi pairing handshake ke backend server
        val paired = ApiClient.pairDevice(
            ctx = context,
            token = testToken,
            customBaseUrl = serverUrl,
            deviceModel = "AVD Pixel API 34",
            osVersion = "Android 14"
        )
        assertTrue("Pairing ke backend harus berhasil (return true)", paired)
        assertEquals("Token harus tersimpan di SecureStorage", testToken, SecureStorage.getDeviceToken(context))

        // 2. Kirim alert lockout darurat dari HP ke backend
        val alertPayload = JSONObject().apply {
            put("attempts", 5)
            put("source", "AVD_Instrumentation_Test")
        }
        val alertSuccess = ApiClient.post(
            ctx = context,
            path = "/device/alert",
            body = JSONObject().apply {
                put("type", "pin_lockout")
                put("message", "Uji coba PIN lockout dari AVD API 34")
                put("details", alertPayload)
            }
        )
        assertTrue("Pengiriman alert lockout harus berhasil ke backend", alertSuccess)
    }
}

