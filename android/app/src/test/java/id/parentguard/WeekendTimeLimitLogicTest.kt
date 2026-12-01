package id.parentguard

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Calendar

class WeekendTimeLimitLogicTest {

    @Test
    fun resolveEffectiveDailyMinutes_usesWeekendLimitOnSaturdayAndSunday() {
        val rule = TimeLimitRule(
            packageName = "com.google.android.youtube",
            dailyLimitMinutes = 30,
            weekendLimitMinutes = 90
        )

        val wednesday = Calendar.getInstance().apply {
            set(2026, Calendar.NOVEMBER, 25, 12, 0, 0)
        }.timeInMillis
        val saturday = Calendar.getInstance().apply {
            set(2026, Calendar.NOVEMBER, 28, 12, 0, 0)
        }.timeInMillis
        val sunday = Calendar.getInstance().apply {
            set(2026, Calendar.NOVEMBER, 29, 12, 0, 0)
        }.timeInMillis

        assertEquals(30, TimeLimitManager.resolveEffectiveDailyMinutes(rule, wednesday))
        assertEquals(90, TimeLimitManager.resolveEffectiveDailyMinutes(rule, saturday))
        assertEquals(90, TimeLimitManager.resolveEffectiveDailyMinutes(rule, sunday))
    }

    @Test
    fun resolveEffectiveDailyMinutes_fallsBackToDailyWhenWeekendUnset() {
        val rule = TimeLimitRule(
            packageName = "com.google.android.youtube",
            dailyLimitMinutes = 45,
            weekendLimitMinutes = null
        )
        val saturday = Calendar.getInstance().apply {
            set(2026, Calendar.NOVEMBER, 28, 12, 0, 0)
        }.timeInMillis

        assertEquals(45, TimeLimitManager.resolveEffectiveDailyMinutes(rule, saturday))
    }
}
