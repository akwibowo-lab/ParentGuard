package id.parentguard

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject

data class WebFilterConfig(
    val mode: String = MODE_OFF, // off | block | allow
    val domains: List<String> = emptyList(),
    val disableIncognito: Boolean = true,
    val disableDoh: Boolean = true,
    val forceSafeSearch: Boolean = false,
    val suspendOtherBrowsers: Boolean = false
) {
    companion object {
        const val MODE_OFF = "off"
        const val MODE_BLOCK = "block"
        const val MODE_ALLOW = "allow"
    }
}

data class ChromePolicyPayload(
    val urlBlocklist: List<String>,
    val urlAllowlist: List<String>,
    val incognitoModeAvailability: Int?,
    val dnsOverHttpsMode: String?,
    val forceGoogleSafeSearch: Boolean?
)

/**
 * Mengelola kebijakan filter situs web per domain di Google Chrome via DevicePolicyManager.setApplicationRestrictions.
 */
class WebFilterManager(private val ctx: Context) {

    private val tag = "WebFilterManager"
    private val prefs = ctx.getSharedPreferences("pg_web_filter", Context.MODE_PRIVATE)

    companion object {
        const val CHROME_PACKAGE = "com.android.chrome"

        val OTHER_BROWSER_PACKAGES = listOf(
            "com.sec.android.app.sbrowser", // Samsung Internet
            "com.opera.browser",
            "com.opera.mini.native",
            "org.mozilla.firefox",
            "com.microsoft.emmx", // Edge
            "com.brave.browser",
            "com.duckduckgo.mobile.android",
            "com.UCMobile.intl",
            "com.kiwibrowser.browser",
            "com.android.browser"
        )

        private const val KEY_CONFIG = "config_json"
        private const val KEY_SUSPENDED_BROWSERS = "suspended_browsers"

        fun normalizeDomain(raw: String): String? {
            var d = raw.trim().lowercase()
            if (d.isEmpty()) return null
            d = d.removePrefix("https://").removePrefix("http://")
            d = d.substringBefore('/').substringBefore('?').substringBefore('#')
            d = d.removePrefix("*.")
            d = d.trimEnd('.')
            if (d.isEmpty() || d.contains(' ') || !d.contains('.')) return null
            return d
        }

        fun normalizeDomains(rawList: List<String>): List<String> =
            rawList.mapNotNull { normalizeDomain(it) }.distinct()

        fun buildChromePolicyPayload(config: WebFilterConfig): ChromePolicyPayload {
            val domains = normalizeDomains(config.domains)
            val blocklist: List<String>
            val allowlist: List<String>

            when (config.mode) {
                WebFilterConfig.MODE_BLOCK -> {
                    blocklist = domains
                    allowlist = emptyList()
                }
                WebFilterConfig.MODE_ALLOW -> {
                    blocklist = listOf("*")
                    allowlist = domains
                }
                else -> {
                    blocklist = emptyList()
                    allowlist = emptyList()
                }
            }

            val active = config.mode != WebFilterConfig.MODE_OFF
            return ChromePolicyPayload(
                urlBlocklist = blocklist,
                urlAllowlist = allowlist,
                incognitoModeAvailability = if (active && config.disableIncognito) 1 else null,
                dnsOverHttpsMode = if (active && config.disableDoh) "off" else null,
                forceGoogleSafeSearch = if (active && config.forceSafeSearch) true else null
            )
        }

        fun fromJson(obj: JSONObject?): WebFilterConfig {
            if (obj == null) return WebFilterConfig()
            val mode = obj.optString("mode", WebFilterConfig.MODE_OFF)
            val arr = obj.optJSONArray("domains")
            val domains = mutableListOf<String>()
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    normalizeDomain(arr.optString(i, ""))?.let { domains.add(it) }
                }
            }
            return WebFilterConfig(
                mode = if (mode in listOf(WebFilterConfig.MODE_OFF, WebFilterConfig.MODE_BLOCK, WebFilterConfig.MODE_ALLOW)) mode else WebFilterConfig.MODE_OFF,
                domains = domains.distinct(),
                disableIncognito = obj.optBoolean("disable_incognito", true),
                disableDoh = obj.optBoolean("disable_doh", true),
                forceSafeSearch = obj.optBoolean("force_safe_search", false),
                suspendOtherBrowsers = obj.optBoolean("suspend_other_browsers", false)
            )
        }
    }

    fun getSavedConfig(): WebFilterConfig {
        val raw = prefs.getString(KEY_CONFIG, null) ?: return WebFilterConfig()
        return try {
            fromJson(JSONObject(raw))
        } catch (_: Exception) {
            WebFilterConfig()
        }
    }

    fun saveConfig(config: WebFilterConfig) {
        val json = JSONObject().apply {
            put("mode", config.mode)
            put("domains", JSONArray(normalizeDomains(config.domains)))
            put("disable_incognito", config.disableIncognito)
            put("disable_doh", config.disableDoh)
            put("force_safe_search", config.forceSafeSearch)
            put("suspend_other_browsers", config.suspendOtherBrowsers)
        }
        prefs.edit().putString(KEY_CONFIG, json.toString()).apply()
    }

    fun isChromeAvailable(): Boolean {
        return try {
            val ai = ctx.packageManager.getApplicationInfo(CHROME_PACKAGE, 0)
            ai.enabled
        } catch (_: PackageManager.NameNotFoundException) {
            false
        } catch (_: Exception) {
            false
        }
    }

    fun applyConfig(config: WebFilterConfig, policy: PolicyManager): List<String> {
        saveConfig(config)
        if (!policy.isOwner()) return emptyList()

        val dpm = ctx.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
        val admin = ComponentName(ctx, AdminReceiver::class.java)
        val payload = buildChromePolicyPayload(config)

        val bundle = Bundle()
        if (config.mode != WebFilterConfig.MODE_OFF) {
            if (payload.urlBlocklist.isNotEmpty()) {
                bundle.putStringArray("URLBlocklist", payload.urlBlocklist.toTypedArray())
            }
            if (payload.urlAllowlist.isNotEmpty()) {
                bundle.putStringArray("URLAllowlist", payload.urlAllowlist.toTypedArray())
            }
            payload.incognitoModeAvailability?.let { bundle.putInt("IncognitoModeAvailability", it) }
            payload.dnsOverHttpsMode?.let { bundle.putString("DnsOverHttpsMode", it) }
            payload.forceGoogleSafeSearch?.let { bundle.putBoolean("ForceGoogleSafeSearch", it) }
        }

        try {
            dpm.setApplicationRestrictions(admin, CHROME_PACKAGE, bundle)
        } catch (e: Exception) {
            Log.w(tag, "Gagal menerapkan kebijakan Chrome: ${e.message}")
        }

        return reconcileOtherBrowsers(config, policy)
    }

    private fun reconcileOtherBrowsers(config: WebFilterConfig, policy: PolicyManager): List<String> {
        val prevSuspended = prefs.getStringSet(KEY_SUSPENDED_BROWSERS, emptySet()) ?: emptySet()
        val shouldSuspend = config.mode != WebFilterConfig.MODE_OFF && config.suspendOtherBrowsers
        val nowSuspended = mutableSetOf<String>()

        if (shouldSuspend) {
            for (pkg in OTHER_BROWSER_PACKAGES) {
                if (isPackageInstalled(pkg) && policy.setAppLocked(pkg, true)) {
                    nowSuspended.add(pkg)
                }
            }
        }

        for (oldPkg in prevSuspended) {
            if (!nowSuspended.contains(oldPkg)) {
                policy.setAppLocked(oldPkg, false)
            }
        }

        prefs.edit().putStringSet(KEY_SUSPENDED_BROWSERS, nowSuspended).apply()
        return nowSuspended.toList().sorted()
    }

    private fun isPackageInstalled(pkg: String): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ctx.packageManager.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                ctx.packageManager.getPackageInfo(pkg, 0)
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    fun currentAppliedSummary(): JSONObject {
        val cfg = getSavedConfig()
        val suspended = (prefs.getStringSet(KEY_SUSPENDED_BROWSERS, emptySet()) ?: emptySet()).toList().sorted()
        return JSONObject().apply {
            put("mode", cfg.mode)
            put("domains", JSONArray(cfg.domains))
            put("chrome_installed", isChromeAvailable())
            put("other_browsers_suspended", JSONArray(suspended))
        }
    }
}
