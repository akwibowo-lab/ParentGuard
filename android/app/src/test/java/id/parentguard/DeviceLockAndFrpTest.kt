package id.parentguard

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DeviceLockAndFrpTest {

    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private val policy = PolicyManager(ctx)

    @Test
    fun remoteDeviceLock_autoExpiresAfterMaxDuration() {
        val t0 = 1_000_000L
        policy.setRemoteDeviceLocked(true, maxDurationMs = 60_000L, nowMs = t0)
        assertTrue(policy.isRemoteDeviceLocked(nowMs = t0 + 30_000L))
        assertFalse(policy.isRemoteDeviceLocked(nowMs = t0 + 60_000L))
        assertEquals(0L, policy.getRemoteDeviceLockExpiresAtMs())
    }

    @Test
    fun remoteDeviceLock_canBeClearedExplicitly() {
        val t0 = 2_000_000L
        policy.setRemoteDeviceLocked(true, maxDurationMs = 60_000L, nowMs = t0)
        assertTrue(policy.isRemoteDeviceLocked(nowMs = t0 + 1_000L))

        policy.setRemoteDeviceLocked(false)
        assertFalse(policy.isRemoteDeviceLocked(nowMs = t0 + 1_000L))
    }

    @Test
    fun frpConfig_requiresNonEmptyAccountsToEnable() {
        val (disabledEmpty, listEmpty) = policy.buildFrpPolicyConfig(true, listOf(" ", ""))
        assertFalse(disabledEmpty)
        assertTrue(listEmpty.isEmpty())

        val (enabledValid, listValid) = policy.buildFrpPolicyConfig(true, listOf(" Ortu@Gmail.com ", "ortu@gmail.com"))
        assertTrue(enabledValid)
        assertEquals(listOf("ortu@gmail.com"), listValid)
    }
}
