package id.parentguard

import android.app.AppOpsManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Build
import android.os.Process
import android.util.Log
import androidx.core.app.NotificationCompat
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class TimeLimitResult(
    val newlyLocked: List<String>,
    val newlyUnlocked: List<String>
)

data class UsageEventRecord(
    val packageName: String,
    val eventType: Int,
    val timestamp: Long
)

class TimeLimitManager(private val ctx: Context) {

    private val tag = "TimeLimitManager"
    private val prefs = ctx.getSharedPreferences("pg_time_limits", Context.MODE_PRIVATE)

    companion object {
        private const val KEY_RULES = "rules_json"
        private const val KEY_PAUSED_RULES = "paused_rules_json"
        private const val KEY_AUTO_LOCKED = "auto_locked_pkgs"
        private const val KEY_LAST_DATE = "last_eval_date"
        private const val KEY_WARNED_DATE = "warned_date"
        private const val KEY_WARNED_PKGS = "warned_pkgs"
        private const val KEY_BONUS_MINUTES = "bonus_minutes_today"
        private const val KEY_BONUS_DATE = "bonus_date"
        private const val CHANNEL_ID = "pg_time_limit_warnings"

        internal fun resolveEffectiveBonusMinutes(
            savedMinutes: Int,
            savedDate: String?,
            todayDate: String
        ): Int {
            if (savedMinutes <= 0 || savedDate.isNullOrBlank()) return 0
            return if (savedDate == todayDate) savedMinutes else 0
        }

        internal fun resolveEffectiveDailyMinutes(
            rule: TimeLimitRule,
            nowMs: Long = System.currentTimeMillis()
        ): Int {
            val cal = Calendar.getInstance().apply { timeInMillis = nowMs }
            val dow = cal.get(Calendar.DAY_OF_WEEK)
            val isWeekend = dow == Calendar.SATURDAY || dow == Calendar.SUNDAY
            val weekend = rule.weekendLimitMinutes
            return if (isWeekend && weekend != null && weekend > 0) weekend else rule.dailyLimitMinutes
        }

        fun getStartOfDayMillis(now: Long = System.currentTimeMillis()): Long {
            val cal = Calendar.getInstance().apply {
                timeInMillis = now
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            return cal.timeInMillis
        }

        fun formatDateKey(now: Long = System.currentTimeMillis()): String =
            SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(now))

        fun hasUsageStatsPermission(ctx: Context): Boolean {
            val appOps = ctx.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager ?: return false
            val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                appOps.unsafeCheckOpNoThrow(
                    AppOpsManager.OPSTR_GET_USAGE_STATS,
                    Process.myUid(),
                    ctx.packageName
                )
            } else {
                @Suppress("DEPRECATION")
                appOps.checkOpNoThrow(
                    AppOpsManager.OPSTR_GET_USAGE_STATS,
                    Process.myUid(),
                    ctx.packageName
                )
            }
            return mode == AppOpsManager.MODE_ALLOWED
        }

