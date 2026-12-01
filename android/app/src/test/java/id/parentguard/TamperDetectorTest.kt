package id.parentguard

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.location.Location
import android.os.UserManager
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
class TamperDetectorTest {

    private lateinit var context: Context
    private val originalClient = ApiClient.httpClient
    private val originalBaseUrl = ApiClient.baseUrl

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        SecureStorage.setDeviceToken(context, "test-tamper-token")
        ApiClient.baseUrl = "https://mock.parentguard.local/api"
    }

    @After
    fun tearDown() {
        ApiClient.httpClient = originalClient
        ApiClient.baseUrl = originalBaseUrl
    }

    @Test
    fun checkIntegrity_detectsNonDeviceOwnerInDefaultContext() {
        val result = TamperDetector.checkIntegrity(context, autoRemedy = false, notifyServer = false)

        assertTrue(result.isCompromised)
        assertTrue(result.violations.contains("not_device_owner") || result.violations.contains("admin_not_active"))
        assertFalse(result.autoRemedied)
    }

    @Test
    fun isLocationMocked_detectsMockLocation() {
        val normalLocation = Location("gps").apply {
            latitude = -6.2
            longitude = 106.8
            time = System.currentTimeMillis()
        }
        val mockLocation = Location("fake_gps").apply {
            latitude = -6.2
            longitude = 106.8
            time = System.currentTimeMillis()
        }

        assertFalse(TamperDetector.isLocationMocked(normalLocation))
        assertTrue(TamperDetector.isLocationMocked(mockLocation))
    }

    @Test
    fun checkMockLocation_sendsAlertWhenMocked() {
        var alertSent = false
        var alertType = ""
        var alertMsg = ""

        ApiClient.httpClient = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                val request = chain.request()
                if (request.url.encodedPath.endsWith("/device/alert")) {
                    alertSent = true
                    val buffer = okio.Buffer()
                    request.body?.writeTo(buffer)
                    val json = JSONObject(buffer.readUtf8())
                    alertType = json.optString("type")
                    alertMsg = json.optString("message")
                }
                Response.Builder()
                    .request(request)
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body("{\"status\":\"ok\"}".toResponseBody("application/json".toMediaType()))
                    .build()
            })
            .build()

        val mockLoc = Location("mock").apply {
            latitude = -6.175392
            longitude = 106.827153
            time = System.currentTimeMillis()
        }

        val isMock = TamperDetector.checkMockLocation(context, mockLoc)
        assertTrue(isMock)

        Thread.sleep(100)
        assertTrue(alertSent)
        assertEquals("tamper_detected", alertType)
        assertTrue(alertMsg.contains("lokasi tiruan", ignoreCase = true))
    }

    @Test
    fun checkIntegrity_skipsModifyAccountsViolationWhenUnlockedByParent() {
        context.getSharedPreferences("pg_state", Context.MODE_PRIVATE).edit().clear().commit()
        val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
        val admin = ComponentName(context, AdminReceiver::class.java)
        shadowOf(dpm).setDeviceOwner(admin)

        val policyManager = PolicyManager(context)
        policyManager.applyBaseline()
        assertTrue(policyManager.setAccountsLocked(false))

        val result = TamperDetector.checkIntegrity(context, autoRemedy = false, notifyServer = false)
        assertFalse(
            "DISALLOW_MODIFY_ACCOUNTS should not be flagged when KEY_ACCOUNTS_LOCKED is false",
            result.violations.contains("restriction_missing:${UserManager.DISALLOW_MODIFY_ACCOUNTS}")
        )
    }

    @Test
    fun checkIntegrity_flagsModifyAccountsViolationWhenLockedButRestrictionMissing() {
        context.getSharedPreferences("pg_state", Context.MODE_PRIVATE).edit().clear().commit()
        val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
        val admin = ComponentName(context, AdminReceiver::class.java)
        shadowOf(dpm).setDeviceOwner(admin)

        val policyManager = PolicyManager(context)
        policyManager.applyBaseline()
        dpm.clearUserRestriction(admin, UserManager.DISALLOW_MODIFY_ACCOUNTS)

        val result = TamperDetector.checkIntegrity(context, autoRemedy = false, notifyServer = false)
        assertTrue(
            "DISALLOW_MODIFY_ACCOUNTS should be flagged when KEY_ACCOUNTS_LOCKED is true and restriction is missing",
            result.violations.contains("restriction_missing:${UserManager.DISALLOW_MODIFY_ACCOUNTS}")
        )
    }
}
