package id.parentguard

import org.junit.Assert.assertEquals
import org.junit.Test

class BonusTimeLogicTest {

    @Test
    fun resolveEffectiveBonusMinutes_returnsBonusOnlyForToday() {
        assertEquals(30, TimeLimitManager.resolveEffectiveBonusMinutes(30, "2026-11-24", "2026-11-24"))
        assertEquals(0, TimeLimitManager.resolveEffectiveBonusMinutes(30, "2026-11-23", "2026-11-24"))
        assertEquals(0, TimeLimitManager.resolveEffectiveBonusMinutes(0, "2026-11-24", "2026-11-24"))
        assertEquals(0, TimeLimitManager.resolveEffectiveBonusMinutes(30, null, "2026-11-24"))
    }
}
