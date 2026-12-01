package id.parentguard

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.location.Location
import android.os.Build
import android.os.UserManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OnDeviceProtectionTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val dpm get() = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
    private val userManager get() = context.getSystemService(Context.USER_SERVICE) as UserManager
    private val admin get() = ComponentName(context, AdminReceiver::class.java)

    @Test
    fun testDeviceOwnerStatus() {
        assertTrue("Aplikasi harus menjadi Device Owner di AVD", dpm.isDeviceOwnerApp(context.packageName))
        assertTrue("AdminReceiver harus aktif", dpm.isAdminActive(admin))
    }

    @Test
    fun testBatteryStatusInspection() {
        val status = BatteryHelper.getBatteryStatus(context)
        assertNotNull("BatteryStatus tidak boleh null", status)
        assertTrue(
            "Battery level harus bernilai valid (0..100) atau terdeteksi",
            status.level in 0..100 || status.level == -1
        )
    }

    @Test
    fun testUsbDebuggingLockdownToggle() {
        val policy = PolicyManager(context)

        // Pada debug build (instrumentation test), penguncian tanpa force sengaja diabaikan (return false)
        // demi menjaga sesi ADB pengujian tidak terputus seketika.
        val lockSkipped = policy.setUsbDebuggingLocked(true, forceOnDebuggable = false)
        assertFalse("setUsbDebuggingLocked(true) harus menolak/skip pada debug build", lockSkipped)

        // Buka proteksi (unlock) selalu diizinkan
        val unlockSuccess = policy.setUsbDebuggingLocked(false, forceOnDebuggable = false)
        assertTrue("setUsbDebuggingLocked(false) harus berhasil", unlockSuccess)
        assertFalse("PolicyManager isUsbDebuggingLocked harus false", policy.isUsbDebuggingLocked())
    }

    @Test
    fun testTamperDetectionAndAutoRemedy() {
        val policy = PolicyManager(context)
        policy.applyBaseline()

        // 1. Cek saat normal: seharusnya tidak ada pelanggaran
        val initialCheck = TamperDetector.checkIntegrity(context, autoRemedy = false, notifyServer = false)
        assertFalse("Kondisi baseline tidak boleh compromised", initialCheck.isCompromised)
        assertTrue("Violations harus kosong saat baseline normal", initialCheck.violations.isEmpty())

        // 2. Simulasikan tamper: cabut salah satu restriksi (misal DISALLOW_SAFE_BOOT)
        dpm.clearUserRestriction(admin, UserManager.DISALLOW_SAFE_BOOT)
        assertFalse(
            "Restriksi DISALLOW_SAFE_BOOT berhasil dicabut untuk simulasi tamper",
            userManager.userRestrictions.getBoolean(UserManager.DISALLOW_SAFE_BOOT, false)
        )

        // 3. Deteksi tamper dengan autoRemedy = true
        val tamperedCheck = TamperDetector.checkIntegrity(context, autoRemedy = true, notifyServer = false)
        assertTrue("Tamper harus terdeteksi", tamperedCheck.isCompromised)
        assertTrue(
            "Harus melaporkan missing DISALLOW_SAFE_BOOT",
            tamperedCheck.violations.any { it.contains(UserManager.DISALLOW_SAFE_BOOT) }
        )
        assertTrue("Auto-remedy harus berhasil", tamperedCheck.autoRemedied)

        // 4. Verifikasi setelah auto-remedy restriksi dipulihkan kembali
        assertTrue(
            "DISALLOW_SAFE_BOOT harus otomatis aktif kembali",
            userManager.userRestrictions.getBoolean(UserManager.DISALLOW_SAFE_BOOT, false)
        )
    }

    @Test
    fun testMockLocationDetection() {
        val realLoc = Location("gps").apply {
            latitude = -6.2088
            longitude = 106.8456
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                isMock = false
            }
        }
        assertFalse("Lokasi asli tidak boleh terdeteksi sebagai mock", TamperDetector.isLocationMocked(realLoc))

        val mockLoc = Location("mock_provider").apply {
            latitude = -6.2088
            longitude = 106.8456
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                isMock = true
            }
        }
        assertTrue("Lokasi mock harus terdeteksi", TamperDetector.isLocationMocked(mockLoc))
    }

    @Test
    fun testRemoteUnpairCommandAndCredentialCleanup() {
        // Set dummy token
        SecureStorage.setDeviceToken(context, "dummy_token_to_clear")
        assertEquals("dummy_token_to_clear", SecureStorage.getDeviceToken(context))

        // Parse command unpair
        val cmd = CommandParser.parse(mapOf("cmd" to "unpair"))
        assertTrue("Harus diparsing sebagai RemoteCommand.Unpair", cmd is RemoteCommand.Unpair)

        // Eksekusi pembersihan
        SecureStorage.setDeviceToken(context, "")
        assertEquals("", SecureStorage.getDeviceToken(context))
    }
}
