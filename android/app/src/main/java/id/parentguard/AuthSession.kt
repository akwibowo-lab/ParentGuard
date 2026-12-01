package id.parentguard

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.SystemClock
import android.view.WindowManager
import java.lang.ref.WeakReference

/**
 * Sesi autentikasi PIN in-memory (singleton, TIDAK pernah disimpan ke SharedPreferences/disk).
 *
 * Sesi otomatis dicabut saat:
 * - Activity sensitif berhenti (onStop) tanpa perubahan konfigurasi/rotasi dan bukan transisi internal
 * - Layar mati (Intent.ACTION_SCREEN_OFF)
 * - Proses aplikasi mati
 * - Tidak ada interaksi selama 60 detik (IDLE_TIMEOUT_MS)
 */
object AuthSession {
    const val IDLE_TIMEOUT_MS = 60_000L
    const val MAX_SUPPRESS_SECONDS = 60
    private const val INTERNAL_NAV_WINDOW_MS = 2_000L

    enum class Mode {
        NONE,
        REAL,
        DECOY
    }

    @Volatile
    var clockElapsedRealtime: () -> Long = { SystemClock.elapsedRealtime() }

    @Volatile
    private var currentMode: Mode = Mode.NONE

    @Volatile
    private var lastInteractionElapsedMs: Long = 0L

    @Volatile
    private var suppressReason: String? = null

    @Volatile
    private var suppressUntilElapsedMs: Long = 0L

    @Volatile
    private var internalNavUntilElapsedMs: Long = 0L

    @Volatile
    var lastRevokeReason: String = "init"
        private set

    private val activeSensitiveActivities = mutableListOf<WeakReference<Activity>>()
    private var screenOffReceiverRegistered = false

    val screenOffReceiver: BroadcastReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_SCREEN_OFF) {
                onScreenOff()
            }
        }
    }

    @Synchronized
    fun registerScreenOffReceiver(context: Context) {
        if (screenOffReceiverRegistered) return
        try {
            val appCtx = context.applicationContext
            val filter = IntentFilter(Intent.ACTION_SCREEN_OFF)
            appCtx.registerReceiver(screenOffReceiver, filter)
            screenOffReceiverRegistered = true
        } catch (_: Exception) {
        }
    }

    @Synchronized
    fun start(isDecoy: Boolean) {
        currentMode = if (isDecoy) Mode.DECOY else Mode.REAL
        lastInteractionElapsedMs = clockElapsedRealtime()
        suppressReason = null
        suppressUntilElapsedMs = 0L
        internalNavUntilElapsedMs = 0L
    }

    @Synchronized
    fun touch() {
        if (currentMode != Mode.NONE && !isIdleExpired()) {
            lastInteractionElapsedMs = clockElapsedRealtime()
        }
    }

    @Synchronized
    fun isValid(expectDecoy: Boolean? = null): Boolean {
        if (currentMode == Mode.NONE) return false
        if (isIdleExpired()) {
            revoke("idle_timeout")
            return false
        }
        if (expectDecoy != null) {
            val actualDecoy = (currentMode == Mode.DECOY)
            if (actualDecoy != expectDecoy) return false
        }
        return true
    }

    @Synchronized
    fun isDecoySession(): Boolean = currentMode == Mode.DECOY

    @Synchronized
    fun getMode(): Mode = currentMode

    private fun isIdleExpired(): Boolean {
        val elapsed = clockElapsedRealtime() - lastInteractionElapsedMs
        return elapsed > IDLE_TIMEOUT_MS
    }

    /**
     * Menahan pencabutan sesi sementara untuk alur internal yang meninggalkan app sebentar
     * (mis. dialog izin kamera untuk QR, pemilih file), maksimal 60 detik.
     */
    @Synchronized
    fun suppressLock(reason: String, maxSeconds: Int = MAX_SUPPRESS_SECONDS) {
        require(reason.isNotBlank()) { "Alasan suppressLock tidak boleh kosong" }
        if (currentMode == Mode.NONE) return
        val clampedSeconds = maxSeconds.coerceIn(1, MAX_SUPPRESS_SECONDS)
        suppressReason = reason
        suppressUntilElapsedMs = clockElapsedRealtime() + clampedSeconds * 1000L
    }

    @Synchronized
    fun isLockSuppressed(): Boolean {
        val reason = suppressReason ?: return false
        if (reason.isBlank()) return false
        return if (clockElapsedRealtime() <= suppressUntilElapsedMs) {
            true
        } else {
            suppressReason = null
            suppressUntilElapsedMs = 0L
            false
        }
    }

    @Synchronized
    fun clearSuppression() {
        suppressReason = null
        suppressUntilElapsedMs = 0L
    }

    @Synchronized
    fun beginInternalNavigation() {
        if (currentMode != Mode.NONE) {
            internalNavUntilElapsedMs = clockElapsedRealtime() + INTERNAL_NAV_WINDOW_MS
        }
    }

    @Synchronized
    private fun consumeInternalNavigationIfActive(): Boolean {
        val active = clockElapsedRealtime() <= internalNavUntilElapsedMs
        internalNavUntilElapsedMs = 0L
        return active
    }

    @Synchronized
    fun revoke(reason: String = "manual") {
        lastRevokeReason = reason
        currentMode = Mode.NONE
        lastInteractionElapsedMs = 0L
        suppressReason = null
        suppressUntilElapsedMs = 0L
        internalNavUntilElapsedMs = 0L
    }

    @Synchronized
    fun onScreenOff() {
        revoke("screen_off")
        val iter = activeSensitiveActivities.iterator()
        while (iter.hasNext()) {
            val act = iter.next().get()
            if (act != null && !act.isFinishing) {
                act.finishAndRemoveTask()
            }
            iter.remove()
        }
    }

    fun applyRecentsAndScreenshotProtection(activity: Activity) {
        activity.window?.setFlags(
            WindowManager.LayoutParams.FLAG_SECURE,
            WindowManager.LayoutParams.FLAG_SECURE
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            activity.setRecentsScreenshotEnabled(false)
        }
    }

    @Synchronized
    fun enforceOrRedirect(activity: Activity, expectDecoy: Boolean? = null): Boolean {
        trackActivity(activity)
        if (!isValid(expectDecoy)) {
            val intent = Intent(activity, PinAuthActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
            activity.startActivity(intent)
            activity.finishAndRemoveTask()
            return false
        }
        touch()
        return true
    }

    @Synchronized
    fun onSensitiveActivityStop(activity: Activity) {
        if (activity.isChangingConfigurations) {
            return
        }
        if (consumeInternalNavigationIfActive()) {
            return
        }
        if (isLockSuppressed()) {
            return
        }
        revoke("onStop")
        if (!activity.isFinishing) {
            activity.finishAndRemoveTask()
        }
    }

    @Synchronized
    private fun trackActivity(activity: Activity) {
        activeSensitiveActivities.removeAll { it.get() == null || it.get() === activity }
        activeSensitiveActivities.add(WeakReference(activity))
    }
}
