package id.parentguard

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.os.UserManager
import android.util.Log

/**
 * Semua kebijakan Device Owner di satu tempat.
 * Menangani pengecekan hak Device Owner secara aman (null-safety & exception-safety).
 */
open class PolicyManager(protected val ctx: Context) {

    private val tag = "PolicyManager"
    private val dpm = ctx.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
    private val admin = ComponentName(ctx, AdminReceiver::class.java)
    private val prefs = ctx.getSharedPreferences("pg_state", Context.MODE_PRIVATE)

    open fun isOwner(): Boolean {
        return try {
            dpm?.isDeviceOwnerApp(ctx.packageName) == true
        } catch (e: Exception) {
            Log.e(tag, "Gagal memeriksa status Device Owner", e)
            false
        }
    }

    /** Dipanggil saat pertama aktif dan setiap boot. */
    fun applyBaseline() {
        if (!isOwner() || dpm == null) {
            Log.w(tag, "Aplikasi bukan Device Owner, baseline tidak dapat diterapkan.")
            return
        }

        try {
            // 1. Aplikasi ini tidak bisa di-uninstall / di-force-stop / dihapus datanya
            dpm.setUninstallBlocked(admin, ctx.packageName, true)
        } catch (e: Exception) {
            Log.e(tag, "Gagal memblokir uninstall untuk aplikasi", e)
        }

        // 2. Tutup celah umum untuk bypass
        val blocked = mutableListOf(
            UserManager.DISALLOW_FACTORY_RESET,        // reset dari Settings
            UserManager.DISALLOW_SAFE_BOOT,            // safe mode (mematikan app pihak ketiga)
            UserManager.DISALLOW_ADD_USER,             // buat user/profil baru
            UserManager.DISALLOW_REMOVE_USER,
            UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES,
            UserManager.DISALLOW_UNINSTALL_APPS,       // anak tidak bisa uninstall app apa pun
            UserManager.DISALLOW_APPS_CONTROL,         // tidak bisa force stop / clear data
            UserManager.DISALLOW_CONFIG_VPN            // kunci konfigurasi VPN
        )

        if (prefs.getBoolean(KEY_ACCOUNTS_LOCKED, true)) {
            blocked.add(UserManager.DISALLOW_MODIFY_ACCOUNTS)
        }

        // API 28+ (Android 9 Pie) untuk DISALLOW_CONFIG_DATE_TIME
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            blocked.add(UserManager.DISALLOW_CONFIG_DATE_TIME)
        }

        // Kunci waktu otomatis agar tidak bisa diubah secara manual
        try {
            @Suppress("DEPRECATION")
            dpm.setAutoTimeRequired(admin, true)
        } catch (e: Exception) {
            Log.w(tag, "Gagal menerapkan auto-time required: ${e.message}")
        }

        // Jangan blokir debugging pada build debuggable agar pengujian on-device/ADB di emulator tetap dapat berjalan
        val isDebuggable = (ctx.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0
        val shouldLockDebugging = prefs.getBoolean(KEY_USB_DEBUGGING_LOCKED, !isDebuggable)
        if (!isDebuggable && shouldLockDebugging) {
            blocked.add(UserManager.DISALLOW_DEBUGGING_FEATURES)
            try {
                dpm.setGlobalSetting(admin, android.provider.Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, "0")
                dpm.setGlobalSetting(admin, android.provider.Settings.Global.ADB_ENABLED, "0")
            } catch (e: Exception) {
                Log.w(tag, "Gagal menerapkan global setting opsi pengembang/adb di baseline: ${e.message}")
            }
        }

        for (restriction in blocked) {
            try {
                dpm.addUserRestriction(admin, restriction)
            } catch (e: Exception) {
                Log.w(tag, "Gagal menerapkan restriction $restriction: ${e.message}")
            }
        }

        // 3. Terapkan ulang daftar app terkunci & tersembunyi yang tersimpan
        savedLocked().forEach { setAppLocked(it, true) }
        savedHidden().forEach { setAppHidden(it, true) }

        // 4. Sesuaikan nama pengelola & pesan bantuan agar transparan milik Orang Tua
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            try {
                dpm.setOrganizationName(admin, "Orang Tua (ParentGuard)")
                dpm.setDeviceOwnerLockScreenInfo(admin, "Perangkat ini dipantau oleh Orang Tua (ParentGuard)")
                dpm.setShortSupportMessage(admin, "Dibatasi oleh Orang Tua (ParentGuard). Hubungi orang tua untuk izin.")
                dpm.setLongSupportMessage(
                    admin,
                    "Perangkat ini dikelola oleh Orang Tua melalui ParentGuard untuk keamanan dan pengaturan waktu layar anak."
                )
            } catch (e: Exception) {
                Log.w(tag, "Gagal mengatur pesan organisasi/bantuan DPM: ${e.message}")
            }
        }

