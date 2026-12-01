package id.parentguard

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.Calendar

@RunWith(RobolectricTestRunner::class)
class DowntimeManagerTest {

    private lateinit var context: Context
    private lateinit var manager: DowntimeManager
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
        context.getSharedPreferences("pg_downtimes", Context.MODE_PRIVATE).edit().clear().commit()
        manager = DowntimeManager(context)
        fakePolicy = FakePolicyManager(context)
    }

    @Test
    fun saveAndGetSchedules_persistsCorrectly() {
        val schedules = listOf(
            DowntimeSchedule(
                id = 1L,
                name = "Jam Tidur",
                startTime = "21:00",
                endTime = "06:00",
                daysOfWeek = listOf(1, 2, 3, 4, 5, 6, 7),
                blockedPackages = listOf("com.google.android.youtube", "com.zhiliaoapp.musically")
            )
        )

        manager.saveSchedules(schedules)
        val loaded = manager.getSchedules()

        assertEquals(1, loaded.size)
        assertEquals("Jam Tidur", loaded[0].name)
        assertEquals("21:00", loaded[0].startTime)
        assertEquals("06:00", loaded[0].endTime)
        assertEquals(2, loaded[0].blockedPackages.size)
    }

    @Test
    fun isScheduleActive_evaluatesDaytimeWindowCorrectly() {
        val daytime = DowntimeSchedule(
            id = 1L,
            name = "Jam Belajar Siang",
            startTime = "13:00",
            endTime = "15:00",
            daysOfWeek = listOf(1, 2, 3, 4, 5), // Senin s.d. Jumat
            blockedPackages = listOf("com.game.roblox")
        )

        // Rabu jam 14:00 (Aktif)
        val wednesday14 = Calendar.getInstance().apply {
            set(Calendar.DAY_OF_WEEK, Calendar.WEDNESDAY)
            set(Calendar.HOUR_OF_DAY, 14)
            set(Calendar.MINUTE, 0)
        }
        assertTrue(manager.isScheduleActive(daytime, wednesday14))

        // Rabu jam 16:00 (Lewat jam)
        val wednesday16 = Calendar.getInstance().apply {
            set(Calendar.DAY_OF_WEEK, Calendar.WEDNESDAY)
            set(Calendar.HOUR_OF_DAY, 16)
            set(Calendar.MINUTE, 0)
        }
        assertFalse(manager.isScheduleActive(daytime, wednesday16))

        // Minggu jam 14:00 (Hari libur diluar daftar)
        val sunday14 = Calendar.getInstance().apply {
            set(Calendar.DAY_OF_WEEK, Calendar.SUNDAY)
            set(Calendar.HOUR_OF_DAY, 14)
            set(Calendar.MINUTE, 0)
        }
        assertFalse(manager.isScheduleActive(daytime, sunday14))
    }

    @Test
    fun isScheduleActive_evaluatesOvernightWindowCorrectly() {
        val overnight = DowntimeSchedule(
            id = 2L,
            name = "Jam Tidur Malam",
            startTime = "21:30",
            endTime = "05:30",
            daysOfWeek = listOf(1, 2, 3, 4, 5, 6, 7),
            blockedPackages = listOf("com.google.android.youtube")
        )

        // Jam 22:00 malam (Aktif)
        val night = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 22)
            set(Calendar.MINUTE, 0)
        }
        assertTrue(manager.isScheduleActive(overnight, night))

        // Jam 04:30 subuh (Aktif)
        val dawn = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 4)
            set(Calendar.MINUTE, 30)
        }
        assertTrue(manager.isScheduleActive(overnight, dawn))

        // Jam 11:00 siang (Tidak aktif)
        val noon = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 11)
            set(Calendar.MINUTE, 0)
        }
        assertFalse(manager.isScheduleActive(overnight, noon))
    }

    @Test
    fun evaluateAndEnforce_locksAndUnlocksTargetPackages() {
        val schedule = DowntimeSchedule(
            id = 3L,
            name = "Jam Belajar",
            startTime = "19:00",
            endTime = "21:00",
            daysOfWeek = listOf(1, 2, 3, 4, 5, 6, 7),
            blockedPackages = listOf("com.instagram.android", "com.tiktok")
        )
        manager.saveSchedules(listOf(schedule))

        // Saat jam 20:00 (dalam rentang belajar)
        val activeTime = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 20)
            set(Calendar.MINUTE, 0)
        }
        val result1 = manager.evaluateAndEnforce(fakePolicy, activeTime)

        assertEquals(2, result1.newlyLocked.size)
        assertTrue(fakePolicy.lockedApps.contains("com.instagram.android"))
        assertTrue(fakePolicy.lockedApps.contains("com.tiktok"))

        // Saat jam 21:30 (sudah lewat jam belajar)
        val afterTime = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 21)
            set(Calendar.MINUTE, 30)
        }
        val result2 = manager.evaluateAndEnforce(fakePolicy, afterTime)

        assertEquals(2, result2.newlyUnlocked.size)
        assertFalse(fakePolicy.lockedApps.contains("com.instagram.android"))
        assertFalse(fakePolicy.lockedApps.contains("com.tiktok"))
    }
}

