package id.parentguard

import android.app.AlarmManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Build
import android.os.UserManager
import android.telecom.TelecomManager
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject

/**
 * Pengelola status, lock task, senyap tanpa getar, dan alarm eksak untuk School Time.
 */
object SchoolTimeManager {
    private const val TAG = "SchoolTimeManager"
    private const val PREF_NAME = "pg_school_time"
    private const val KEY_CONFIG = "config_json"
    private const val KEY_ACTIVE = "is_active"
    private const val KEY_WINDOW_END = "window_end_ms"
    private const val KEY_OVERRIDE_UNTIL = "override_until_ms"
    private const val KEY_SAVED_RINGER = "saved_ringer_mode"
    private const val KEY_SUSPENDED = "school_suspended_pkgs"

    private const val REQ_ALARM_END = 4101
    private const val REQ_ALARM_START = 4102

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

    fun isActive(ctx: Context): Boolean = prefs(ctx).getBoolean(KEY_ACTIVE, false)

    fun getActiveWindowEndMs(ctx: Context): Long = prefs(ctx).getLong(KEY_WINDOW_END, 0L)

    fun getConfig(ctx: Context): SchoolTimeConfig {
        val raw = prefs(ctx).getString(KEY_CONFIG, null)
        val overrideUntil = prefs(ctx).getLong(KEY_OVERRIDE_UNTIL, 0L)
        if (raw.isNullOrBlank()) {
            return SchoolTimeConfig(enabled = false, overrideUntilEpochMs = overrideUntil)
        }
        return try {
            parseFromJson(JSONObject(raw), overrideUntil)
        } catch (e: Exception) {
            Log.w(TAG, "Gagal membaca config School Time: ${e.message}")
            SchoolTimeConfig(enabled = false, overrideUntilEpochMs = overrideUntil)
        }
    }

    fun parseFromJson(json: JSONObject, overrideUntilMs: Long = 0L): SchoolTimeConfig {
        val days = mutableListOf<Int>()
        val daysArr = json.optJSONArray("days_of_week")
        if (daysArr != null) {
            for (i in 0 until daysArr.length()) {
                val d = daysArr.optInt(i, -1)
                if (d in 1..7) days.add(d)
            }
        }
        val whitelist = mutableListOf<String>()
        val wlArr = json.optJSONArray("whitelist_packages")
        if (wlArr != null) {
            for (i in 0 until wlArr.length()) {
                val pkg = wlArr.optString(i, "").trim()
                if (pkg.isNotEmpty()) whitelist.add(pkg)
            }
        }
        val schedules = mutableListOf<SchoolTimeScheduleItem>()
        val schArr = json.optJSONArray("schedules")
        if (schArr != null) {
            for (i in 0 until schArr.length()) {
                val obj = schArr.optJSONObject(i) ?: continue
                val schDays = mutableListOf<Int>()
                val schDaysArr = obj.optJSONArray("days_of_week")
                if (schDaysArr != null) {
                    for (j in 0 until schDaysArr.length()) {
                        val d = schDaysArr.optInt(j, -1)
                        if (d in 1..7) schDays.add(d)
                    }
                }
                val start = obj.optString("start_time", "").trim()
                val end = obj.optString("end_time", "").trim()
                if (start.isNotEmpty() && end.isNotEmpty() && schDays.isNotEmpty()) {
                    schedules.add(
                        SchoolTimeScheduleItem(
                            id = obj.optString("id", "st_${i + 1}"),
                            name = obj.optString("name", "Jadwal ${i + 1}"),
                            startTime = start,
                            endTime = end,
                            daysOfWeek = schDays.distinct().sorted()
                        )
                    )
                }
            }
        }
        return SchoolTimeConfig(
            enabled = json.optBoolean("enabled", false),
            startTime = json.optString("start_time", "07:00").ifBlank { "07:00" },
            endTime = json.optString("end_time", "12:00").ifBlank { "12:00" },
            daysOfWeek = if (days.isEmpty()) listOf(1, 2, 3, 4, 5) else days.distinct().sorted(),
            schedules = schedules,
            mode = SchoolTimeMode.fromWire(json.optString("mode", "full_lock")),
            whitelistPackages = whitelist.distinct(),
            overrideUntilEpochMs = maxOf(overrideUntilMs, json.optLong("override_until_ms", 0L))
        )
    }

