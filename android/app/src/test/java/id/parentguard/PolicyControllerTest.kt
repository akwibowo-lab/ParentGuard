package id.parentguard

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PolicyControllerTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("pg_decoy_state", Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences("pg_state", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test
    fun decoyPolicyController_propertiesAndActions() {
        val decoyController = DecoyPolicyController(context)

        assertTrue("Decoy controller must report isDecoy = true", decoyController.isDecoy)
        assertTrue("Decoy controller must mimic active device owner", decoyController.isDeviceOwner())
        assertTrue("Initially decoy locked apps must be empty", decoyController.getLockedPackages().isEmpty())

        // Lock a package in decoy
        val lockResult = decoyController.setAppLocked("com.test.app", true)
        assertTrue(lockResult)
        assertTrue(decoyController.getLockedPackages().contains("com.test.app"))

        // Ensure real state is NOT modified by decoy
        val realPrefs = context.getSharedPreferences("pg_state", Context.MODE_PRIVATE)
        val realLocked = realPrefs.getStringSet("locked", emptySet()) ?: emptySet()
        assertFalse("Real preferences must not be affected by decoy controller", realLocked.contains("com.test.app"))

        // Unlock in decoy
        val unlockResult = decoyController.setAppLocked("com.test.app", false)
        assertTrue(unlockResult)
        assertFalse(decoyController.getLockedPackages().contains("com.test.app"))

        // Actions like lockDeviceNow and applyBaseline return true safely
        assertTrue(decoyController.lockDeviceNow())
        assertTrue(decoyController.applyBaseline())

        // Decoy DNS management
        assertTrue(decoyController.setPrivateDns(PolicyManager.DNS_MODE_SPECIFIED, "family.cloudflare-dns.com"))
        assertEquals("family.cloudflare-dns.com", decoyController.getPrivateDnsHost())
        assertEquals(PolicyManager.DNS_MODE_SPECIFIED, decoyController.getPrivateDnsMode())

        val realDnsHost = realPrefs.getString("dns_host", null)
        assertNull("Real DNS preferences must not be affected by decoy controller", realDnsHost)

        // Decoy pairing behavior
        assertTrue(decoyController.isPaired())
        assertTrue(decoyController.getPairingStatusText().contains("Terhubung"))
        assertTrue(decoyController.savePairing("fake_token", "https://fake.url"))
        assertTrue(decoyController.sendTestPinAlert())

        // Decoy USB debugging lock
        assertTrue(decoyController.isUsbDebuggingLocked())
        assertTrue(decoyController.setUsbDebuggingLocked(false))
        assertFalse(decoyController.isUsbDebuggingLocked())

        // Decoy accounts lock
        assertTrue(decoyController.isAccountsLocked())
        assertTrue(decoyController.setAccountsLocked(false))
        assertFalse(decoyController.isAccountsLocked())
        assertTrue(decoyController.setAccountsLocked(true))
        assertTrue(decoyController.isAccountsLocked())
    }

    @Test
    fun realPolicyController_properties() {
        val realController = RealPolicyController(context)
        assertFalse("Real controller must report isDecoy = false", realController.isDecoy)
        assertNull(realController.getPrivateDnsHost())
        assertEquals(PolicyManager.DNS_MODE_OPPORTUNISTIC, realController.getPrivateDnsMode())
        assertFalse(realController.isUsbDebuggingLocked())
        assertFalse(realController.setUsbDebuggingLocked(true))
        assertTrue(realController.isAccountsLocked())
        assertFalse(realController.setAccountsLocked(false))

        // Initial real pairing status when no token
        SecureStorage.setDeviceToken(context, "")
        assertFalse(realController.isPaired())
        assertTrue(realController.getPairingStatusText().contains("Belum Terhubung"))

        SecureStorage.setDeviceToken(context, "my-test-token-777")
        assertTrue(realController.isPaired())
        assertTrue(realController.getPairingStatusText().contains("Terhubung"))
        assertFalse(realController.getPairingStatusText().contains("my-test-"))
        assertEquals("", realController.getPairingToken())
    }

    @Test
    fun decoyPolicyController_mirrorsInitialRealLockedApps_withoutModifyingRealState() {
        val realPrefs = context.getSharedPreferences("pg_state", Context.MODE_PRIVATE)
        realPrefs.edit().putStringSet("locked", setOf("com.instagram.android", "com.tiktok.app")).commit()

        val decoyController = DecoyPolicyController(context)
        val decoyLocked = decoyController.getLockedPackages()
        assertEquals(setOf("com.instagram.android", "com.tiktok.app"), decoyLocked)

        // Child "unlocks" Instagram in decoy -> only decoy prefs change, real prefs remain untouched
        assertTrue(decoyController.setAppLocked("com.instagram.android", false))
        assertEquals(setOf("com.tiktok.app"), decoyController.getLockedPackages())
        assertEquals(
            setOf("com.instagram.android", "com.tiktok.app"),
            realPrefs.getStringSet("locked", emptySet())
        )
    }
}
