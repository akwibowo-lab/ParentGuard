package id.parentguard

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PackageAddedReceiverTest {

    private lateinit var context: Context
    private lateinit var mockPolicy: PolicyManager

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        mockPolicy = mock()
        whenever(mockPolicy.isOwner()).thenReturn(true)
    }

    @Test
    fun newPackageInstalled_autoLocksAndSendsAlert() {
        whenever(mockPolicy.setAppLocked("com.game.newapp", true)).thenReturn(true)

        var alertType = ""
        var alertPkg = ""
        val receiver = PackageAddedReceiver(
            policyFactory = { mockPolicy },
            alertSender = { _, type, _, details ->
                alertType = type
                alertPkg = details.optString("package")
            }
        )

        val intent = Intent(Intent.ACTION_PACKAGE_ADDED, Uri.parse("package:com.game.newapp"))
        receiver.onReceive(context, intent)

        verify(mockPolicy).setAppLocked("com.game.newapp", true)
        assertEquals("new_app_installed", alertType)
        assertEquals("com.game.newapp", alertPkg)
    }

    @Test
    fun packageReplacingOrSelf_isIgnored() {
        var alerted = false
        val receiver = PackageAddedReceiver(
            policyFactory = { mockPolicy },
            alertSender = { _, _, _, _ -> alerted = true }
        )

        val replaceIntent = Intent(Intent.ACTION_PACKAGE_ADDED, Uri.parse("package:com.game.newapp"))
            .putExtra(Intent.EXTRA_REPLACING, true)
        receiver.onReceive(context, replaceIntent)

        val selfIntent = Intent(Intent.ACTION_PACKAGE_ADDED, Uri.parse("package:${context.packageName}"))
        receiver.onReceive(context, selfIntent)

        verify(mockPolicy, never()).setAppLocked("com.game.newapp", true)
        verify(mockPolicy, never()).setAppLocked(context.packageName, true)
        assertTrue(!alerted)
    }
}
