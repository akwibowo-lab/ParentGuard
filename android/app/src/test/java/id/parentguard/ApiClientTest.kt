package id.parentguard

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
class ApiClientTest {

    private lateinit var context: Context
    private val originalClient = ApiClient.httpClient
    private val originalBaseUrl = ApiClient.baseUrl

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        SecureStorage.setDeviceToken(context, "test-device-token-12345")
        ApiClient.baseUrl = "https://mock.parentguard.local/api"
    }

    @After
    fun tearDown() {
        ApiClient.httpClient = originalClient
        ApiClient.baseUrl = originalBaseUrl
    }

    @Test
    fun sendAlert_sendsCorrectRequestAndParsesSuccess() {
        var capturedUrl = ""
        var capturedAuth = ""
        var capturedBody = ""

        val testClient = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                val req = chain.request()
                capturedUrl = req.url.toString()
                capturedAuth = req.header("Authorization") ?: ""
                val buffer = okio.Buffer()
                req.body?.writeTo(buffer)
                capturedBody = buffer.readUtf8()

                Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(201)
                    .message("Created")
                    .body("""{"id": 42, "status": "alert_logged"}""".toResponseBody("application/json".toMediaType()))
                    .build()
            })
            .build()

        ApiClient.httpClient = testClient

        val details = JSONObject().apply {
            put("consecutive_fails", 5)
            put("lockout_seconds", 30)
        }

        val success = ApiClient.sendAlert(
            context,
            type = "pin_lockout",
            message = "Lockout triggered",
            details = details
        )

        assertTrue(success)
        assertEquals("https://mock.parentguard.local/api/device/alert", capturedUrl)
        assertEquals("Bearer test-device-token-12345", capturedAuth)

        val jsonBody = JSONObject(capturedBody)
        assertEquals("pin_lockout", jsonBody.getString("type"))
        assertEquals("Lockout triggered", jsonBody.getString("message"))
        assertEquals(5, jsonBody.getJSONObject("details").getInt("consecutive_fails"))
        assertEquals(30, jsonBody.getJSONObject("details").getInt("lockout_seconds"))
    }

    @Test
    fun sendAlertAsync_dispatchesAlertOnBackgroundThread() {
        val latch = CountDownLatch(1)
        var capturedSuccess = false

        val testClient = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(201)
                    .message("Created")
                    .body("{}".toResponseBody("application/json".toMediaType()))
                    .build()
            })
            .build()

        ApiClient.httpClient = testClient

        ApiClient.sendAlertAsync(
            context,
            type = "pin_lockout",
            message = "Lockout async"
        ) { ok ->
            capturedSuccess = ok
            latch.countDown()
        }

        assertTrue(latch.await(5, TimeUnit.SECONDS))
        assertTrue(capturedSuccess)
    }

    @Test
    fun sendAlert_handlesServerErrorGracefully() {
        val testClient = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(500)
                    .message("Internal Server Error")
                    .body("error".toResponseBody("text/plain".toMediaType()))
                    .build()
            })
            .build()

        ApiClient.httpClient = testClient

        val success = ApiClient.sendAlert(context, "pin_lockout", "Server error test")
        assertFalse(success)
    }

    @Test
    fun getTimeLimits_parsesValidRules() {
        val jsonResponse = """
            {
                "rules": [
                    { "package_name": "com.instagram.android", "daily_limit_minutes": 60 },
                    { "package_name": "com.google.android.youtube", "daily_limit_minutes": 120 }
                ]
            }
        """.trimIndent()

        val testClient = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(jsonResponse.toResponseBody("application/json".toMediaType()))
                    .build()
            })
            .build()

        ApiClient.httpClient = testClient

        val rules = ApiClient.getTimeLimits(context)
        org.junit.Assert.assertNotNull(rules)
        assertEquals(2, rules!!.size)
        assertEquals("com.instagram.android", rules[0].packageName)
        assertEquals(60, rules[0].dailyLimitMinutes)
        assertEquals("com.google.android.youtube", rules[1].packageName)
        assertEquals(120, rules[1].dailyLimitMinutes)
    }

    @Test
    fun getTimeLimits_handlesServerErrorGracefully() {
        val testClient = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(500)
                    .message("Internal Server Error")
                    .body("error".toResponseBody("text/plain".toMediaType()))
                    .build()
            })
            .build()

        ApiClient.httpClient = testClient

        val rules = ApiClient.getTimeLimits(context)
        org.junit.Assert.assertNull(rules)
    }

    @Test
    fun sendLocation_sendsCorrectRequestAndParsesSuccess() {
        var capturedUrl = ""
        var capturedAuth = ""
        var capturedBody = ""

        val testClient = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                val request = chain.request()
                capturedUrl = request.url.toString()
                capturedAuth = request.header("Authorization") ?: ""

                val buffer = okio.Buffer()
                request.body?.writeTo(buffer)
                capturedBody = buffer.readUtf8()

                Response.Builder()
                    .request(request)
                    .protocol(Protocol.HTTP_1_1)
                    .code(201)
                    .message("Created")
                    .body("""{"status": "location_recorded", "id": 101}""".toResponseBody("application/json".toMediaType()))
                    .build()
            })
            .build()

        ApiClient.httpClient = testClient

        val success = ApiClient.sendLocation(
            context,
            latitude = -6.2088,
            longitude = 106.8456,
            accuracy = 12.5f,
            provider = "gps",
            recordedAt = 1700000000000L
        )

        assertTrue(success)
        assertEquals("https://mock.parentguard.local/api/device/location", capturedUrl)
        assertEquals("Bearer test-device-token-12345", capturedAuth)

        val jsonBody = JSONObject(capturedBody)
        assertEquals(-6.2088, jsonBody.getDouble("latitude"), 0.0001)
        assertEquals(106.8456, jsonBody.getDouble("longitude"), 0.0001)
        assertEquals(12.5, jsonBody.getDouble("accuracy"), 0.01)
        assertEquals("gps", jsonBody.getString("provider"))
        assertEquals(1700000000000L, jsonBody.getLong("recorded_at"))
    }

    @Test
    fun sendLocation_handlesServerErrorGracefully() {
        val testClient = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(500)
                    .message("Internal Server Error")
                    .body("error".toResponseBody("text/plain".toMediaType()))
                    .build()
            })
            .build()

        ApiClient.httpClient = testClient

        val success = ApiClient.sendLocation(
            context,
            latitude = -6.2088,
            longitude = 106.8456
        )

        assertFalse(success)
    }

    @Test
    fun fetchDnsConfig_success_parsesCorrectly() {
        var capturedUrl = ""
        var capturedAuth = ""

        val testClient = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                val req = chain.request()
                capturedUrl = req.url.toString()
                capturedAuth = req.header("Authorization") ?: ""

                Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body("""{"dns_mode":"specified","dns_host":"family.cloudflare-dns.com"}""".toResponseBody("application/json".toMediaType()))
                    .build()
            })
            .build()

        ApiClient.httpClient = testClient

        val config = ApiClient.fetchDnsConfig(context)

        assertEquals("https://mock.parentguard.local/api/device/dns", capturedUrl)
        assertEquals("Bearer test-device-token-12345", capturedAuth)
        assertEquals("specified", config?.dnsMode)
        assertEquals("family.cloudflare-dns.com", config?.dnsHost)
    }

    @Test
    fun fetchDnsConfig_failure_returnsNull() {
        val testClient = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(500)
                    .message("Server Error")
                    .body("error".toResponseBody("text/plain".toMediaType()))
                    .build()
            })
            .build()

        ApiClient.httpClient = testClient

        val config = ApiClient.fetchDnsConfig(context)
        assertEquals(null, config)
    }

    @Test
    fun pairDevice_sendsCorrectRequestAndSavesToken() {
        var capturedUrl = ""
        var capturedAuth = ""
        var capturedBody = ""

        val testClient = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                val req = chain.request()
                capturedUrl = req.url.toString()
                capturedAuth = req.header("Authorization") ?: ""
                val buffer = okio.Buffer()
                req.body?.writeTo(buffer)
                capturedBody = buffer.readUtf8()

                Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body("""{"status":"paired","device_id":1,"device_name":"HP Anak Test"}""".toResponseBody("application/json".toMediaType()))
                    .build()
            })
            .build()

        ApiClient.httpClient = testClient

        val newPairingToken = "new-pairing-token-xyz-987"
        val customUrl = "https://custom.parentguard.test/api"

        val success = ApiClient.pairDevice(context, newPairingToken, customUrl, "TestModel", "Android 14")

        assertTrue(success)
        assertEquals("https://custom.parentguard.test/api/device/pair", capturedUrl)
        assertEquals("Bearer $newPairingToken", capturedAuth)
        assertTrue(capturedBody.contains("TestModel"))
        assertEquals(newPairingToken, SecureStorage.getDeviceToken(context))
        assertEquals("https://custom.parentguard.test/api", SecureStorage.getServerUrl(context))
    }

    @Test
    fun pairDevice_failure_revertsPreviousToken() {
        SecureStorage.setDeviceToken(context, "initial-token-111")

        val testClient = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(401)
                    .message("Unauthorized")
                    .body("error".toResponseBody("text/plain".toMediaType()))
                    .build()
            })
            .build()

        ApiClient.httpClient = testClient

        val failedToken = "invalid-token-222"
        val success = ApiClient.pairDevice(context, failedToken)

        assertFalse(success)
        assertEquals("initial-token-111", SecureStorage.getDeviceToken(context))
    }

    @Test
    fun getDowntimes_success_parsesSchedulesCorrectly() {
        SecureStorage.setDeviceToken(context, "valid-token")

        val jsonResponse = """
            {
                "downtimes": [
                    {
                        "id": 10,
                        "name": "Jam Tidur",
                        "start_time": "21:00",
                        "end_time": "06:00",
                        "days_of_week": [1, 2, 3, 4, 5, 6, 7],
                        "blocked_packages": ["com.tiktok"]
                    }
                ]
            }
        """.trimIndent()

        val testClient = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(jsonResponse.toResponseBody("application/json".toMediaType()))
                    .build()
            })
            .build()

        ApiClient.httpClient = testClient

        val list = ApiClient.getDowntimes(context)
        assertNotNull(list)
        assertEquals(1, list?.size)
        assertEquals(10L, list?.get(0)?.id)
        assertEquals("Jam Tidur", list?.get(0)?.name)
        assertEquals("21:00", list?.get(0)?.startTime)
        assertEquals("06:00", list?.get(0)?.endTime)
        assertEquals(listOf("com.tiktok"), list?.get(0)?.blockedPackages)
    }

    @Test
    fun getGeofences_success_parsesGeofencesCorrectly() {
        SecureStorage.setDeviceToken(context, "valid-token")

        val jsonResponse = """
            {
                "geofences": [
                    {
                        "id": 20,
                        "name": "Rumah",
                        "latitude": -6.2000,
                        "longitude": 106.8000,
                        "radius_meters": 250
                    }
                ]
            }
        """.trimIndent()

        val testClient = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(jsonResponse.toResponseBody("application/json".toMediaType()))
                    .build()
            })
            .build()

        ApiClient.httpClient = testClient

        val list = ApiClient.getGeofences(context)
        assertNotNull(list)
        assertEquals(1, list?.size)
        assertEquals(20L, list?.get(0)?.id)
        assertEquals("Rumah", list?.get(0)?.name)
        assertEquals(-6.2000, list?.get(0)?.latitude ?: 0.0, 0.0001)
        assertEquals(250, list?.get(0)?.radiusMeters)
    }

    @Test
    fun sendBatteryStatus_postsCorrectPayload() {
        var capturedUrl = ""
        var capturedBody = ""

        val testClient = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                val req = chain.request()
                capturedUrl = req.url.toString()
                val buffer = okio.Buffer()
                req.body?.writeTo(buffer)
                capturedBody = buffer.readUtf8()

                Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body("""{"status":"battery_recorded"}""".toResponseBody("application/json".toMediaType()))
                    .build()
            })
            .build()

        ApiClient.httpClient = testClient

        val ok = ApiClient.sendBatteryStatus(context, 75, true)
        assertTrue(ok)
        assertTrue(capturedUrl.endsWith("/device/battery"))
        assertTrue(capturedBody.contains("\"battery_level\":75"))
        assertTrue(capturedBody.contains("\"is_charging\":true"))
    }

    @Test
    fun normalizeBaseUrl_and_resolveBaseUrl_handlesCustomDomainWithoutApiSuffix() {
        assertEquals("https://parentguard.example.com/api", ApiClient.normalizeBaseUrl("https://parentguard.example.com"))
        assertEquals("https://parentguard.example.com/api", ApiClient.normalizeBaseUrl("  https://parentguard.example.com/  "))
        assertEquals("https://parentguard.example.com/api", ApiClient.normalizeBaseUrl("https://parentguard.example.com/api/"))

        // Simulate app process restart where baseUrl resets to DEFAULT_BASE_URL
        SecureStorage.setServerUrl(context, "https://parentguard.example.com")
        ApiClient.baseUrl = ApiClient.DEFAULT_BASE_URL
        assertEquals("https://parentguard.example.com/api", ApiClient.resolveBaseUrl(context))
    }

    @Test
    fun testConnection_sendsDualAuthHeaders_andRecordsLastSync() {
        var capturedUrl = ""
        var capturedBearer = ""
        var capturedFallbackHeader = ""

        ApiClient.httpClient = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                val req = chain.request()
                capturedUrl = req.url.toString()
                capturedBearer = req.header("Authorization") ?: ""
                capturedFallbackHeader = req.header("X-Device-Token") ?: ""
                Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body("""{"status":"ok"}""".toResponseBody("application/json".toMediaType()))
                    .build()
            })
            .build()

        SecureStorage.setLastSyncAt(context, 0L)
        val res = ApiClient.testConnection(
            context,
            customUrl = "https://parentguard.example.com",
            customToken = "  token-with-spaces-777  "
        )

        assertTrue(res.ok)
        assertEquals(200, res.statusCode)
        assertTrue(res.latencyMs >= 1L)
        assertEquals("https://parentguard.example.com/api/device/ping", capturedUrl)
        assertEquals("Bearer token-with-spaces-777", capturedBearer)
        assertEquals("token-with-spaces-777", capturedFallbackHeader)
        assertTrue(SecureStorage.getLastSyncAt(context) > 0L)
    }
}