    fun saveConfig(ctx: Context, config: SchoolTimeConfig) {
        val schArr = JSONArray()
        config.schedules.forEach { s ->
            schArr.put(
                JSONObject()
                    .put("id", s.id)
                    .put("name", s.name)
                    .put("start_time", s.startTime)
                    .put("end_time", s.endTime)
                    .put("days_of_week", JSONArray(s.daysOfWeek))
            )
        }
        val json = JSONObject().apply {
            put("enabled", config.enabled)
            put("start_time", config.startTime)
            put("end_time", config.endTime)
            put("days_of_week", JSONArray(config.daysOfWeek))
            put("schedules", schArr)
            put("mode", config.mode.wireValue)
            put("whitelist_packages", JSONArray(config.whitelistPackages))
        }
        prefs(ctx).edit().putString(KEY_CONFIG, json.toString()).apply()
    }

    fun applyRemoteConfig(ctx: Context, json: JSONObject) {
        val currentOverride = prefs(ctx).getLong(KEY_OVERRIDE_UNTIL, 0L)
        val cfg = parseFromJson(json, currentOverride)
        saveConfig(ctx, cfg)
        evaluateAndApply(ctx)
    }

    fun evaluateAndApply(ctx: Context, nowMs: Long = System.currentTimeMillis()) {
        val appCtx = ctx.applicationContext
        val config = getConfig(appCtx)
        val currentlyActive = isActive(appCtx)
        when (val action = SchoolTimeEngine.evaluateState(config, currentlyActive, nowMs)) {
            is SchoolTimeAction.Start -> startSchoolTime(appCtx, config, action.windowEndMs)
            is SchoolTimeAction.Stop -> stopSchoolTime(appCtx)
            is SchoolTimeAction.None -> {
                if (currentlyActive) {
                    val endMs = SchoolTimeEngine.currentWindowEndMillis(config, nowMs)
                    if (endMs != null) {
                        prefs(appCtx).edit().putLong(KEY_WINDOW_END, endMs).apply()
                        scheduleExactAlarm(appCtx, endMs, REQ_ALARM_END)
                    }
                } else {
                    scheduleNextStartIfEnabled(appCtx, config, nowMs)
                }
            }
        }
    }

    fun ensureCleanStateAtBoot(ctx: Context, nowMs: Long = System.currentTimeMillis()) {
        val appCtx = ctx.applicationContext
        val config = getConfig(appCtx)
        if (!SchoolTimeEngine.isInSchedule(config, nowMs)) {
            stopSchoolTime(appCtx)
        } else {
            val endMs = SchoolTimeEngine.currentWindowEndMillis(config, nowMs) ?: return
            startSchoolTime(appCtx, config, endMs)
        }
    }

    fun endSessionOverride(ctx: Context, nowMs: Long = System.currentTimeMillis()) {
        val appCtx = ctx.applicationContext
        val config = getConfig(appCtx)
        val windowEnd = SchoolTimeEngine.currentWindowEndMillis(config, nowMs)
            ?: (nowMs + 12L * 60L * 60L * 1000L)
        prefs(appCtx).edit().putLong(KEY_OVERRIDE_UNTIL, windowEnd).apply()
        stopSchoolTime(appCtx)
        SyncStateManager.syncLocalChangeAsync(appCtx)
    }

