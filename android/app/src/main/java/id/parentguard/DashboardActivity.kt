package id.parentguard

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.android.material.button.MaterialButton

/**
 * Tampilan dashboard terpadu (dipakai bersama oleh Dashboard Asli dan Dashboard Palsu/Decoy).
 * Kode UI sama 100% sehingga anak tidak bisa membedakannya.
 */
class DashboardActivity : AppCompatActivity() {

    private lateinit var controller: PolicyController
    private lateinit var tvDashboardSubtitle: TextView
    private lateinit var tvProtectionStatus: TextView
    private lateinit var tvProtectionDesc: TextView
    private lateinit var tvLockedCount: TextView
    private lateinit var tvDnsStatus: TextView
    private lateinit var tvHeroFailedPin: TextView
    private lateinit var tvLockedChip: TextView
    private lateinit var emptyLockedApps: LinearLayout
    private lateinit var containerLockedApps: LinearLayout
    private lateinit var etPackageName: EditText
    private lateinit var tvFailedPinCount: TextView
    private lateinit var btnResetFailedAttempts: Button
    private lateinit var tvPairingStatus: TextView
    private lateinit var tvLastSync: TextView
    private lateinit var etServerUrl: EditText
    private lateinit var etPairingToken: EditText
    private lateinit var btnScanQr: Button
    private lateinit var btnConfigurePairing: Button
    private lateinit var btnTestConnection: Button
    private lateinit var tvConnectionTestResult: TextView
    private lateinit var btnTestAlert: Button
    private lateinit var btnThemeSystem: TextView
    private lateinit var btnThemeLight: TextView
    private lateinit var btnThemeDark: TextView
    private lateinit var btnToggleUsbDebugging: Button
    private lateinit var btnToggleAccountsLock: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AuthSession.applyRecentsAndScreenshotProtection(this)
        AuthSession.registerScreenOffReceiver(this)
        setContentView(R.layout.activity_dashboard)
        UiHelper.applyEdgeToEdgeAndInsets(this)

        val isDecoy = intent.getBooleanExtra(EXTRA_IS_DECOY, false)
        controller = if (isDecoy) {
            DecoyPolicyController(this)
        } else {
            RealPolicyController(this)
        }

        if (!AuthSession.enforceOrRedirect(this, expectDecoy = isDecoy)) {
            return
        }

