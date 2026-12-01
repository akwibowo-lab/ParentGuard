package id.parentguard

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.security.SecureRandom

@RunWith(RobolectricTestRunner::class)
class PinAuthManagerTest {

    private lateinit var context: Context
    private lateinit var pinAuthManager: PinAuthManager

    // Fixture PIN acak dinamis 7-digit per eksekusi tes
    private lateinit var fixtureRealPin: String
    private lateinit var fixtureDecoyPin: String

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        SecureStorage.clearAllPins(context)
        pinAuthManager = PinAuthManager(context)

        val rng = SecureRandom()
        // Buat PIN asli (7-digit) dan PIN decoy (6-digit)
        val pin1 = (1000000 + rng.nextInt(8999999)).toString()
        val pin2 = (100000 + rng.nextInt(899999)).toString()
        fixtureRealPin = pin1
        fixtureDecoyPin = pin2

        // Lakukan setup awal dengan fixture
        val setupResult = pinAuthManager.setupPins(
            realPin = fixtureRealPin,
            confirmReal = fixtureRealPin,
            decoyPin = fixtureDecoyPin,
            confirmDecoy = fixtureDecoyPin
        )
        assertTrue(setupResult is PinSetupResult.Success)
    }

    @Test
    fun authenticate_correctRealPin_returnsReal() {
        val result = pinAuthManager.authenticate(fixtureRealPin)
        assertEquals(PinAuthResult.REAL, result)
    }

    @Test
    fun authenticate_correctDecoyPin_returnsDecoy() {
        val result = pinAuthManager.authenticate(fixtureDecoyPin)
        assertEquals(PinAuthResult.DECOY, result)
    }

    @Test
    fun authenticate_invalidPin_returnsInvalid() {
        val wrongPin = if (fixtureRealPin.endsWith("1")) "0000002" else "0000001"
        val result = pinAuthManager.authenticate(wrongPin)
        assertEquals(PinAuthResult.INVALID, result)
    }

    @Test
    fun authenticate_wrongLength_returnsInvalid() {
        val result = pinAuthManager.authenticate("123")
        assertEquals(PinAuthResult.INVALID, result)
    }

    @Test
    fun setup_rejectedWhenPinAlreadyConfigured() {
        assertTrue(pinAuthManager.isPinConfigured())
        val duplicateSetup = pinAuthManager.setupPins(
            realPin = "9876543",
            confirmReal = "9876543",
            decoyPin = "876543",
            confirmDecoy = "876543"
        )
        assertTrue("Setup harus ditolak jika PIN sudah ada", duplicateSetup is PinSetupResult.Error)
    }

    @Test
    fun setup_rejectedWhenConfirmationMismatchOrEqual() {
        SecureStorage.clearAllPins(context)
        assertFalse(pinAuthManager.isPinConfigured())

        // Konfirmasi tidak cocok
        val mismatchResult = pinAuthManager.setupPins(
            realPin = "3456789",
            confirmReal = "3456780",
            decoyPin = "456789",
            confirmDecoy = "456789"
        )
        assertTrue(mismatchResult is PinSetupResult.Error)

        // PIN decoy harus 6 digit, ditolak jika 7 digit
        val decoy7Result = pinAuthManager.setupPins(
            realPin = "3456789",
            confirmReal = "3456789",
            decoyPin = "1234567",
            confirmDecoy = "1234567"
        )
        assertTrue(decoy7Result is PinSetupResult.Error)
    }

    @Test
    fun lockout_triggeredAfterFiveConsecutiveFailures() {
        val wrongPin = "9999999"

        // 4 kali salah -> INVALID
        for (i in 1..4) {
            val res = pinAuthManager.authenticate(wrongPin)
            assertEquals(PinAuthResult.INVALID, res)
        }

        // Percobaan ke-5 salah -> LOCKED_OUT
        val fifthRes = pinAuthManager.authenticate(wrongPin)
        assertEquals(PinAuthResult.LOCKED_OUT, fifthRes)

        // Percobaan berikutnya selama masa lockout langsung ditolak LOCKED_OUT
        assertTrue(pinAuthManager.getRemainingLockoutSeconds() > 0)
        val lockedRes = pinAuthManager.authenticate(wrongPin)
        assertEquals(PinAuthResult.LOCKED_OUT, lockedRes)

        // Total failed attempts tercatat untuk pelaporan dashboard
        assertEquals(5, SecureStorage.getTotalFailedAttempts(context))
    }

    @Test
    fun authenticate_triggersAlertCallback_whenLockoutOccurs() {
        var alertCount = 0
        var recordedType = ""
        var recordedMessage = ""
        var recordedFails = 0
        var recordedLockoutSec = 0L

        val customAuthManager = PinAuthManager(context) { type, message, details ->
            alertCount++
            recordedType = type
            recordedMessage = message
            recordedFails = details.optInt("consecutive_fails")
            recordedLockoutSec = details.optLong("lockout_seconds")
        }

        val wrongPin = "0000000"

        // 1..4 kegagalan: belum lockout, alertSender tidak boleh dipanggil
        for (i in 1..4) {
            val res = customAuthManager.authenticate(wrongPin)
            assertEquals(PinAuthResult.INVALID, res)
            assertEquals(0, alertCount)
        }

        // Percobaan ke-5: lockout terpicu, alertSender wajib dipanggil tepat 1 kali
        val res = customAuthManager.authenticate(wrongPin)
        assertEquals(PinAuthResult.LOCKED_OUT, res)
        assertEquals(1, alertCount)
        assertEquals("pin_lockout", recordedType)
        assertTrue(recordedMessage.contains("5 kali"))
        assertEquals(5, recordedFails)
        assertEquals(30L, recordedLockoutSec)

        // Percobaan ke-6 saat masih terkunci: langsung LOCKED_OUT tanpa memicu spam alert berulang
        val spamAttempt = customAuthManager.authenticate(wrongPin)
        assertEquals(PinAuthResult.LOCKED_OUT, spamAttempt)
        assertEquals(1, alertCount)
    }

    @Test
    fun decoy_doesNotAlterRealPolicy() {
        val realController = RealPolicyController(context)
        val decoyController = DecoyPolicyController(context)

        val initialRealLocked = realController.getLockedPackages()
        val testPkg = "com.example.unauthorized.app"

        // Decoy controller menambahkan package ke lock dummy
        val decoyRes = decoyController.setAppLocked(testPkg, true)
        assertTrue(decoyRes)
        assertTrue(decoyController.getLockedPackages().contains(testPkg))

        // Real controller tidak boleh terpengaruh
        assertFalse(realController.getLockedPackages().contains(testPkg))
        assertEquals(initialRealLocked, realController.getLockedPackages())

        // Decoy selalu melaporkan 0 failed attempts
        SecureStorage.setTotalFailedAttempts(context, 7)
        assertEquals(7, realController.getFailedPinAttempts())
        assertEquals(0, decoyController.getFailedPinAttempts())

        // Reset via decoy tidak menghapus count asli
        decoyController.resetFailedPinAttempts()
        assertEquals(7, realController.getFailedPinAttempts())

        // Reset via real controller mengosongkan count
        realController.resetFailedPinAttempts()
        assertEquals(0, realController.getFailedPinAttempts())
    }

    @Test
    fun authenticate_withDecoyPin_dispatchesDecoyLoginAlert() {
        var recordedType = ""
        var recordedMessage = ""
        val customAuthManager = PinAuthManager(context) { type, message, _ ->
            recordedType = type
            recordedMessage = message
        }

        val res = customAuthManager.authenticate(fixtureDecoyPin)
        assertEquals(PinAuthResult.DECOY, res)
        assertEquals("decoy_login", recordedType)
        assertTrue(recordedMessage.contains("decoy", ignoreCase = true))
    }
}