    private fun startSchoolTime(ctx: Context, config: SchoolTimeConfig, windowEndMs: Long) {
        val dpm = ctx.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
        val admin = ComponentName(ctx, AdminReceiver::class.java)
        val isOwner = dpm?.isDeviceOwnerApp(ctx.packageName) == true
        val policy = PolicyManager(ctx)

        val allowed = resolveAllowedPackages(ctx, config, policy.savedLocked())
        if (isOwner && dpm != null) {
            try {
                dpm.setLockTaskPackages(admin, allowed.toTypedArray())
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    dpm.setLockTaskFeatures(admin, DevicePolicyManager.LOCK_TASK_FEATURE_NONE)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Gagal mengatur LockTaskPackages School Time: ${e.message}")
            }
        }

        applySilentNoVibrate(ctx, dpm, admin, isOwner)
        suspendNonAllowedApps(ctx, dpm, admin, isOwner, allowed)

        prefs(ctx).edit()
            .putBoolean(KEY_ACTIVE, true)
            .putLong(KEY_WINDOW_END, windowEndMs)
            .apply()

        scheduleExactAlarm(ctx, windowEndMs, REQ_ALARM_END)
        SchoolTimeActivity.launch(ctx)
    }

    fun stopSchoolTime(ctx: Context) {
        val appCtx = ctx.applicationContext
        val dpm = appCtx.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
        val admin = ComponentName(appCtx, AdminReceiver::class.java)
        val isOwner = dpm?.isDeviceOwnerApp(appCtx.packageName) == true

        restoreAudioAndVolume(appCtx, dpm, admin, isOwner)
        unsuspendSchoolApps(appCtx, dpm, admin, isOwner)

        if (isOwner && dpm != null && !PolicyManager(appCtx).isAnyDeviceLocked()) {
            try {
                dpm.setLockTaskPackages(admin, emptyArray())
            } catch (e: Exception) {
                Log.w(TAG, "Gagal mengosongkan LockTaskPackages: ${e.message}")
            }
        }

        prefs(appCtx).edit()
            .putBoolean(KEY_ACTIVE, false)
            .putLong(KEY_WINDOW_END, 0L)
            .apply()

        appCtx.sendBroadcast(Intent(SchoolTimeActivity.ACTION_END_SCHOOL_TIME).setPackage(appCtx.packageName))
        scheduleNextStartIfEnabled(appCtx, getConfig(appCtx), System.currentTimeMillis())
    }

    fun resolveAllowedPackages(ctx: Context, config: SchoolTimeConfig, permanentlyLocked: Set<String>): Set<String> {
        val allowed = mutableSetOf(
            ctx.packageName,
            "com.android.phone",
            "com.android.server.telecom",
            "com.google.android.dialer",
            "com.samsung.android.dialer",
            "com.samsung.android.incallui"
        )
        try {
            val tm = ctx.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager
            tm?.defaultDialerPackage?.takeIf { it.isNotBlank() }?.let { allowed.add(it) }
        } catch (_: Exception) {
        }
        try {
            val resolved = ctx.packageManager.resolveActivity(Intent(Intent.ACTION_DIAL), 0)?.activityInfo?.packageName
            if (!resolved.isNullOrBlank()) allowed.add(resolved)
        } catch (_: Exception) {
        }

        if (config.mode == SchoolTimeMode.WHITELIST) {
            config.whitelistPackages
                .filter { !permanentlyLocked.contains(it) }
                .forEach { allowed.add(it) }
        }
        return allowed
    }

    private fun applySilentNoVibrate(
        ctx: Context,
        dpm: DevicePolicyManager?,
        admin: ComponentName,
        isOwner: Boolean
    ) {
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        if (am != null) {
            if (!prefs(ctx).contains(KEY_SAVED_RINGER)) {
                prefs(ctx).edit().putInt(KEY_SAVED_RINGER, am.ringerMode).apply()
            }
            try {
                am.ringerMode = AudioManager.RINGER_MODE_SILENT
            } catch (e: Exception) {
                Log.w(TAG, "Gagal set RINGER_MODE_SILENT: ${e.message}")
            }
            listOf(
                AudioManager.STREAM_RING,
                AudioManager.STREAM_NOTIFICATION,
                AudioManager.STREAM_ALARM,
                AudioManager.STREAM_MUSIC,
                AudioManager.STREAM_SYSTEM
            ).forEach { stream ->
                try {
                    am.setStreamVolume(stream, 0, 0)
                } catch (_: Exception) {
                }
            }
        }

        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        if (nm != null && nm.isNotificationPolicyAccessGranted) {
            try {
                nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_NONE)
            } catch (_: Exception) {
            }
        }

