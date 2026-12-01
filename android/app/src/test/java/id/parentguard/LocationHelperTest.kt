package id.parentguard

import android.app.NotificationManager
import android.content.Context
import android.location.Location
import android.location.LocationManager
import android.os.Build
import androidx.test.core.app.ApplicationProvider
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class LocationHelperTest {

    private lateinit var context: Context
    private val originalClient = ApiClient.httpClient
    private val originalBaseUrl = ApiClient.baseUrl

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        SecureStorage.setDeviceToken(context, "dummy-loc-token")
        ApiClient.baseUrl = "https://mock.parentguard.local/api"
    }

    @After
    fun tearDown() {
        ApiClient.httpClient = originalClient
        ApiClient.baseUrl = originalBaseUrl
    }

    @Test
    fun buildTransparentNotification_hasRequiredChannelAndContent() {
        val notification = LocationHelper.buildTransparentNotification(context)

        assertNotNull(notification)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channel = nm.getNotificationChannel(LocationHelper.CHANNEL_ID)
            assertNotNull(channel)
            assertEquals("Pemantauan Lokasi (Transparan)", channel.name)
        }

        val shadowNotification = shadowOf(notification)
        assertEquals("ParentGuard: Pemantauan Lokasi Aktif", shadowNotification.contentTitle)
        assertTrue(shadowNotification.contentText.toString().contains("transparan"))
        assertTrue((notification.flags and android.app.Notification.FLAG_ONGOING_EVENT) != 0)
    }

    @Test
    fun getBestLocation_retrievesLocationFromEnabledProvider() {
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val shadowLm = shadowOf(lm)

        shadowLm.setProviderEnabled(LocationManager.GPS_PROVIDER, true)

        val mockLocation = Location(LocationManager.GPS_PROVIDER).apply {
            latitude = -7.250445
            longitude = 112.768845
            accuracy = 8.0f
            time = 1700000005000L
        }
        shadowLm.setLastKnownLocation(LocationManager.GPS_PROVIDER, mockLocation)

        val best = LocationHelper.getBestLocation(context)
        assertNotNull(best)
        assertEquals(-7.250445, best!!.latitude, 0.0001)
        assertEquals(112.768845, best.longitude, 0.0001)
        assertEquals(8.0f, best.accuracy, 0.01f)
    }

    @Test
    fun reportLocation_sendsLocationThroughApiClient() {
        var capturedBody = ""
        val testClient = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                val request = chain.request()
                val buffer = okio.Buffer()
                request.body?.writeTo(buffer)
                capturedBody = buffer.readUtf8()

                Response.Builder()
                    .request(request)
                    .protocol(Protocol.HTTP_1_1)
                    .code(201)
                    .message("Created")
                    .body("""{"status":"location_recorded","id":99}""".toResponseBody("application/json".toMediaType()))
                    .build()
            })
            .build()

        ApiClient.httpClient = testClient

        val loc = Location(LocationManager.GPS_PROVIDER).apply {
            latitude = -6.175392
            longitude = 106.827153
            accuracy = 5.0f
            time = 1700000010000L
        }

        val success = LocationHelper.reportLocation(context, loc)
        assertTrue(success)

        val json = JSONObject(capturedBody)
        assertEquals(-6.175392, json.getDouble("latitude"), 0.0001)
        assertEquals(106.827153, json.getDouble("longitude"), 0.0001)
        assertEquals(5.0, json.getDouble("accuracy"), 0.01)
        assertEquals("gps", json.getString("provider"))
    }
}

