package id.parentguard

import java.util.Calendar
import java.util.TimeZone

enum class SchoolTimeMode(val wireValue: String) {
    FULL_LOCK("full_lock"),
    WHITELIST("whitelist");

    companion object {
        fun fromWire(value: String?): SchoolTimeMode =
            if (value.equals("whitelist", ignoreCase = true)) WHITELIST else FULL_LOCK
    }
}

data class SchoolTimeScheduleItem(
    val id: String = "st_1",
    val name: String = "Jadwal Utama",
    val startTime: String = "07:00",
    val endTime: String = "12:00",
    val daysOfWeek: List<Int> = listOf(1, 2, 3, 4, 5)
)

data class SchoolTimeConfig(
    val enabled: Boolean = false,
    val startTime: String = "07:00",
    val endTime: String = "12:00",
    val daysOfWeek: List<Int> = listOf(1, 2, 3, 4, 5),
    val schedules: List<SchoolTimeScheduleItem> = emptyList(),
    val mode: SchoolTimeMode = SchoolTimeMode.FULL_LOCK,
    val whitelistPackages: List<String> = emptyList(),
    val overrideUntilEpochMs: Long = 0L
) {
    fun effectiveSchedules(): List<SchoolTimeScheduleItem> {
        if (schedules.isNotEmpty()) return schedules
        return listOf(
            SchoolTimeScheduleItem(
                id = "default",
                name = "Jadwal Utama",
                startTime = startTime,
                endTime = endTime,
                daysOfWeek = daysOfWeek
            )
        )
    }
}

sealed class SchoolTimeAction {
    data class Start(val windowEndMs: Long) : SchoolTimeAction()
    object Stop : SchoolTimeAction()
    object None : SchoolTimeAction()
}

/**
 * Mesin jadwal lokal & mesin status murni untuk School Time.
 * Mendukung multi-jadwal (mis. Senin-Kamis & Jumat), lintas tengah malam, zona waktu, dan override orang tua.
 */
object SchoolTimeEngine {

    fun parseMinutes(hhmm: String): Int? {
        val parts = hhmm.trim().split(":")
        if (parts.size != 2) return null
        val h = parts[0].toIntOrNull() ?: return null
        val m = parts[1].toIntOrNull() ?: return null
        if (h !in 0..23 || m !in 0..59) return null
        return h * 60 + m
    }

    fun getIsoDayOfWeek(cal: Calendar): Int =
        if (cal.get(Calendar.DAY_OF_WEEK) == Calendar.SUNDAY) 7 else cal.get(Calendar.DAY_OF_WEEK) - 1

    private fun previousIsoDay(isoDay: Int): Int = if (isoDay == 1) 7 else isoDay - 1

    private fun isItemActive(
        item: SchoolTimeScheduleItem,
        nowMs: Long,
        timeZone: TimeZone
    ): Boolean {
        if (item.daysOfWeek.isEmpty()) return false
        val startMin = parseMinutes(item.startTime) ?: return false
        val endMin = parseMinutes(item.endTime) ?: return false
        if (startMin == endMin) return false

        val cal = Calendar.getInstance(timeZone).apply { timeInMillis = nowMs }
        val nowMin = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        val todayIso = getIsoDayOfWeek(cal)

        return if (startMin < endMin) {
            item.daysOfWeek.contains(todayIso) && nowMin >= startMin && nowMin < endMin
        } else {
            if (nowMin >= startMin) {
                item.daysOfWeek.contains(todayIso)
            } else if (nowMin < endMin) {
                item.daysOfWeek.contains(previousIsoDay(todayIso))
            } else {
                false
            }
        }
    }

    private fun itemWindowEndMillis(
        item: SchoolTimeScheduleItem,
        nowMs: Long,
        timeZone: TimeZone
    ): Long? {
        if (!isItemActive(item, nowMs, timeZone)) return null
        val startMin = parseMinutes(item.startTime) ?: return null
        val endMin = parseMinutes(item.endTime) ?: return null
        val cal = Calendar.getInstance(timeZone).apply { timeInMillis = nowMs }
        val nowMin = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)

        val endCal = Calendar.getInstance(timeZone).apply {
            timeInMillis = nowMs
            set(Calendar.HOUR_OF_DAY, endMin / 60)
            set(Calendar.MINUTE, endMin % 60)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (startMin > endMin && nowMin >= startMin) {
            endCal.add(Calendar.DAY_OF_YEAR, 1)
        }
        return endCal.timeInMillis
    }

    private fun itemNextStartMillis(
        item: SchoolTimeScheduleItem,
        overrideUntilMs: Long,
        nowMs: Long,
        timeZone: TimeZone
    ): Long? {
        if (item.daysOfWeek.isEmpty()) return null
        val startMin = parseMinutes(item.startTime) ?: return null
        val endMin = parseMinutes(item.endTime) ?: return null
        if (startMin == endMin) return null

        val base = Calendar.getInstance(timeZone).apply { timeInMillis = nowMs }
        for (offsetDays in 0..7) {
            val candidate = (base.clone() as Calendar).apply {
                add(Calendar.DAY_OF_YEAR, offsetDays)
                set(Calendar.HOUR_OF_DAY, startMin / 60)
                set(Calendar.MINUTE, startMin % 60)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            val isoDay = getIsoDayOfWeek(candidate)
            if (item.daysOfWeek.contains(isoDay) &&
                candidate.timeInMillis > nowMs &&
                candidate.timeInMillis >= overrideUntilMs
            ) {
                return candidate.timeInMillis
            }
        }
        return null
    }

    fun isInSchedule(
        config: SchoolTimeConfig,
        nowMs: Long,
        timeZone: TimeZone = TimeZone.getDefault()
    ): Boolean {
        if (!config.enabled) return false
        if (config.overrideUntilEpochMs > nowMs) return false
        return config.effectiveSchedules().any { isItemActive(it, nowMs, timeZone) }
    }

    fun currentWindowEndMillis(
        config: SchoolTimeConfig,
        nowMs: Long,
        timeZone: TimeZone = TimeZone.getDefault()
    ): Long? {
        if (!config.enabled || config.overrideUntilEpochMs > nowMs) return null
        return config.effectiveSchedules()
            .mapNotNull { itemWindowEndMillis(it, nowMs, timeZone) }
            .maxOrNull()
    }

    fun nextWindowStartMillis(
        config: SchoolTimeConfig,
        nowMs: Long,
        timeZone: TimeZone = TimeZone.getDefault()
    ): Long? {
        if (!config.enabled) return null
        return config.effectiveSchedules()
            .mapNotNull { itemNextStartMillis(it, config.overrideUntilEpochMs, nowMs, timeZone) }
            .minOrNull()
    }

    fun evaluateState(
        config: SchoolTimeConfig,
        isCurrentlyActive: Boolean,
        nowMs: Long,
        timeZone: TimeZone = TimeZone.getDefault()
    ): SchoolTimeAction {
        val shouldBeActive = isInSchedule(config, nowMs, timeZone)
        return when {
            shouldBeActive && !isCurrentlyActive -> {
                val endMs = currentWindowEndMillis(config, nowMs, timeZone) ?: return SchoolTimeAction.None
                SchoolTimeAction.Start(endMs)
            }
            !shouldBeActive && isCurrentlyActive -> SchoolTimeAction.Stop
            else -> SchoolTimeAction.None
        }
    }
}