        if (isOwner && dpm != null) {
            try {
                dpm.setMasterVolumeMuted(admin, true)
                dpm.addUserRestriction(admin, UserManager.DISALLOW_ADJUST_VOLUME)
            } catch (e: Exception) {
                Log.w(TAG, "Gagal mute master volume / DISALLOW_ADJUST_VOLUME: ${e.message}")
            }
        }
    }

    private fun restoreAudioAndVolume(
        ctx: Context,
        dpm: DevicePolicyManager?,
        admin: ComponentName,
        isOwner: Boolean
    ) {
        if (isOwner && dpm != null) {
            try {
                dpm.clearUserRestriction(admin, UserManager.DISALLOW_ADJUST_VOLUME)
                dpm.setMasterVolumeMuted(admin, false)
            } catch (e: Exception) {
                Log.w(TAG, "Gagal pulihkan master volume: ${e.message}")
            }
        }

        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        if (nm != null && nm.isNotificationPolicyAccessGranted) {
            try {
                nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL)
            } catch (_: Exception) {
            }
        }

        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        if (am != null && prefs(ctx).contains(KEY_SAVED_RINGER)) {
            val savedRinger = prefs(ctx).getInt(KEY_SAVED_RINGER, AudioManager.RINGER_MODE_NORMAL)
            try {
                am.ringerMode = savedRinger
            } catch (_: Exception) {
            }
            prefs(ctx).edit().remove(KEY_SAVED_RINGER).apply()
        }
    }

    private fun suspendNonAllowedApps(
        ctx: Context,
        dpm: DevicePolicyManager?,
        admin: ComponentName,
        isOwner: Boolean,
        allowed: Set<String>
    ) {
        if (!isOwner || dpm == null) return
        val launchIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val launchables = ctx.packageManager.queryIntentActivities(launchIntent, 0)
            .mapNotNull { it.activityInfo?.packageName }
            .distinct()
            .filter { !allowed.contains(it) }

        if (launchables.isEmpty()) return
        try {
            dpm.setPackagesSuspended(admin, launchables.toTypedArray(), true)
            prefs(ctx).edit().putStringSet(KEY_SUSPENDED, launchables.toSet()).apply()
        } catch (e: Exception) {
            Log.w(TAG, "Sebagian aplikasi gagal disuspend saat School Time: ${e.message}")
        }
    }

    private fun unsuspendSchoolApps(
        ctx: Context,
        dpm: DevicePolicyManager?,
        admin: ComponentName,
        isOwner: Boolean
    ) {
        val suspended = prefs(ctx).getStringSet(KEY_SUSPENDED, emptySet())?.toSet() ?: emptySet()
        if (suspended.isEmpty()) return
        val permanentlyLocked = PolicyManager(ctx).savedLocked()
        val toRestore = suspended.filter { !permanentlyLocked.contains(it) }
        if (isOwner && dpm != null && toRestore.isNotEmpty()) {
            try {
                dpm.setPackagesSuspended(admin, toRestore.toTypedArray(), false)
            } catch (e: Exception) {
                Log.w(TAG, "Gagal membuka suspend School Time: ${e.message}")
            }
        }
        prefs(ctx).edit().remove(KEY_SUSPENDED).apply()
    }

    private fun scheduleNextStartIfEnabled(ctx: Context, config: SchoolTimeConfig, nowMs: Long) {
        val nextStart = SchoolTimeEngine.nextWindowStartMillis(config, nowMs) ?: return
        scheduleExactAlarm(ctx, nextStart, REQ_ALARM_START)
    }

    private fun scheduleExactAlarm(ctx: Context, triggerAtMs: Long, requestCode: Int) {
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val intent = Intent(ctx, SchoolTimeAlarmReceiver::class.java)
        val pi = PendingIntent.getBroadcast(
            ctx,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !am.canScheduleExactAlarms()) {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMs, pi)
            } else {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMs, pi)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Gagal menjadwalkan alarm School Time: ${e.message}")
        }
    }
}
