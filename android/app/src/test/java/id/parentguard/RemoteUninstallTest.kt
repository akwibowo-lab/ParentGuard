package id.parentguard

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class RemoteUninstallTest {

    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private val policy = PolicyManager(ctx)

    @Test
    fun validateUninstallTarget_rejectsSelfPackage() {
        val res = policy.validateUninstallTarget("id.parentguard", selfPackage = "id.parentguard")
        assertFalse(res.allowed)
    }

    @Test
    fun validateUninstallTarget_rejectsSystemApp() {
        val res = policy.validateUninstallTarget("com.android.chrome", isSystemApp = true)
        assertFalse(res.allowed)
        assertTrue(res.isSystemApp)
    }

    @Test
    fun validateUninstallTarget_rejectsEssentialPackages() {
        val res = policy.validateUninstallTarget("com.android.settings")
        assertFalse(res.allowed)
    }

    @Test
    fun validateUninstallTarget_allowsNormalThirdPartyApp() {
        val res = policy.validateUninstallTarget("com.zhiliaoapp.musically", isSystemApp = false, isEssential = false)
        assertTrue(res.allowed)
    }
}
