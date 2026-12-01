package id.parentguard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class SchoolTimeEngineTest {

    private val jakartaTz = TimeZone.getTimeZone("Asia/Jakarta")

    private fun epochAt(
        year: Int,
        month: Int,
        day: Int,
        hour: Int,
        minute: Int,
        tz: TimeZone = jakartaTz
    ): Long {
        return Calendar.getInstance(tz).apply {
            set(year, month - 1, day, hour, minute, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    @Test
    fun disabledConfig_isNeverActive() {
        val cfg = SchoolTimeConfig(enabled = false, startTime = "07:00", endTime = "12:00")
        val now = epochAt(2026, 11, 20, 8, 30) // Jumat
        assertFalse(SchoolTimeEngine.isInSchedule(cfg, now, jakartaTz))
        assertEquals(SchoolTimeAction.None, SchoolTimeEngine.evaluateState(cfg, false, now, jakartaTz))
        assertEquals(SchoolTimeAction.Stop, SchoolTimeEngine.evaluateState(cfg, true, now, jakartaTz))
    }

    @Test
    fun sameDaySchedule_matchesInsideWindowAndStopsAtEnd() {
        val cfg = SchoolTimeConfig(
            enabled = true,
            startTime = "07:00",
            endTime = "12:00",
            daysOfWeek = listOf(1, 2, 3, 4, 5)
        )
        // 2026-11-20 adalah Jumat (ISO 5)
        assertFalse(SchoolTimeEngine.isInSchedule(cfg, epochAt(2026, 11, 20, 6, 59), jakartaTz))
        assertTrue(SchoolTimeEngine.isInSchedule(cfg, epochAt(2026, 11, 20, 7, 0), jakartaTz))
        assertTrue(SchoolTimeEngine.isInSchedule(cfg, epochAt(2026, 11, 20, 11, 59), jakartaTz))
        assertFalse(SchoolTimeEngine.isInSchedule(cfg, epochAt(2026, 11, 20, 12, 0), jakartaTz))

        // Sabtu (ISO 6) tidak aktif
        assertFalse(SchoolTimeEngine.isInSchedule(cfg, epochAt(2026, 11, 21, 9, 0), jakartaTz))
    }

    @Test
    fun midnightCrossingSchedule_checksPreviousDayAfterMidnight() {
        val cfg = SchoolTimeConfig(
            enabled = true,
            startTime = "22:00",
            endTime = "06:00",
            daysOfWeek = listOf(5) // Hanya Jumat malam -> Sabtu pagi
        )
        // Jumat 22:30 -> aktif, berakhir Sabtu 06:00
        val friNight = epochAt(2026, 11, 20, 22, 30)
        assertTrue(SchoolTimeEngine.isInSchedule(cfg, friNight, jakartaTz))
        val endMs = SchoolTimeEngine.currentWindowEndMillis(cfg, friNight, jakartaTz)
        assertEquals(epochAt(2026, 11, 21, 6, 0), endMs)

        // Sabtu 05:30 -> masih bagian dari jadwal Jumat malam
        assertTrue(SchoolTimeEngine.isInSchedule(cfg, epochAt(2026, 11, 21, 5, 30), jakartaTz))
        // Sabtu 06:00 -> selesai
        assertFalse(SchoolTimeEngine.isInSchedule(cfg, epochAt(2026, 11, 21, 6, 0), jakartaTz))
        // Kamis 23:00 -> tidak aktif
        assertFalse(SchoolTimeEngine.isInSchedule(cfg, epochAt(2026, 11, 19, 23, 0), jakartaTz))
    }

    @Test
    fun timezoneDifference_isRespected() {
        val cfg = SchoolTimeConfig(
            enabled = true,
            startTime = "07:00",
            endTime = "12:00",
            daysOfWeek = listOf(5)
        )
        val utc = TimeZone.getTimeZone("UTC")
        // 08:00 WIB = 01:00 UTC
        val now = epochAt(2026, 11, 20, 8, 0, jakartaTz)
        assertTrue(SchoolTimeEngine.isInSchedule(cfg, now, jakartaTz))
        assertFalse(SchoolTimeEngine.isInSchedule(cfg, now, utc))
    }

    @Test
    fun overrideSuppressesActiveWindowAndNextStartSkipsIt() {
        val now = epochAt(2026, 11, 20, 8, 0)
        val windowEnd = epochAt(2026, 11, 20, 12, 0)
        val cfg = SchoolTimeConfig(
            enabled = true,
            startTime = "07:00",
            endTime = "12:00",
            daysOfWeek = listOf(5),
            overrideUntilEpochMs = windowEnd
        )
        assertFalse(SchoolTimeEngine.isInSchedule(cfg, now, jakartaTz))
        assertEquals(SchoolTimeAction.Stop, SchoolTimeEngine.evaluateState(cfg, true, now, jakartaTz))
        assertNull(SchoolTimeEngine.currentWindowEndMillis(cfg, now, jakartaTz))
        val next = SchoolTimeEngine.nextWindowStartMillis(cfg, now, jakartaTz)
        assertNotNull(next)
        assertTrue(next!! > windowEnd)
    }

    @Test
    fun multiSchedule_supportsDifferentFridayHours() {
        val cfg = SchoolTimeConfig(
            enabled = true,
            schedules = listOf(
                SchoolTimeScheduleItem("mon_thu", "Senin-Kamis", "08:00", "15:00", listOf(1, 2, 3, 4)),
                SchoolTimeScheduleItem("fri", "Jumat", "08:00", "11:30", listOf(5))
            )
        )
        // Kamis (19 Nov 2026) jam 14:00 -> aktif (08:00-15:00)
        assertTrue(SchoolTimeEngine.isInSchedule(cfg, epochAt(2026, 11, 19, 14, 0), jakartaTz))
        // Jumat (20 Nov 2026) jam 11:00 -> aktif (08:00-11:30)
        assertTrue(SchoolTimeEngine.isInSchedule(cfg, epochAt(2026, 11, 20, 11, 0), jakartaTz))
        // Jumat jam 12:00 -> sudah pulang!
        assertFalse(SchoolTimeEngine.isInSchedule(cfg, epochAt(2026, 11, 20, 12, 0), jakartaTz))
    }
}