        initViews()
        refreshUi()
    }

    override fun onStart() {
        super.onStart()
        val isDecoy = intent.getBooleanExtra(EXTRA_IS_DECOY, false)
        AuthSession.enforceOrRedirect(this, expectDecoy = isDecoy)
    }

    override fun onResume() {
        super.onResume()
        val isDecoy = intent.getBooleanExtra(EXTRA_IS_DECOY, false)
        if (!AuthSession.enforceOrRedirect(this, expectDecoy = isDecoy)) {
            return
        }
        AuthSession.clearSuppression()
        refreshUi()
    }

    override fun onUserInteraction() {
        super.onUserInteraction()
        AuthSession.touch()
    }

    override fun onStop() {
        super.onStop()
        AuthSession.onSensitiveActivityStop(this)
    }

    private fun initViews() {
        tvDashboardSubtitle = findViewById(R.id.tvDashboardSubtitle)
        tvProtectionStatus = findViewById(R.id.tvProtectionStatus)
        tvProtectionDesc = findViewById(R.id.tvProtectionDesc)
        tvLockedCount = findViewById(R.id.tvLockedCount)
        tvDnsStatus = findViewById(R.id.tvDnsStatus)
        tvHeroFailedPin = findViewById(R.id.tvHeroFailedPin)
        tvLockedChip = findViewById(R.id.tvLockedChip)
        emptyLockedApps = findViewById(R.id.emptyLockedApps)
        containerLockedApps = findViewById(R.id.containerLockedApps)
        etPackageName = findViewById(R.id.etPackageName)
        tvFailedPinCount = findViewById(R.id.tvFailedPinCount)
        btnResetFailedAttempts = findViewById(R.id.btnResetFailedAttempts)
        tvPairingStatus = findViewById(R.id.tvPairingStatus)
        tvLastSync = findViewById(R.id.tvLastSync)
        etServerUrl = findViewById(R.id.etServerUrl)
        etPairingToken = findViewById(R.id.etPairingToken)
        btnScanQr = findViewById(R.id.btnScanQr)
        btnConfigurePairing = findViewById(R.id.btnConfigurePairing)
        btnTestConnection = findViewById(R.id.btnTestConnection)
        tvConnectionTestResult = findViewById(R.id.tvConnectionTestResult)
        btnTestAlert = findViewById(R.id.btnTestAlert)
        btnThemeSystem = findViewById(R.id.btnThemeSystem)
        btnThemeLight = findViewById(R.id.btnThemeLight)
        btnThemeDark = findViewById(R.id.btnThemeDark)
        btnToggleUsbDebugging = findViewById(R.id.btnToggleUsbDebugging)
        btnToggleAccountsLock = findViewById(R.id.btnToggleAccountsLock)

        etServerUrl.setText(if (controller.isDecoy) "" else controller.getServerUrl())
        etPairingToken.setText("")
        findViewById<View>(R.id.cardCloud).visibility = if (controller.isDecoy) View.GONE else View.VISIBLE

        findViewById<ImageButton>(R.id.btnLogout).setOnClickListener {
            AuthSession.revoke("logout")
            finishAndRemoveTask()
        }

        findViewById<Button>(R.id.btnLockNow).setOnClickListener {
            controller.lockDeviceNow()
            Toast.makeText(this, R.string.dashboard_toast_locked_now, Toast.LENGTH_SHORT).show()
        }

        findViewById<Button>(R.id.btnApplyBaseline).setOnClickListener {
            controller.applyBaseline()
            Toast.makeText(this, R.string.dashboard_toast_reapplied, Toast.LENGTH_SHORT).show()
            refreshUi()
        }

        btnToggleUsbDebugging.setOnClickListener {
            val currentlyLocked = controller.isUsbDebuggingLocked()
            val targetLocked = !currentlyLocked
            controller.setUsbDebuggingLocked(targetLocked)
            val msg = if (targetLocked) R.string.dashboard_toast_usb_locked else R.string.dashboard_toast_usb_unlocked
            Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
            refreshUi()
        }

        btnToggleAccountsLock.setOnClickListener {
            val currentlyLocked = controller.isAccountsLocked()
            val targetLocked = !currentlyLocked
            controller.setAccountsLocked(targetLocked)
            val msg = if (targetLocked) R.string.dashboard_toast_accounts_locked else R.string.dashboard_toast_accounts_unlocked
            Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
            refreshUi()
        }

        findViewById<Button>(R.id.btnPickApps).setOnClickListener {
            AuthSession.beginInternalNavigation()
            startActivity(AppPickerActivity.createIntent(this, controller.isDecoy))
        }

        findViewById<Button>(R.id.btnAddLock).setOnClickListener {
            val rawInput = etPackageName.text.toString().trim()
            if (rawInput.isNotEmpty()) {
                val pkg = resolvePackageInput(rawInput)
                if (pkg == null) {
                    Toast.makeText(this, getString(R.string.dashboard_toast_pkg_fail, rawInput), Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                val label = getAppLabel(pkg)
                val doLock = {
                    val ok = controller.setAppLocked(pkg, true)
                    if (ok) {
                        if (!controller.isDecoy) {
                            SyncStateManager.syncLocalChangeAsync(applicationContext)
                        }
                        etPackageName.text.clear()
                        Toast.makeText(this, getString(R.string.dashboard_toast_pkg_locked, label), Toast.LENGTH_SHORT).show()
                        refreshUi()
                    } else {
                        Toast.makeText(this, getString(R.string.dashboard_toast_pkg_fail, label), Toast.LENGTH_SHORT).show()
                    }
                }
                val activeLimit = controller.getActiveTimeLimitMinutes(pkg)
                if (activeLimit != null) {
                    androidx.appcompat.app.AlertDialog.Builder(this)
                        .setTitle("Konfirmasi Blokir Aplikasi")
                        .setMessage("$label punya batas waktu $activeLimit mnt/hari. Memblokir akan menonaktifkan batas sementara dan memulihkannya saat blokir dibuka. Lanjutkan?")
                        .setNegativeButton("Batal", null)
                        .setPositiveButton("Ya, Blokir") { _, _ -> doLock() }
                        .show()
                } else {
                    doLock()
                }
            } else {
                Toast.makeText(this, R.string.dashboard_toast_pkg_empty, Toast.LENGTH_SHORT).show()
            }
        }

        btnResetFailedAttempts.setOnClickListener {
            controller.resetFailedPinAttempts()
            Toast.makeText(this, R.string.dashboard_toast_pin_reset, Toast.LENGTH_SHORT).show()
            refreshUi()
        }

        findViewById<View>(R.id.rowChangePin).setOnClickListener {
            if (controller.isDecoy) {
                Toast.makeText(this, R.string.pin_change_decoy_notice, Toast.LENGTH_SHORT).show()
            } else {
                AuthSession.beginInternalNavigation()
                startActivity(PinSetupActivity.createIntent(this, changeMode = true))
            }
        }

        btnScanQr.setOnClickListener {
            if (!controller.isDecoy) {
                AuthSession.beginInternalNavigation()
                startActivity(Intent(this, QrScanActivity::class.java))
            }
        }

        btnConfigurePairing.setOnClickListener {
            savePairingToken()
        }

        btnTestConnection.setOnClickListener {
            runConnectionTest()
        }

        btnTestAlert.setOnClickListener {
            sendTestAlert()
        }

        btnThemeSystem.setOnClickListener { applyThemeSelection(UiHelper.THEME_SYSTEM) }
        btnThemeLight.setOnClickListener { applyThemeSelection(UiHelper.THEME_LIGHT) }
        btnThemeDark.setOnClickListener { applyThemeSelection(UiHelper.THEME_DARK) }
    }

    private fun applyThemeSelection(mode: String) {
        AuthSession.beginInternalNavigation()
        UiHelper.setThemeMode(this, mode)
        updateThemeButtons()
    }

    private fun updateThemeButtons() {
        val currentMode = UiHelper.getThemeMode(this)
        val buttons = listOf(
            btnThemeSystem to UiHelper.THEME_SYSTEM,
            btnThemeLight to UiHelper.THEME_LIGHT,
            btnThemeDark to UiHelper.THEME_DARK
        )
        for ((btn, mode) in buttons) {
            val selected = (currentMode == mode)
            btn.setBackgroundResource(if (selected) R.drawable.bg_pill_accent else R.drawable.bg_pill_muted)
            btn.setTextColor(
                ContextCompat.getColor(
                    this,
                    if (selected) R.color.pg_accent else R.color.pg_ink
                )
            )
        }
    }

    private fun savePairingToken() {
        val token = etPairingToken.text.toString().trim()
        if (token.isEmpty()) {
            Toast.makeText(this, R.string.dashboard_toast_token_empty, Toast.LENGTH_SHORT).show()
            return
        }
        val url = etServerUrl.text.toString().trim().ifEmpty { controller.getServerUrl() }
        Toast.makeText(this, R.string.dashboard_toast_connecting, Toast.LENGTH_SHORT).show()
        Thread {
            val ok = controller.savePairing(token, url)
            if (ok && !controller.isDecoy) {
                ApiClient.syncFcmToken(applicationContext)
                ApiClient.postInstalledApps(applicationContext)
                BatteryHelper.reportBatteryStatus(applicationContext)
                ApiClient.pollAndExecuteCommands(applicationContext)
                ReportWorker.runNow(applicationContext)
            }
            runOnUiThread {
                etServerUrl.setText(controller.getServerUrl())
                if (ok) {
                    etPairingToken.setText("")
                }
                val msg = if (ok) R.string.dashboard_toast_connected else R.string.dashboard_toast_connect_failed
                Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
                refreshUi()
            }
        }.start()
    }

    private fun runConnectionTest() {
        val customUrl = etServerUrl.text.toString().trim()
        tvConnectionTestResult.visibility = View.VISIBLE
        tvConnectionTestResult.setTextColor(ContextCompat.getColor(this, R.color.pg_muted))
        tvConnectionTestResult.setText(R.string.dashboard_cloud_testing_connection)
        Thread {
            val result = controller.testConnection(customUrl, null)
            if (result.ok && !controller.isDecoy) {
                if (customUrl.isNotBlank()) {
                    val normalized = ApiClient.normalizeBaseUrl(customUrl)
                    ApiClient.baseUrl = normalized
                    SecureStorage.setServerUrl(applicationContext, normalized)
                }
                ApiClient.syncFcmToken(applicationContext)
                ApiClient.postInstalledApps(applicationContext)
                BatteryHelper.reportBatteryStatus(applicationContext)
                ApiClient.pollAndExecuteCommands(applicationContext)
                ReportWorker.runNow(applicationContext)
            }
            runOnUiThread {
                val httpText = if (result.statusCode > 0) "HTTP ${result.statusCode}" else "Gagal jaringan"
                tvConnectionTestResult.text = "$httpText · ${result.latencyMs} ms · ${result.reason}"
                tvConnectionTestResult.setTextColor(
                    ContextCompat.getColor(
                        this,
                        if (result.ok) R.color.pg_accent else R.color.pg_danger
                    )
                )
                refreshUi()
            }
        }.start()
    }

    private fun sendTestAlert() {
        Toast.makeText(this, R.string.dashboard_toast_alert_sending, Toast.LENGTH_SHORT).show()
        Thread {
            val ok = controller.sendTestPinAlert()
            runOnUiThread {
                val msg = if (ok) R.string.dashboard_toast_alert_sent else R.string.dashboard_toast_alert_failed
                Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
            }
        }.start()
    }

    private fun refreshUi() {
        val onAccent = ContextCompat.getColor(this, R.color.pg_on_accent)
        val onAccentMuted = ContextCompat.getColor(this, R.color.pg_on_accent_muted)
        tvProtectionStatus.setTextColor(onAccent)
        tvProtectionDesc.setTextColor(onAccentMuted)
        tvLockedCount.setTextColor(onAccent)
        tvDnsStatus.setTextColor(onAccent)
        tvHeroFailedPin.setTextColor(onAccent)
        findViewById<TextView>(R.id.tvMetricLockedLabel)?.setTextColor(onAccentMuted)
        findViewById<TextView>(R.id.tvMetricDnsLabel)?.setTextColor(onAccentMuted)
        findViewById<TextView>(R.id.tvMetricFailedPinLabel)?.setTextColor(onAccentMuted)

        updateThemeButtons()
        val usbLocked = controller.isUsbDebuggingLocked()
        btnToggleUsbDebugging.setText(
            if (usbLocked) R.string.dashboard_btn_usb_unlock else R.string.dashboard_btn_usb_lock
        )

        val accountsLocked = controller.isAccountsLocked()
        btnToggleAccountsLock.setText(
            if (accountsLocked) R.string.dashboard_btn_accounts_unlock else R.string.dashboard_btn_accounts_lock
        )

        val versionSuffix = " · v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"
        val isOwner = controller.isDeviceOwner()
        if (isOwner) {
            tvDashboardSubtitle.text = getString(R.string.dashboard_subtitle_owner) + versionSuffix
            tvProtectionStatus.setText(R.string.dashboard_hero_title_active)
            tvProtectionDesc.setText(R.string.dashboard_hero_desc_active)
        } else {
            tvDashboardSubtitle.text = getString(R.string.dashboard_subtitle_pending) + versionSuffix
            tvProtectionStatus.setText(R.string.dashboard_hero_title_pending)
            tvProtectionDesc.setText(R.string.dashboard_hero_desc_pending)
        }

        val isPaired = controller.isPaired()
        tvLastSync.text = controller.getLastSyncText()
        if (isPaired) {
            tvPairingStatus.setText(R.string.dashboard_cloud_status_connected)
            tvPairingStatus.setBackgroundResource(R.drawable.bg_pill_accent)
            tvPairingStatus.setTextColor(ContextCompat.getColor(this, R.color.pg_accent))
            btnTestAlert.visibility = View.VISIBLE
        } else {
            tvPairingStatus.setText(R.string.dashboard_cloud_status_disconnected)
            tvPairingStatus.setBackgroundResource(R.drawable.bg_pill_danger)
            tvPairingStatus.setTextColor(ContextCompat.getColor(this, R.color.pg_danger))
            btnTestAlert.visibility = View.GONE
        }

        val lockedList = controller.getLockedPackages().toList().sorted()
        val lockedCountStr = lockedList.size.toString()
        tvLockedCount.text = lockedCountStr
        tvLockedChip.text = getString(R.string.dashboard_app_lock_count_chip, lockedList.size)

        val failedCountStr = controller.getFailedPinAttempts().toString()
        tvFailedPinCount.text = failedCountStr
        tvHeroFailedPin.text = failedCountStr

        val dnsHost = controller.getPrivateDnsHost()
        val dnsMode = controller.getPrivateDnsMode()
        val dnsLabel = if (!dnsHost.isNullOrBlank() && dnsMode == PolicyManager.DNS_MODE_SPECIFIED) {
            formatDnsProviderName(dnsHost)
        } else {
            getString(R.string.dashboard_dns_auto)
        }
        val webFilterSummary = controller.getWebFilterSummary()
        tvDnsStatus.text = if (webFilterSummary != null) "$dnsLabel · $webFilterSummary" else dnsLabel

        containerLockedApps.removeAllViews()
        if (lockedList.isEmpty()) {
            emptyLockedApps.visibility = View.VISIBLE
            containerLockedApps.visibility = View.GONE
        } else {
            emptyLockedApps.visibility = View.GONE
            containerLockedApps.visibility = View.VISIBLE
            lockedList.forEachIndexed { index, pkg ->
                containerLockedApps.addView(createLockedItemView(pkg, showDivider = index < lockedList.lastIndex))
            }
        }
    }

    private fun createLockedItemView(packageName: String, showDivider: Boolean): View {
        val density = resources.displayMetrics.density
        val wrapper = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, (10 * density).toInt(), 0, (10 * density).toInt())
        }

        val appLabel = getAppLabel(packageName)
        val tv = TextView(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.0f)
            text = appLabel
            setTextColor(ContextCompat.getColor(this@DashboardActivity, R.color.pg_ink))
            textSize = 14f
        }

        val btnUnlock = MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = getString(R.string.dashboard_btn_unlock_pkg)
            textSize = 13f
            isAllCaps = false
            minHeight = (40 * density).toInt()
            cornerRadius = (12 * density).toInt()
            setTextColor(ContextCompat.getColor(this@DashboardActivity, R.color.pg_ink))
            strokeColor = ContextCompat.getColorStateList(this@DashboardActivity, R.color.pg_line)
            setOnClickListener {
                controller.setAppLocked(packageName, false)
                if (!controller.isDecoy) {
                    SyncStateManager.syncLocalChangeAsync(applicationContext)
                }
                Toast.makeText(
                    this@DashboardActivity,
                    getString(R.string.dashboard_toast_pkg_unlocked, appLabel),
                    Toast.LENGTH_SHORT
                ).show()
                refreshUi()
            }
        }

        row.addView(tv)
        row.addView(btnUnlock)
        wrapper.addView(row)

        if (showDivider) {
            val divider = View(this).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    density.toInt().coerceAtLeast(1)
                )
                setBackgroundColor(ContextCompat.getColor(this@DashboardActivity, R.color.pg_line))
            }
            wrapper.addView(divider)
        }
        return wrapper
    }

    private fun getAppLabel(packageName: String): String {
        return try {
            val info = packageManager.getApplicationInfo(packageName, 0)
            packageManager.getApplicationLabel(info).toString().trim().ifEmpty { packageName }
        } catch (_: Exception) {
            packageName
        }
    }

    private fun resolvePackageInput(input: String): String? {
        val apps = ApiClient.getLauncherApps(this)
        val exactPkg = apps.firstOrNull { it.first.equals(input, ignoreCase = true) }?.first
        if (exactPkg != null) return exactPkg

        val exactName = apps.firstOrNull { it.second.equals(input, ignoreCase = true) }?.first
        if (exactName != null) return exactName

        val partialName = apps.firstOrNull { it.second.contains(input, ignoreCase = true) }?.first
        if (partialName != null) return partialName

        return if (input.contains('.') && !input.contains(' ')) input else null
    }

    private fun formatDnsProviderName(host: String): String {
        return when (host.trim().lowercase()) {
            PolicyManager.DNS_PRESET_CLOUDFLARE -> "Cloudflare"
            PolicyManager.DNS_PRESET_CLEANBROWSING -> "CleanBrowsing"
            PolicyManager.DNS_PRESET_ADGUARD -> "AdGuard"
            else -> host
        }
    }

    companion object {
        const val EXTRA_IS_DECOY = "extra_is_decoy"

        fun createIntent(context: Context, isDecoy: Boolean): Intent {
            return Intent(context, DashboardActivity::class.java).apply {
                putExtra(EXTRA_IS_DECOY, isDecoy)
            }
        }
    }
}
