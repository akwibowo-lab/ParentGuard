package id.parentguard

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.os.UserManager
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class PolicyManagerTest {

    private lateinit var context: Context
    private lateinit var policyManager: PolicyManager

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("pg_state", Context.MODE_PRIVATE).edit().clear().commit()
        policyManager = PolicyManager(context)
    }

    @Test
    fun isOwner_returnsFalseWhenNotConfiguredAsDeviceOwner() {
        assertFalse(policyManager.isOwner())
    }

    @Test
    fun setAppLocked_returnsFalseSafelyWhenNotDeviceOwner() {
        val result = policyManager.setAppLocked("com.example.youtube", true)
        assertFalse("setAppLocked should safely return false when not device owner", result)
    }

    @Test
    fun setAppLocked_cannotLockSelfPackage() {
        val result = policyManager.setAppLocked(context.packageName, true)
        assertFalse("ParentGuard cannot lock its own package", result)
    }

    @Test
    fun lockDeviceNow_returnsFalseSafelyWhenNotDeviceOwner() {
        val result = policyManager.lockDeviceNow()
        assertFalse("lockDeviceNow should return false when not device owner", result)
    }

    @Test
    fun applyBaseline_doesNotCrashWhenNotDeviceOwner() {
        // Should return early safely
        policyManager.applyBaseline()
        assertTrue(policyManager.savedLocked().isEmpty())
    }

    @Test
    fun setAppHidden_returnsFalseSafelyWhenNotDeviceOwner() {
        val result = policyManager.setAppHidden("com.example.game", true)
        assertFalse(result)
        assertFalse(policyManager.setAppHidden(context.packageName, true))
    }

    @Test
    fun uninstallApp_returnsFalseSafelyWhenNotDeviceOwner() {
        val result = policyManager.uninstallApp("com.example.game")
        assertFalse(result)
        assertFalse(policyManager.uninstallApp(context.packageName))
    }

    @Test
    fun savedLocked_initiallyEmpty() {
        assertTrue(policyManager.savedLocked().isEmpty())
        assertTrue(policyManager.savedHidden().isEmpty())
    }

    @Test
    fun setPrivateDns_returnsFalseSafelyWhenNotDeviceOwner() {
        val result = policyManager.setPrivateDns(PolicyManager.DNS_MODE_SPECIFIED, "family.cloudflare-dns.com")
        assertFalse("setPrivateDns should return false safely when not device owner", result)
    }

    @Test
    fun savedDns_defaultsInitially() {
        assertNull(policyManager.savedDnsHost())
        assertEquals(PolicyManager.DNS_MODE_OPPORTUNISTIC, policyManager.savedDnsMode())
    }

    @Test
    fun isUsbDebuggingLocked_returnsFalseSafelyWhenNotDeviceOwner() {
        assertFalse(policyManager.isUsbDebuggingLocked())
    }

    @Test
    fun setUsbDebuggingLocked_returnsFalseSafelyWhenNotDeviceOwner() {
        val result = policyManager.setUsbDebuggingLocked(true)
        assertFalse("setUsbDebuggingLocked should return false safely when not device owner", result)
    }

    @Test
    fun isAccountsLocked_defaultsToTrueWhenNotDeviceOwner() {
        assertTrue(policyManager.isAccountsLocked())
    }

    @Test
    fun setAccountsLocked_returnsFalseSafelyWhenNotDeviceOwner() {
        val result = policyManager.setAccountsLocked(false)
        assertFalse("setAccountsLocked should return false safely when not device owner", result)
        assertTrue("accounts_locked preference should remain default true", policyManager.isAccountsLocked())
    }

    @Test
    fun setAccountsLocked_andApplyBaseline_respectsAccountsLockedFlagWhenDeviceOwner() {
        val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
        val admin = ComponentName(context, AdminReceiver::class.java)
        shadowOf(dpm).setDeviceOwner(admin)

        // Default locked = true -> applyBaseline applies DISALLOW_MODIFY_ACCOUNTS
        policyManager.applyBaseline()
        val userManager = context.getSystemService(Context.USER_SERVICE) as UserManager
        assertTrue(userManager.userRestrictions.getBoolean(UserManager.DISALLOW_MODIFY_ACCOUNTS, false))
        assertTrue(policyManager.isAccountsLocked())

        // Unlock temporarily -> clears DISALLOW_MODIFY_ACCOUNTS and persists false
        assertTrue(policyManager.setAccountsLocked(false))
        assertFalse(userManager.userRestrictions.getBoolean(UserManager.DISALLOW_MODIFY_ACCOUNTS, false))
        assertFalse(policyManager.isAccountsLocked())

        // Re-applying baseline must respect KEY_ACCOUNTS_LOCKED = false
        policyManager.applyBaseline()
        assertFalse(userManager.userRestrictions.getBoolean(UserManager.DISALLOW_MODIFY_ACCOUNTS, false))
        assertFalse(policyManager.isAccountsLocked())

        // Lock again -> restores DISALLOW_MODIFY_ACCOUNTS
        assertTrue(policyManager.setAccountsLocked(true))
        assertTrue(userManager.userRestrictions.getBoolean(UserManager.DISALLOW_MODIFY_ACCOUNTS, false))
        assertTrue(policyManager.isAccountsLocked())
    }
}
