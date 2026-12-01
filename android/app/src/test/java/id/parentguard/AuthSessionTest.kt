package id.parentguard

import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.view.WindowManager
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class AuthSessionTest {

    private lateinit var context: Context
    private var fakeClockMs: Long = 100_000L

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        fakeClockMs = 100_000L
        AuthSession.clockElapsedRealtime = { fakeClockMs }
        AuthSession.revoke("test_setup")
    }

    @After
    fun tearDown() {
        AuthSession.revoke("test_teardown")
    }

    @Test
    fun resumeWithoutSession_redirectsToPinAndFinishesDashboardTask() {
        val intent = DashboardActivity.createIntent(context, isDecoy = false)
        val controller = Robolectric.buildActivity(DashboardActivity::class.java, intent)
        controller.create()

        val activity = controller.get()
        assertTrue("Dashboard without active session must finish immediately", activity.isFinishing)

        val nextIntent = shadowOf(activity).nextStartedActivity
        assertNotNull("Must redirect to PinAuthActivity when session is invalid", nextIntent)
        assertEquals(PinAuthActivity::class.java.name, nextIntent.component?.className)
    }

    @Test
    fun onStop_immediatelyRevokesSession_andFinishesDashboardTask() {
        AuthSession.start(isDecoy = false)
        assertTrue(AuthSession.isValid(expectDecoy = false))

        val intent = DashboardActivity.createIntent(context, isDecoy = false)
        val controller = Robolectric.buildActivity(DashboardActivity::class.java, intent)
            .create()
            .start()
            .resume()

        val activity = controller.get()
        assertFalse(activity.isFinishing)
        assertTrue(AuthSession.isValid(expectDecoy = false))

        // Leaving app (onStop without configuration change)
        controller.pause().stop()

        assertFalse("Session must be revoked immediately on onStop", AuthSession.isValid())
        assertTrue("Dashboard task must finish on onStop", activity.isFinishing)
    }

    @Test
    fun screenOff_immediatelyRevokesSession_andClosesSensitiveActivity() {
        AuthSession.start(isDecoy = false)
        val intent = DashboardActivity.createIntent(context, isDecoy = false)
        val controller = Robolectric.buildActivity(DashboardActivity::class.java, intent)
            .create()
            .start()
            .resume()

        val activity = controller.get()
        assertTrue(AuthSession.isValid(expectDecoy = false))

        AuthSession.screenOffReceiver.onReceive(context, Intent(Intent.ACTION_SCREEN_OFF))

        assertFalse("Screen off must revoke session", AuthSession.isValid())
        assertTrue("Screen off must finish sensitive activity", activity.isFinishing)
    }

    @Test
    fun configurationChangeRotation_doesNotRevokeSession() {
        AuthSession.start(isDecoy = false)
        val intent = DashboardActivity.createIntent(context, isDecoy = false)
        val controller = Robolectric.buildActivity(DashboardActivity::class.java, intent)
            .create()
            .start()
            .resume()

        // Simulate rotation / configuration change in Robolectric
        controller.configurationChange()

        assertTrue("Rotation must NOT revoke active PIN session", AuthSession.isValid(expectDecoy = false))
        assertFalse(controller.get().isFinishing)
    }

    @Test
    fun idleTimeout60Seconds_revokesSessionOnNextCheckOrResume() {
        AuthSession.start(isDecoy = false)
        assertTrue(AuthSession.isValid(expectDecoy = false))

        // Advance 59 seconds -> still valid
        fakeClockMs += 59_000L
        assertTrue(AuthSession.isValid(expectDecoy = false))

        // Advance past 60 seconds without touch -> expired & revoked
        fakeClockMs += 2_000L
        assertFalse("Session idle for >60s must be revoked", AuthSession.isValid(expectDecoy = false))
    }

    @Test
    fun suppressLock_allowsTemporaryInternalDialog_upToMax60Seconds() {
        AuthSession.start(isDecoy = false)
        val intent = DashboardActivity.createIntent(context, isDecoy = false)
        val controller = Robolectric.buildActivity(DashboardActivity::class.java, intent)
            .create()
            .start()
            .resume()

        AuthSession.suppressLock("camera_permission_dialog", maxSeconds = 15)
        controller.pause().stop()

        assertTrue("Session must survive onStop while suppressLock is active", AuthSession.isValid(expectDecoy = false))
        assertFalse(controller.get().isFinishing)

        // Advance past 15s suppression window -> suppression expires
        fakeClockMs += 16_000L
        assertFalse(AuthSession.isLockSuppressed())
    }

    @Test
    fun decoyDashboard_followsIdenticalSessionAndRecentsRules() {
        AuthSession.start(isDecoy = true)
        assertFalse("Decoy session must not grant access to real dashboard", AuthSession.isValid(expectDecoy = false))
        assertTrue(AuthSession.isValid(expectDecoy = true))

        val intent = DashboardActivity.createIntent(context, isDecoy = true)
        val controller = Robolectric.buildActivity(DashboardActivity::class.java, intent)
            .create()
            .start()
            .resume()

        assertFalse(controller.get().isFinishing)
        controller.pause().stop()
        assertFalse("Decoy session must also revoke on onStop", AuthSession.isValid())
        assertTrue(controller.get().isFinishing)
    }

    @Test
    fun recentsAndManifestFlags_excludeFromRecents_notExported_andFlagSecure() {
        AuthSession.start(isDecoy = false)
        val controller = Robolectric.buildActivity(
            DashboardActivity::class.java,
            DashboardActivity.createIntent(context, isDecoy = false)
        ).create()
        val activity = controller.get()

        val windowFlags = activity.window.attributes.flags
        assertTrue(
            "FLAG_SECURE must be set on DashboardActivity",
            (windowFlags and WindowManager.LayoutParams.FLAG_SECURE) != 0
        )

        val pm = context.packageManager
        val sensitiveClasses = listOf(
            PinAuthActivity::class.java,
            PinSetupActivity::class.java,
            DashboardActivity::class.java,
            AppPickerActivity::class.java
        )
        for (cls in sensitiveClasses) {
            val info = pm.getActivityInfo(
                android.content.ComponentName(context, cls),
                PackageManager.GET_META_DATA
            )
            assertFalse("${cls.simpleName} must have exported=false", info.exported)
            assertTrue(
                "${cls.simpleName} must have excludeFromRecents=true",
                (info.flags and ActivityInfo.FLAG_EXCLUDE_FROM_RECENTS) != 0
            )
        }
    }
}
