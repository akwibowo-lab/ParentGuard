package id.parentguard

import android.content.Context
import android.content.Intent
import android.os.BatteryManager
import androidx.test.core.app.ApplicationProvider
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class BatteryHelperTest {

    private lateinit var context: Context
    private val originalClient = ApiClient.httpClient
    private val originalBaseUrl = ApiClient.baseUrl

    private var requestCount = 0
    private var lastCapturedUrl = ""
    private var lastCapturedBody = ""

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("pg_state", Context.MODE_PRIVATE).edit().clear().commit()
        SecureStorage.setDeviceToken(context, "test-battery-token-123")

        requestCount = 0
        lastCapturedUrl = ""
        lastCapturedBody = ""

        ApiClient.baseUrl = "https://mock.parentguard.local/api"
        ApiClient.httpClient = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                val req = chain.request()
                requestCount++
                lastCapturedUrl = req.url.toString()
                val buffer = okio.Buffer()
                req.body?.writeTo(buffer)
                lastCapturedBody = buffer.readUtf8()

                Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(201)
                    .message("OK")
                    .body("""{"status": "ok"}""".toResponseBody("application/json".toMediaType()))
                    .build()
            })
            .build()
    }

    @After
    fun tearDown() {
        ApiClient.httpClient = originalClient
        ApiClient.baseUrl = originalBaseUrl
    }

    @Test
    fun getBatteryStatus_returnsDefaultValuesWhenNoStickyBroadcast() {
        val status = BatteryHelper.getBatteryStatus(context)
        assertNotNull(status)
        // Tanpa sticky intent broadcast di Robolectric, level adalah -1
        assertEquals(-1, status.level)
        assertFalse(status.isCharging)
    }

    @Test
    fun checkAndSendAlertIfNeeded_doesNotTriggerWhenBatteryNormal() {
        val status = BatteryStatus(level = 50, isCharging = false, plugged = 0)
        val triggered = BatteryHelper.checkAndSendAlertIfNeeded(context, status)
        assertFalse(triggered)
        assertEquals(0, requestCount)
    }

    @Test
    fun checkAndSendAlertIfNeeded_doesNotTriggerWhenCharging() {
        val status = BatteryStatus(level = 10, isCharging = true, plugged = BatteryManager.BATTERY_PLUGGED_AC)
        val triggered = BatteryHelper.checkAndSendAlertIfNeeded(context, status)
        assertFalse(triggered)
        assertEquals(0, requestCount)
    }

    @Test
    fun checkAndSendAlertIfNeeded_triggersWhenCriticalAndNotCharging() {
        val status = BatteryStatus(level = 12, isCharging = false, plugged = 0)
        val triggered = BatteryHelper.checkAndSendAlertIfNeeded(context, status)

        assertTrue(triggered)
        assertEquals(1, requestCount)
        assertTrue(lastCapturedUrl.endsWith("/device/alert"))
        assertTrue(lastCapturedBody.contains("\"type\":\"low_battery\""))
        assertTrue(lastCapturedBody.contains("12%"))
    }

    @Test
    fun checkAndSendAlertIfNeeded_isThrottledWithin30Minutes() {
        val status1 = BatteryStatus(level = 14, isCharging = false, plugged = 0)
        val triggered1 = BatteryHelper.checkAndSendAlertIfNeeded(context, status1)
        assertTrue(triggered1)
        assertEquals(1, requestCount)

        // Panggilan kedua 5 menit kemudian
        val status2 = BatteryStatus(level = 13, isCharging = false, plugged = 0)
        val triggered2 = BatteryHelper.checkAndSendAlertIfNeeded(context, status2)
        assertFalse("Alert should be throttled within 30 minutes", triggered2)
        assertEquals(1, requestCount) // Tidak ada request alert kedua
    }

    @Test
    fun reportBatteryStatus_sendsBatteryEndpoint() {
        // We can test reporting directly
        val ok = ApiClient.sendBatteryStatus(context, 45, true)
        assertTrue(ok)
        assertEquals(1, requestCount)
        assertTrue(lastCapturedUrl.endsWith("/device/battery"))
        assertTrue(lastCapturedBody.contains("\"battery_level\":45"))
        assertTrue(lastCapturedBody.contains("\"is_charging\":true"))
    }

    @Test
    fun batteryReceiver_receivesLowBatteryBroadcastWithoutCrash() {
        val receiver = BatteryReceiver()
        val intent = Intent(Intent.ACTION_BATTERY_LOW)
        receiver.onReceive(context, intent)
    }
}