        /**
         * Agregasi durasi foreground (detik) dari event ACTIVITY_RESUMED (1) & ACTIVITY_PAUSED (2).
         */
        fun aggregateUsageSeconds(
            events: List<UsageEventRecord>,
            startOfDayMillis: Long,
            nowMillis: Long
        ): Map<String, Long> {
            if (nowMillis <= startOfDayMillis) return emptyMap()
            val activeStart = mutableMapOf<String, Long>()
            val totalMillis = mutableMapOf<String, Long>()

            for (ev in events.sortedBy { it.timestamp }) {
                val ts = ev.timestamp.coerceIn(startOfDayMillis, nowMillis)
                when (ev.eventType) {
                    UsageEvents.Event.ACTIVITY_RESUMED -> {
                        if (!activeStart.containsKey(ev.packageName)) {
                            activeStart[ev.packageName] = ts
                        }
                    }
                    UsageEvents.Event.ACTIVITY_PAUSED -> {
                        val startedAt = activeStart.remove(ev.packageName)
                        if (startedAt != null && ts > startedAt) {
                            totalMillis[ev.packageName] = (totalMillis[ev.packageName] ?: 0L) + (ts - startedAt)
                        }
                    }
                }
            }

            // Aplikasi yang masih aktif di foreground sampai nowMillis
            for ((pkg, startedAt) in activeStart) {
                if (nowMillis > startedAt) {
                    totalMillis[pkg] = (totalMillis[pkg] ?: 0L) + (nowMillis - startedAt)
                }
            }

            return totalMillis.mapValues { (_, ms) -> ms / 1000L }
        }
    }

    fun saveRules(rules: List<TimeLimitRule>) {
        val arr = JSONArray()
        rules.forEach { rule ->
            arr.put(
                JSONObject()
                    .put("package_name", rule.packageName)
                    .put("daily_limit_minutes", rule.dailyLimitMinutes)
                    .apply {
                        if (rule.weekendLimitMinutes != null && rule.weekendLimitMinutes > 0) {
                            put("weekend_limit_minutes", rule.weekendLimitMinutes)
                        }
                    }
            )
        }
        prefs.edit().putString(KEY_RULES, arr.toString()).apply()
    }

    fun getRules(): List<TimeLimitRule> {
        val jsonStr = prefs.getString(KEY_RULES, null) ?: return emptyList()
        return try {
            val arr = JSONArray(jsonStr)
            val list = mutableListOf<TimeLimitRule>()
            for (i in 0 until arr.length()) {
                val item = arr.getJSONObject(i)
                val pkg = item.optString("package_name")
                val limit = item.optInt("daily_limit_minutes", 0)
                val weekend = if (item.has("weekend_limit_minutes") && !item.isNull("weekend_limit_minutes")) {
                    item.optInt("weekend_limit_minutes", 0).takeIf { it > 0 }
                } else {
                    null
                }
                if (pkg.isNotEmpty() && limit > 0) {
                    list.add(TimeLimitRule(pkg, limit, weekend))
                }
            }
            list
        } catch (e: Exception) {
            Log.e(tag, "Gagal membaca rules: ${e.message}")
            emptyList()
        }
    }

    fun saveBonusTime(minutes: Int, date: String?) {
        prefs.edit()
            .putInt(KEY_BONUS_MINUTES, minutes.coerceAtLeast(0))
            .putString(KEY_BONUS_DATE, date)
            .apply()
    }

    fun getEffectiveBonusMinutesToday(now: Long = System.currentTimeMillis()): Int {
        val minutes = prefs.getInt(KEY_BONUS_MINUTES, 0)
        val savedDate = prefs.getString(KEY_BONUS_DATE, null)
        return resolveEffectiveBonusMinutes(minutes, savedDate, formatDateKey(now))
    }

    fun getTimeLimitLocked(): Set<String> {
        return prefs.getStringSet(KEY_AUTO_LOCKED, emptySet()) ?: emptySet()
    }

    private fun setTimeLimitLocked(pkgs: Set<String>) {
        prefs.edit().putStringSet(KEY_AUTO_LOCKED, pkgs).apply()
    }

    fun queryUsageSecondsToday(usm: UsageStatsManager?, now: Long = System.currentTimeMillis()): Map<String, Long> {
        if (usm == null) return emptyMap()
        if (!hasUsageStatsPermission(ctx)) {
            Log.w(tag, "Izin PACKAGE_USAGE_STATS (Usage Access) belum diberikan; durasi pemakaian terbaca 0.")
            return emptyMap()
        }
        val start = getStartOfDayMillis(now)
        val records = mutableListOf<UsageEventRecord>()
        try {
            val events = usm.queryEvents(start, now)
            val ev = UsageEvents.Event()
            while (events != null && events.hasNextEvent()) {
                events.getNextEvent(ev)
                if (ev.eventType == UsageEvents.Event.ACTIVITY_RESUMED ||
                    ev.eventType == UsageEvents.Event.ACTIVITY_PAUSED
                ) {
                    records.add(UsageEventRecord(ev.packageName, ev.eventType, ev.timeStamp))
                }
            }
        } catch (e: Exception) {
            Log.w(tag, "Gagal query usage events: ${e.message}")
            return emptyMap()
        }
        return aggregateUsageSeconds(records, start, now)
    }

    fun queryUsageMinutesToday(usm: UsageStatsManager?, now: Long = System.currentTimeMillis()): Map<String, Long> =
        queryUsageSecondsToday(usm, now).mapValues { (_, sec) -> sec / 60L }

    fun resetIfNewDay(policyManager: PolicyManager, now: Long = System.currentTimeMillis()): List<String> {
        val today = formatDateKey(now)
        val lastDate = prefs.getString(KEY_LAST_DATE, null)
        if (lastDate == today) return emptyList()

        val unlocked = mutableListOf<String>()
        if (lastDate != null) {
            val autoLocked = getTimeLimitLocked()
            for (pkg in autoLocked) {
                policyManager.setAppLocked(pkg, false)
                unlocked.add(pkg)
            }
            setTimeLimitLocked(emptySet())
        }
        prefs.edit().putString(KEY_LAST_DATE, today).apply()
        return unlocked
    }

    fun notifyFiveMinuteWarnings(usageSeconds: Map<String, Long>, now: Long = System.currentTimeMillis()) {
        val today = formatDateKey(now)
        val savedDate = prefs.getString(KEY_WARNED_DATE, null)
        val warned = if (savedDate == today) {
            (prefs.getStringSet(KEY_WARNED_PKGS, emptySet()) ?: emptySet()).toMutableSet()
        } else {
            mutableSetOf()
        }

        val rules = getRules()
        val bonusMinutes = getEffectiveBonusMinutesToday(now)
        var changed = savedDate != today
        for (rule in rules) {
            val effectiveLimit = resolveEffectiveDailyMinutes(rule, now) + bonusMinutes
            if (effectiveLimit <= 5 || warned.contains(rule.packageName)) continue
            val limitSec = effectiveLimit * 60L
            val usedSec = usageSeconds[rule.packageName] ?: 0L
            val remainingSec = limitSec - usedSec
            if (remainingSec in 1L..300L) {
                showWarningNotification(rule.packageName, ((remainingSec + 59L) / 60L).toInt())
                warned.add(rule.packageName)
                changed = true
            }
        }

        if (changed) {
            prefs.edit()
                .putString(KEY_WARNED_DATE, today)
                .putStringSet(KEY_WARNED_PKGS, warned)
                .apply()
        }
    }

    private fun showWarningNotification(packageName: String, remainingMinutes: Int) {
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Peringatan Batas Waktu Aplikasi",
                NotificationManager.IMPORTANCE_HIGH
            )
            nm.createNotificationChannel(channel)
        }
        val appLabel = try {
            val ai = ctx.packageManager.getApplicationInfo(packageName, 0)
            ctx.packageManager.getApplicationLabel(ai).toString()
        } catch (_: Exception) {
            packageName
        }
        val notification = NotificationCompat.Builder(ctx, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Batas waktu hampir habis")
            .setContentText("Sisa waktu $appLabel tinggal $remainingMinutes menit lagi hari ini.")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .build()
        nm.notify(packageName.hashCode(), notification)
    }

    fun getActiveLimitMinutes(packageName: String): Int? =
        getRules().firstOrNull { it.packageName == packageName }?.dailyLimitMinutes

    fun getPausedRules(): Map<String, Int> {
        val raw = prefs.getString(KEY_PAUSED_RULES, null) ?: return emptyMap()
        return try {
            val obj = JSONObject(raw)
            val result = mutableMapOf<String, Int>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val v = obj.optInt(k, 0)
                if (v > 0) result[k] = v
            }
            result
        } catch (_: Exception) {
            emptyMap()
        }
    }

    private fun savePausedRules(map: Map<String, Int>) {
        val obj = JSONObject()
        for ((k, v) in map) {
            if (v > 0) obj.put(k, v)
        }
        prefs.edit().putString(KEY_PAUSED_RULES, obj.toString()).apply()
    }

    /**
     * W3: Saat aplikasi diblokir, nonaktifkan batas waktunya sementara dan simpan untuk dipulihkan nanti.
     */
    fun pauseLimitForBlock(packageName: String): Int? {
        val currentRules = getRules()
        val matching = currentRules.firstOrNull { it.packageName == packageName } ?: return null
        saveRules(currentRules.filterNot { it.packageName == packageName })
        val paused = getPausedRules().toMutableMap()
        paused[packageName] = matching.dailyLimitMinutes
        savePausedRules(paused)
        return matching.dailyLimitMinutes
    }

    /**
     * W3: Saat blokir dibuka, pulihkan batas waktu yang sebelumnya dinonaktifkan oleh blokir.
     */
    fun restoreLimitAfterUnblock(packageName: String): Int? {
        val paused = getPausedRules().toMutableMap()
        val minutes = paused.remove(packageName) ?: return null
        savePausedRules(paused)
        upsertLimit(packageName, minutes)
        return minutes
    }

    fun upsertLimit(packageName: String, dailyLimitMinutes: Int) {
        val clamped = dailyLimitMinutes.coerceIn(1, 1440)
        val filtered = getRules().filterNot { it.packageName == packageName }
        saveRules(filtered + TimeLimitRule(packageName, clamped))
        val paused = getPausedRules().toMutableMap()
        if (paused.remove(packageName) != null) {
            savePausedRules(paused)
        }
    }

    fun removeLimit(packageName: String) {
        saveRules(getRules().filterNot { it.packageName == packageName })
        val paused = getPausedRules().toMutableMap()
        if (paused.remove(packageName) != null) {
            savePausedRules(paused)
        }
    }

    fun evaluateAndEnforce(
        usageMinutes: Map<String, Long>,
        policyManager: PolicyManager,
        now: Long = System.currentTimeMillis()
    ): TimeLimitResult {
        val rules = getRules()
        val bonusMinutes = getEffectiveBonusMinutesToday(now)
        val autoLocked = getTimeLimitLocked().toMutableSet()
        val newlyLocked = mutableListOf<String>()
        val newlyUnlocked = mutableListOf<String>()

        val activeRulesMap = rules.associateBy(
            { it.packageName },
            { resolveEffectiveDailyMinutes(it, now) + bonusMinutes }
        )

        // 1. Periksa setiap aturan aktif
        for ((pkg, limitMinutes) in activeRulesMap) {
            val used = usageMinutes[pkg] ?: 0L
            if (used >= limitMinutes) {
                // Lewati batas -> kunci jika belum terkunci oleh batas waktu
                if (!autoLocked.contains(pkg)) {
                    policyManager.setAppLocked(pkg, true)
                    autoLocked.add(pkg)
                    newlyLocked.add(pkg)
                }
            } else {
                // Di bawah batas (misal reset harian atau batas ditambah orang tua)
                if (autoLocked.contains(pkg)) {
                    policyManager.setAppLocked(pkg, false)
                    autoLocked.remove(pkg)
                    newlyUnlocked.add(pkg)
                }
            }
        }

        // 2. Periksa apakah ada package yang dulunya autoLocked tapi aturannya sudah dihapus
        val toRemove = mutableListOf<String>()
        for (lockedPkg in autoLocked) {
            if (!activeRulesMap.containsKey(lockedPkg)) {
                policyManager.setAppLocked(lockedPkg, false)
                toRemove.add(lockedPkg)
                newlyUnlocked.add(lockedPkg)
            }
        }
        autoLocked.removeAll(toRemove.toSet())

        setTimeLimitLocked(autoLocked)
        return TimeLimitResult(newlyLocked, newlyUnlocked)
    }
}