        // 5. Berikan izin esensial (lokasi & notifikasi) secara otomatis untuk Device Owner
        val requiredPerms = listOf(
            android.Manifest.permission.ACCESS_FINE_LOCATION,
            android.Manifest.permission.ACCESS_COARSE_LOCATION,
            android.Manifest.permission.POST_NOTIFICATIONS
        )
        for (perm in requiredPerms) {
            try {
                dpm.setPermissionGrantState(admin, ctx.packageName, perm, DevicePolicyManager.PERMISSION_GRANT_STATE_GRANTED)
            } catch (e: Exception) {
                Log.w(tag, "Gagal setPermissionGrantState $perm: ${e.message}")
            }
        }

        // 5. Terapkan ulang konfigurasi Private DNS ramah keluarga bila tersimpan (API 29+)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val savedHost = savedDnsHost()
            val savedMode = savedDnsMode()
            if (!savedHost.isNullOrBlank() && savedMode == DNS_MODE_SPECIFIED) {
                try {
                    dpm.setGlobalPrivateDnsModeSpecifiedHost(admin, savedHost)
                } catch (e: Exception) {
                    Log.w(tag, "Gagal reapply private DNS: ${e.message}")
                }
            }
        }
    }

    /** Kunci app: di-suspend (ikon abu-abu, tidak bisa dibuka); fallback ke hidden jika OS menolak suspend (mis. Play Store). */
    open fun setAppLocked(pkg: String, locked: Boolean): Boolean {
        if (!isOwner() || dpm == null || pkg == ctx.packageName) {
            return false
        }
        return try {
            val hiddenFallbackSet = savedLockedViaHidden().toMutableSet()
            val ok = if (locked) {
                val failed = dpm.setPackagesSuspended(admin, arrayOf(pkg), true)
                if (failed.isEmpty()) {
                    hiddenFallbackSet.remove(pkg)
                    true
                } else {
                    val hiddenOk = dpm.setApplicationHidden(admin, pkg, true)
                    if (hiddenOk) {
                        hiddenFallbackSet.add(pkg)
                    }
                    hiddenOk
                }
            } else {
                val unsuspendOk = dpm.setPackagesSuspended(admin, arrayOf(pkg), false).isEmpty()
                val unhideOk = if (hiddenFallbackSet.remove(pkg)) {
                    dpm.setApplicationHidden(admin, pkg, false)
                } else {
                    true
                }
                unsuspendOk || unhideOk
            }

            if (ok) {
                val set = savedLocked().toMutableSet()
                if (locked) set.add(pkg) else set.remove(pkg)
                prefs.edit()
                    .putStringSet("locked", set)
                    .putStringSet(KEY_LOCKED_VIA_HIDDEN, hiddenFallbackSet)
                    .apply()
            }
            ok
        } catch (e: Exception) {
            Log.e(tag, "Gagal mengubah status kunci untuk $pkg", e)
            false
        }
    }

    open fun savedLockedViaHidden(): Set<String> =
        prefs.getStringSet(KEY_LOCKED_VIA_HIDDEN, emptySet())?.toSet() ?: emptySet()

    /** Sembunyikan app dari launcher/drawer secara total tanpa hapus data. */
    open fun setAppHidden(pkg: String, hidden: Boolean): Boolean {
        if (!isOwner() || dpm == null || pkg == ctx.packageName) {
            return false
        }
        return try {
            val ok = dpm.setApplicationHidden(admin, pkg, hidden)
            val set = savedHidden().toMutableSet()
            if (hidden) set.add(pkg) else set.remove(pkg)
            prefs.edit().putStringSet("hidden", set).apply()
            ok
        } catch (e: Exception) {
            Log.e(tag, "Gagal mengubah status hidden untuk $pkg", e)
            false
        }
    }

    data class UninstallValidation(
        val allowed: Boolean,
        val reason: String? = null,
        val isSystemApp: Boolean = false
    )

    fun validateUninstallTarget(
        pkg: String,
        selfPackage: String = ctx.packageName,
        isSystemApp: Boolean = false,
        isEssential: Boolean = false
    ): UninstallValidation {
        val clean = pkg.trim()
        if (clean.isEmpty()) {
            return UninstallValidation(false, "Nama paket kosong")
        }
        if (clean == selfPackage) {
            return UninstallValidation(false, "ParentGuard tidak dapat di-uninstall")
        }
        if (isEssential || ESSENTIAL_UNINSTALL_PROTECTED.contains(clean)) {
            return UninstallValidation(false, "Paket esensial sistem tidak dapat di-uninstall")
        }
        if (isSystemApp) {
            return UninstallValidation(false, "Aplikasi sistem tidak dapat di-uninstall; gunakan Sembunyikan", isSystemApp = true)
        }
        return UninstallValidation(true)
    }

    /** Hapus aplikasi secara senyap tanpa konfirmasi anak, cabut DISALLOW_UNINSTALL_APPS sementara lalu pulihkan di finally. */
    @android.annotation.SuppressLint("MissingPermission")
    open fun uninstallApp(pkg: String): Boolean = uninstallAppWithResult(pkg, null).first

    @android.annotation.SuppressLint("MissingPermission")
    open fun uninstallAppWithResult(pkg: String, commandId: Long? = null): Pair<Boolean, String?> {
        if (!isOwner()) {
            return false to "Perangkat bukan Device Owner"
        }

        val appInfo = try {
            ctx.packageManager.getApplicationInfo(pkg, 0)
        } catch (e: Exception) {
            return false to "Paket $pkg tidak terpasang"
        }

        val isSystem = (appInfo.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0 ||
            (appInfo.flags and android.content.pm.ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
        val isEssential = resolveLockTaskDialerPackages().contains(pkg)
        val validation = validateUninstallTarget(
            pkg = pkg,
            selfPackage = ctx.packageName,
            isSystemApp = isSystem,
            isEssential = isEssential
        )
        if (!validation.allowed) {
            return false to validation.reason
        }

        return try {
            dpm?.clearUserRestriction(admin, UserManager.DISALLOW_UNINSTALL_APPS)
            val packageInstaller = ctx.packageManager.packageInstaller
            val intent = android.content.Intent(ctx, AdminReceiver::class.java).apply {
                action = ACTION_UNINSTALL_COMPLETE
                putExtra("package_name", pkg)
                if (commandId != null) {
                    putExtra("command_id", commandId)
                }
            }
            val pendingIntent = android.app.PendingIntent.getBroadcast(
                ctx,
                pkg.hashCode(),
                intent,
                android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_MUTABLE
            )
            packageInstaller.uninstall(pkg, pendingIntent.intentSender)
            true to null
        } catch (e: Exception) {
            Log.e(tag, "Gagal uninstall $pkg", e)
            false to (e.message ?: "Gagal uninstall $pkg")
        } finally {
            try {
                dpm?.addUserRestriction(admin, UserManager.DISALLOW_UNINSTALL_APPS)
            } catch (e: Exception) {
                Log.e(tag, "Gagal memulihkan DISALLOW_UNINSTALL_APPS", e)
            }
        }
    }

    open fun isRemoteDeviceLocked(nowMs: Long = System.currentTimeMillis()): Boolean {
        val locked = prefs.getBoolean("remote_device_locked", false)
        if (!locked) return false
        val expiresAt = prefs.getLong("remote_device_lock_expires_at", 0L)
        if (expiresAt > 0L && nowMs >= expiresAt) {
            setRemoteDeviceLocked(false)
            return false
        }
        return true
    }

    open fun getRemoteDeviceLockExpiresAtMs(): Long =
        prefs.getLong("remote_device_lock_expires_at", 0L)

    open fun getUnlockedAtDesiredVersion(): Long =
        prefs.getLong("remote_lock_unlocked_version", -1L)

    open fun markUnlockedAtDesiredVersion(version: Long) {
        prefs.edit().putLong("remote_lock_unlocked_version", version).apply()
    }

    private fun resolveLockTaskDialerPackages(): List<String> {
        val pkgs = mutableSetOf<String>()
        try {
            val tm = ctx.getSystemService(Context.TELECOM_SERVICE) as? android.telecom.TelecomManager
            tm?.defaultDialerPackage?.takeIf { it.isNotBlank() }?.let { pkgs.add(it) }
        } catch (_: Exception) {
        }
        try {
            val dialIntent = android.content.Intent(android.content.Intent.ACTION_DIAL)
            val resolved = ctx.packageManager.resolveActivity(dialIntent, 0)?.activityInfo?.packageName
            if (!resolved.isNullOrBlank()) pkgs.add(resolved)
        } catch (_: Exception) {
        }
        return pkgs.toList()
    }

    open fun isDowntimeDeviceLocked(): Boolean =
        prefs.getBoolean("downtime_device_locked", false)

    open fun isAnyDeviceLocked(nowMs: Long = System.currentTimeMillis()): Boolean =
        isRemoteDeviceLocked(nowMs) || isDowntimeDeviceLocked()

    open fun setDowntimeDeviceLocked(locked: Boolean): Boolean {
        prefs.edit().putBoolean("downtime_device_locked", locked).apply()
        val anyLocked = isAnyDeviceLocked()
        if (isOwner() && dpm != null) {
            try {
                if (anyLocked) {
                    val allowed = (listOf(ctx.packageName) + resolveLockTaskDialerPackages()).distinct().toTypedArray()
                    dpm.setLockTaskPackages(admin, allowed)
                } else {
                    dpm.setLockTaskPackages(admin, emptyArray())
                }
            } catch (e: Exception) {
                Log.w(tag, "Gagal atur LockTaskPackages downtime: ${e.message}")
            }
        }
        if (!anyLocked) {
            ctx.sendBroadcast(android.content.Intent(DeviceLockActivity.ACTION_UNLOCK_DEVICE).setPackage(ctx.packageName))
        }
        return true
    }

    open fun setRemoteDeviceLocked(
        locked: Boolean,
        maxDurationMs: Long = 24L * 60L * 60L * 1000L,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        val expiresAt = if (locked && maxDurationMs > 0L) nowMs + maxDurationMs else 0L
        prefs.edit()
            .putBoolean("remote_device_locked", locked)
            .putLong("remote_device_lock_expires_at", expiresAt)
            .apply()
        val anyLocked = locked || isDowntimeDeviceLocked()
        if (isOwner() && dpm != null) {
            try {
                if (anyLocked) {
                    val allowed = (listOf(ctx.packageName) + resolveLockTaskDialerPackages()).distinct().toTypedArray()
                    dpm.setLockTaskPackages(admin, allowed)
                } else {
                    dpm.setLockTaskPackages(admin, emptyArray())
                }
            } catch (e: Exception) {
                Log.w(tag, "Gagal atur LockTaskPackages: ${e.message}")
            }
        }
        if (!anyLocked) {
            ctx.sendBroadcast(android.content.Intent(DeviceLockActivity.ACTION_UNLOCK_DEVICE).setPackage(ctx.packageName))
        }
        return true
    }

    fun buildFrpPolicyConfig(enabled: Boolean, accounts: List<String>): Pair<Boolean, List<String>> {
        val clean = accounts.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.distinct()
        return (enabled && clean.isNotEmpty()) to clean
    }

    open fun setFactoryResetProtection(enabled: Boolean, accounts: List<String>): Boolean {
        if (!isOwner() || dpm == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            return false
        }
        val (effectiveEnabled, cleanAccounts) = buildFrpPolicyConfig(enabled, accounts)
        return try {
            val policy = android.app.admin.FactoryResetProtectionPolicy.Builder()
                .setFactoryResetProtectionAccounts(if (effectiveEnabled) cleanAccounts else emptyList())
                .setFactoryResetProtectionEnabled(effectiveEnabled)
                .build()
            dpm.setFactoryResetProtectionPolicy(admin, policy)
            true
        } catch (e: Exception) {
            Log.e(tag, "Gagal mengatur FRP policy: ${e.message}")
            false
        }
    }

    open fun lockDeviceNow(): Boolean {
        if (!isOwner() || dpm == null) {
            Log.w(tag, "Gagal mengunci: bukan Device Owner")
            return false
        }
        return try {
            dpm.lockNow()
            true
        } catch (e: Exception) {
            Log.e(tag, "Gagal memanggil lockNow()", e)
            false
        }
    }

    open fun savedLocked(): Set<String> = prefs.getStringSet("locked", emptySet()) ?: emptySet()

    open fun savedHidden(): Set<String> = prefs.getStringSet("hidden", emptySet()) ?: emptySet()

    /**
     * Menerapkan filter web keluarga via Private DNS (DNS-over-TLS) DevicePolicyManager.
     * Memerlukan Android 10+ (API 29+).
     */
    open fun setPrivateDns(mode: String = DNS_MODE_SPECIFIED, host: String? = null): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            Log.w(tag, "Private DNS via Device Policy Manager memerlukan Android 10 (API 29+)")
            return false
        }
        if (!isOwner() || dpm == null) {
            return false
        }
        return try {
            val resolvedHost = when (host?.lowercase()?.trim()) {
                "cloudflare", "cloudflare_family" -> DNS_PRESET_CLOUDFLARE
                "cleanbrowsing", "cleanbrowsing_family" -> DNS_PRESET_CLEANBROWSING
                "adguard", "adguard_family" -> DNS_PRESET_ADGUARD
                else -> host?.trim()
            }

            if (mode.equals(DNS_MODE_OPPORTUNISTIC, ignoreCase = true) || mode.equals("off", ignoreCase = true) || resolvedHost.isNullOrBlank()) {
                val res = dpm.setGlobalPrivateDnsModeOpportunistic(admin)
                prefs.edit().putString("dns_mode", DNS_MODE_OPPORTUNISTIC).remove("dns_host").apply()
                res == DevicePolicyManager.PRIVATE_DNS_SET_NO_ERROR
            } else {
                val res = dpm.setGlobalPrivateDnsModeSpecifiedHost(admin, resolvedHost)
                prefs.edit().putString("dns_mode", DNS_MODE_SPECIFIED).putString("dns_host", resolvedHost).apply()
                res == DevicePolicyManager.PRIVATE_DNS_SET_NO_ERROR
            }
        } catch (e: Exception) {
            Log.e(tag, "Gagal mengatur Private DNS: ${e.message}", e)
            false
        }
    }

    open fun savedDnsHost(): String? = prefs.getString("dns_host", null)

    open fun savedDnsMode(): String = prefs.getString("dns_mode", DNS_MODE_OPPORTUNISTIC) ?: DNS_MODE_OPPORTUNISTIC

    open fun isUsbDebuggingLocked(): Boolean {
        if (!isOwner() || dpm == null) {
            return prefs.getBoolean(KEY_USB_DEBUGGING_LOCKED, false)
        }
        val userManager = ctx.getSystemService(Context.USER_SERVICE) as? UserManager
        val hasRestriction = userManager?.userRestrictions?.getBoolean(UserManager.DISALLOW_DEBUGGING_FEATURES) ?: false
        return hasRestriction || prefs.getBoolean(KEY_USB_DEBUGGING_LOCKED, false)
    }

    open fun setUsbDebuggingLocked(locked: Boolean, forceOnDebuggable: Boolean = false): Boolean {
        if (!isOwner() || dpm == null) {
            Log.w(tag, "Bukan Device Owner, tidak dapat mengubah proteksi USB debugging.")
            return false
        }

        val isDebuggable = (ctx.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0
        if (isDebuggable && locked && !forceOnDebuggable) {
            Log.w(tag, "Melewati penguncian USB debugging pada build debuggable untuk menjaga koneksi ADB pengujian.")
            return false
        }

        return try {
            if (locked) {
                dpm.addUserRestriction(admin, UserManager.DISALLOW_DEBUGGING_FEATURES)
                try {
                    dpm.setGlobalSetting(admin, android.provider.Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, "0")
                    dpm.setGlobalSetting(admin, android.provider.Settings.Global.ADB_ENABLED, "0")
                } catch (e: Exception) {
                    Log.w(tag, "Gagal setGlobalSetting opsi pengembang / adb: ${e.message}")
                }
            } else {
                dpm.clearUserRestriction(admin, UserManager.DISALLOW_DEBUGGING_FEATURES)
            }
            prefs.edit().putBoolean(KEY_USB_DEBUGGING_LOCKED, locked).apply()
            Log.i(tag, "Status proteksi USB debugging diatur ke: $locked")
            true
        } catch (e: Exception) {
            Log.e(tag, "Gagal mengatur proteksi USB debugging: ${e.message}")
            false
        }
    }

    open fun isAccountsLocked(): Boolean {
        if (!isOwner() || dpm == null) {
            return prefs.getBoolean(KEY_ACCOUNTS_LOCKED, true)
        }
        val userManager = ctx.getSystemService(Context.USER_SERVICE) as? UserManager
        val hasRestriction = userManager?.userRestrictions?.getBoolean(UserManager.DISALLOW_MODIFY_ACCOUNTS) ?: false
        return hasRestriction || prefs.getBoolean(KEY_ACCOUNTS_LOCKED, true)
    }

    open fun setAccountsLocked(locked: Boolean): Boolean {
        if (!isOwner() || dpm == null) {
            Log.w(tag, "Bukan Device Owner, tidak dapat mengubah proteksi akun Google.")
            return false
        }

        return try {
            if (locked) {
                dpm.addUserRestriction(admin, UserManager.DISALLOW_MODIFY_ACCOUNTS)
            } else {
                dpm.clearUserRestriction(admin, UserManager.DISALLOW_MODIFY_ACCOUNTS)
            }
            prefs.edit().putBoolean(KEY_ACCOUNTS_LOCKED, locked).apply()
            Log.i(tag, "Status proteksi akun Google diatur ke: $locked")
            true
        } catch (e: Exception) {
            Log.e(tag, "Gagal mengatur proteksi akun Google: ${e.message}")
            false
        }
    }

    companion object {
        const val KEY_USB_DEBUGGING_LOCKED = "usb_debugging_locked"
        const val KEY_ACCOUNTS_LOCKED = "accounts_locked"
        const val KEY_LOCKED_VIA_HIDDEN = "locked_via_hidden"

        const val DNS_PRESET_CLOUDFLARE = "family.cloudflare-dns.com"
        const val DNS_PRESET_CLEANBROWSING = "family-filter-dns.cleanbrowsing.org"
        const val DNS_PRESET_ADGUARD = "family.adguard-dns.com"

        const val DNS_MODE_SPECIFIED = "specified"
        const val DNS_MODE_OPPORTUNISTIC = "opportunistic"
        const val ACTION_UNINSTALL_COMPLETE = "id.parentguard.ACTION_UNINSTALL_COMPLETE"

        private val ESSENTIAL_UNINSTALL_PROTECTED = setOf(
            "com.android.settings",
            "com.android.systemui",
            "com.android.phone",
            "com.android.server.telecom",
            "com.google.android.dialer",
            "com.samsung.android.dialer",
            "com.samsung.android.incallui"
        )
    }
}
