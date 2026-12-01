package id.parentguard

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TimeLimitManagerTest {

    private lateinit var context: Context
    private lateinit var manager: TimeLimitManager
    private lateinit var fakePolicy: FakePolicyManager

    class FakePolicyManager(ctx: Context) : PolicyManager(ctx) {
        val lockedApps = mutableSetOf<String>()

        override fun isOwner(): Boolean = true

        override fun setAppLocked(pkg: String, locked: Boolean): Boolean {
            if (locked) lockedApps.add(pkg) else lockedApps.remove(pkg)
            return true
        }

        override fun savedLocked(): Set<String> = lockedApps
    }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("pg_time_limits", Context.MODE_PRIVATE).edit().clear().commit()
        manager = TimeLimitManager(context)
        fakePolicy = FakePolicyManager(context)
    }

    @Test
    fun saveAndGetRules_persistsRulesCorrectly() {
        val rules = listOf(
            TimeLimitRule("com.tiktok", 45),
            TimeLimitRule("com.instagram", 60)
        )
        manager.saveRules(rules)

        val loaded = manager.getRules()
        assertEquals(2, loaded.size)
        assertEquals("com.tiktok", loaded[0].packageName)
        assertEquals(45, loaded[0].dailyLimitMinutes)
        assertEquals("com.instagram", loaded[1].packageName)
        assertEquals(60, loaded[1].dailyLimitMinutes)
    }

    @Test
    fun evaluateAndEnforce_locksAppExceedingDailyLimit() {
        val rules = listOf(
            TimeLimitRule("com.tiktok", 30),
            TimeLimitRule("com.whatsapp", 120)
        )
        manager.saveRules(rules)

        val usage = mapOf(
            "com.tiktok" to 35L,
            "com.whatsapp" to 50L
        )

        val result = manager.evaluateAndEnforce(usage, fakePolicy)

        assertEquals(listOf("com.tiktok"), result.newlyLocked)
        assertTrue(result.newlyUnlocked.isEmpty())
        assertTrue(fakePolicy.lockedApps.contains("com.tiktok"))
        assertFalse(fakePolicy.lockedApps.contains("com.whatsapp"))
        assertTrue(manager.getTimeLimitLocked().contains("com.tiktok"))
    }

    @Test
    fun evaluateAndEnforce_unlocksAppWhenUsageResetsOrUnderLimit() {
        val rules = listOf(TimeLimitRule("com.tiktok", 30))
        manager.saveRules(rules)

        // Langkah 1: Kunci karena melebihi batas
        manager.evaluateAndEnforce(mapOf("com.tiktok" to 40L), fakePolicy)
        assertTrue(fakePolicy.lockedApps.contains("com.tiktok"))

        // Langkah 2: Hari baru / batas waktu diperbarui sehingga penggunaan sekarang di bawah batas
        val result = manager.evaluateAndEnforce(mapOf("com.tiktok" to 0L), fakePolicy)

        assertEquals(listOf("com.tiktok"), result.newlyUnlocked)
        assertFalse(fakePolicy.lockedApps.contains("com.tiktok"))
        assertFalse(manager.getTimeLimitLocked().contains("com.tiktok"))
    }

    @Test
    fun evaluateAndEnforce_unlocksAppWhenRuleRemoved() {
        val rules = listOf(TimeLimitRule("com.tiktok", 30))
        manager.saveRules(rules)

        // Kunci terlebih dahulu
        manager.evaluateAndEnforce(mapOf("com.tiktok" to 45L), fakePolicy)
        assertTrue(fakePolicy.lockedApps.contains("com.tiktok"))

        // Hapus aturan (misal orang tua menghapus batas aplikasi tiktok)
        manager.saveRules(emptyList())

        val result = manager.evaluateAndEnforce(mapOf("com.tiktok" to 45L), fakePolicy)
        assertEquals(listOf("com.tiktok"), result.newlyUnlocked)
        assertFalse(fakePolicy.lockedApps.contains("com.tiktok"))
        assertFalse(manager.getTimeLimitLocked().contains("com.tiktok"))
    }

    @Test
    fun evaluateAndEnforce_preservesManuallyLockedApps() {
        val rules = listOf(TimeLimitRule("com.tiktok", 60))
        manager.saveRules(rules)

        // Misal parent mengunci manual game lain
        fakePolicy.lockedApps.add("com.manual.locked")

        // Jalankan evaluasi batas waktu
        val result = manager.evaluateAndEnforce(mapOf("com.tiktok" to 10L), fakePolicy)

        assertTrue(result.newlyUnlocked.isEmpty())
        assertTrue("Manual lock harus tetap terjaga", fakePolicy.lockedApps.contains("com.manual.locked"))
    }

    @Test
    fun aggregateUsageSeconds_sumsResumedPausedAndActiveForeground() {
        val start = 1_700_000_000_000L
        val now = start + 600_000L // +10 menit
        val events = listOf(
            // Sesi 1: 2 menit (120 detik)
            UsageEventRecord("com.youtube", android.app.usage.UsageEvents.Event.ACTIVITY_RESUMED, start + 60_000L),
            UsageEventRecord("com.youtube", android.app.usage.UsageEvents.Event.ACTIVITY_PAUSED, start + 180_000L),
            // Sesi 2: masih aktif sampai now (+3 menit = 180 detik)
            UsageEventRecord("com.youtube", android.app.usage.UsageEvents.Event.ACTIVITY_RESUMED, start + 420_000L),
        )

        val result = TimeLimitManager.aggregateUsageSeconds(events, start, now)
        assertEquals(300L, result["com.youtube"])
    }

    @Test
    fun resetIfNewDay_unlocksYesterdayAutoLockedApps() {
        val day1 = 1_700_000_000_000L
        val day2 = day1 + 86_400_000L

        manager.saveRules(listOf(TimeLimitRule("com.tiktok", 30)))
        manager.resetIfNewDay(fakePolicy, day1)
        manager.evaluateAndEnforce(mapOf("com.tiktok" to 35L), fakePolicy)
        assertTrue(fakePolicy.lockedApps.contains("com.tiktok"))

        val unlocked = manager.resetIfNewDay(fakePolicy, day2)
        assertEquals(listOf("com.tiktok"), unlocked)
        assertFalse(fakePolicy.lockedApps.contains("com.tiktok"))
    }
}

