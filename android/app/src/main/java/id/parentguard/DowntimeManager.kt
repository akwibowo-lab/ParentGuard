package id.parentguard

import android.content.Context
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

data class DowntimeResult(
    val newlyLocked: List<String>,
    val newlyUnlocked: List<String>
)

class DowntimeManager(private val ctx: Context) {

    private val tag = "DowntimeManager"
    private val prefs = ctx.getSharedPreferences("pg_downtimes", Context.MODE_PRIVATE)

    companion object {
        private const val KEY_SCHEDULES = "schedules_json"
        private const val KEY_DOWNTIME_LOCKED = "downtime_locked_pkgs"
        private const val KEY_UNLOCKED_WINDOW = "downtime_unlocked_window_key"

        fun getIsoDayOfWeek(cal: Calendar): Int {
            return if (cal.get(Calendar.DAY_OF_WEEK) == Calendar.SUNDAY) 7 else cal.get(Calendar.DAY_OF_WEEK) - 1
        }
    }

    fun saveSchedules(schedules: List<DowntimeSchedule>) {
        val arr = JSONArray()
        schedules.forEach { s ->
            val daysArr = JSONArray()
            s.daysOfWeek.forEach { daysArr.put(it) }

            val pkgsArr = JSONArray()
            s.blockedPackages.forEach { pkgsArr.put(it) }

            arr.put(
                JSONObject()
                    .put("id", s.id)
                    .put("name", s.name)
                    .put("start_time", s.startTime)
                    .put("end_time", s.endTime)
                    .put("days_of_week", daysArr)
                    .put("blocked_packages", pkgsArr)
            )
        }
        prefs.edit().putString(KEY_SCHEDULES, arr.toString()).apply()
    }

    fun getSchedules(): List<DowntimeSchedule> {
        val jsonStr = prefs.getString(KEY_SCHEDULES, null) ?: return emptyList()
        return try {
            val arr = JSONArray(jsonStr)
            val list = mutableListOf<DowntimeSchedule>()
            for (i in 0 until arr.length()) {
                val item = arr.getJSONObject(i)
                val id = item.optLong("id")
                val name = item.optString("name")
                val start = item.optString("start_time")
                val end = item.optString("end_time")

                val daysArr = item.optJSONArray("days_of_week")
                val days = mutableListOf<Int>()
                if (daysArr != null) {
                    for (j in 0 until daysArr.length()) days.add(daysArr.getInt(j))
                }

                val pkgsArr = item.optJSONArray("blocked_packages")
                val pkgs = mutableListOf<String>()
                if (pkgsArr != null) {
                    for (j in 0 until pkgsArr.length()) pkgs.add(pkgsArr.getString(j))
                }

                if (name.isNotEmpty() && start.isNotEmpty() && end.isNotEmpty()) {
                    list.add(DowntimeSchedule(id, name, start, end, days, pkgs))
                }
            }
            list
        } catch (e: Exception) {
            Log.e(tag, "Gagal membaca jadwal downtime: ${e.message}")
            emptyList()
        }
    }

    fun getDowntimeLocked(): Set<String> {
        return prefs.getStringSet(KEY_DOWNTIME_LOCKED, emptySet()) ?: emptySet()
    }

    private fun setDowntimeLocked(pkgs: Set<String>) {
        prefs.edit().putStringSet(KEY_DOWNTIME_LOCKED, pkgs).apply()
    }

    fun isScheduleActive(schedule: DowntimeSchedule, cal: Calendar = Calendar.getInstance()): Boolean {
        return try {
            val currentDay = getIsoDayOfWeek(cal)
            val currentMinutes = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)

            val startParts = schedule.startTime.split(":")
            val startMinutes = startParts[0].trim().toInt() * 60 + startParts[1].trim().toInt()

            val endParts = schedule.endTime.split(":")
            val endMinutes = endParts[0].trim().toInt() * 60 + endParts[1].trim().toInt()

            if (startMinutes <= endMinutes) {
                if (schedule.daysOfWeek.isNotEmpty() && !schedule.daysOfWeek.contains(currentDay)) {
                    return false
                }
                currentMinutes in startMinutes..endMinutes
            } else {
                val activeDay = when {
                    currentMinutes >= startMinutes -> currentDay
                    currentMinutes <= endMinutes -> if (currentDay == 1) 7 else currentDay - 1
                    else -> return false
                }
                schedule.daysOfWeek.isEmpty() || schedule.daysOfWeek.contains(activeDay)
            }
        } catch (e: Exception) {
            Log.e(tag, "Format jam tidak valid pada jadwal '${schedule.name}': ${e.message}")
            false
        }
    }

    private fun currentWindowKey(schedules: List<DowntimeSchedule>, cal: Calendar): String? {
        val fullLockSchedules = schedules.filter { it.blockedPackages.isEmpty() && isScheduleActive(it, cal) }
        if (fullLockSchedules.isEmpty()) return null
        val ids = fullLockSchedules.map { "${it.id}:${it.startTime}-${it.endTime}" }.sorted().joinToString(",")
        val dayKey = "${cal.get(Calendar.YEAR)}-${cal.get(Calendar.DAY_OF_YEAR)}"
        return "$ids|$dayKey"
    }

    fun markCurrentActiveWindowUnlocked(cal: Calendar = Calendar.getInstance()) {
        val key = currentWindowKey(getSchedules(), cal) ?: return
        prefs.edit().putString(KEY_UNLOCKED_WINDOW, key).apply()
    }

    fun evaluateAndEnforce(
        policyManager: PolicyManager,
        cal: Calendar = Calendar.getInstance()
    ): DowntimeResult {
        val schedules = getSchedules()
        val previouslyLocked = getDowntimeLocked().toMutableSet()

        // Tentukan seluruh package yang seharusnya dikunci saat ini
        val targetPackages = mutableSetOf<String>()
        for (schedule in schedules) {
            if (schedule.blockedPackages.isNotEmpty() && isScheduleActive(schedule, cal)) {
                targetPackages.addAll(schedule.blockedPackages)
            }
        }

        val fullLockKey = currentWindowKey(schedules, cal)
        val unlockedKey = prefs.getString(KEY_UNLOCKED_WINDOW, null)
        if (fullLockKey != null && fullLockKey != unlockedKey) {
            if (!policyManager.isDowntimeDeviceLocked()) {
                policyManager.setDowntimeDeviceLocked(true)
            }
            if (!DeviceLockActivity.isForeground) {
                DeviceLockActivity.launch(ctx)
            }
        } else {
            if (fullLockKey == null && unlockedKey != null) {
                prefs.edit().remove(KEY_UNLOCKED_WINDOW).apply()
            }
            if (policyManager.isDowntimeDeviceLocked()) {
                policyManager.setDowntimeDeviceLocked(false)
            }
        }

        val newlyLocked = mutableListOf<String>()
        val newlyUnlocked = mutableListOf<String>()

        // 1. Kunci package yang masuk jadwal
        for (pkg in targetPackages) {
            if (!previouslyLocked.contains(pkg)) {
                policyManager.setAppLocked(pkg, true)
                newlyLocked.add(pkg)
            }
        }

        // 2. Buka package yang sudah keluar dari jadwal downtime
        for (pkg in previouslyLocked) {
            if (!targetPackages.contains(pkg)) {
                policyManager.setAppLocked(pkg, false)
                newlyUnlocked.add(pkg)
            }
        }

        setDowntimeLocked(targetPackages)
        return DowntimeResult(newlyLocked, newlyUnlocked)
    }
}

