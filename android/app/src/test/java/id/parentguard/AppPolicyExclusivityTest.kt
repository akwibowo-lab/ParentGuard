package id.parentguard

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AppPolicyExclusivityTest {

    private lateinit var context: Context
    private lateinit var manager: TimeLimitManager

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("pg_time_limits", Context.MODE_PRIVATE).edit().clear().apply()
        manager = TimeLimitManager(context)
    }

    @Test
    fun pauseLimitForBlock_disablesActiveLimit_andRestoreRecoversIt() {
        val pkg = "com.google.android.youtube"
        manager.upsertLimit(pkg, 45)
        assertEquals(45, manager.getActiveLimitMinutes(pkg))

        // Blokir -> batas dinonaktifkan dan disimpan di paused
        val paused = manager.pauseLimitForBlock(pkg)
        assertEquals(45, paused)
        assertNull(manager.getActiveLimitMinutes(pkg))
        assertEquals(45, manager.getPausedRules()[pkg])

        // Buka blokir -> batas dipulihkan otomatis
        val restored = manager.restoreLimitAfterUnblock(pkg)
        assertEquals(45, restored)
        assertEquals(45, manager.getActiveLimitMinutes(pkg))
        assertNull(manager.getPausedRules()[pkg])
    }

    @Test
    fun removeLimit_clearsBothActiveAndPaused() {
        val pkg = "com.zhiliaoapp.musically"
        manager.upsertLimit(pkg, 30)
        manager.pauseLimitForBlock(pkg)
        manager.removeLimit(pkg)

        assertNull(manager.getActiveLimitMinutes(pkg))
        assertNull(manager.getPausedRules()[pkg])
    }
}
