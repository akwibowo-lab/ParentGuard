package id.parentguard

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat

/**
 * Layar penuh autentikasi PIN orang tua.
 * Menampilkan maksimal 6 titik meski PIN asli 7 digit, dan memblokir input saat lockout.
 */
class PinAuthActivity : AppCompatActivity() {

    private lateinit var pinAuthManager: PinAuthManager
    private lateinit var inputController: PinInputController

    private lateinit var dotsContainer: LinearLayout
    private lateinit var lockTile: FrameLayout
    private lateinit var ivLockIcon: ImageView
    private lateinit var tvPinTitle: TextView
    private lateinit var tvPinSubtitle: TextView
    private lateinit var tvPinNote: TextView
    private lateinit var tvPinError: TextView
    private lateinit var cardLockout: LinearLayout
    private lateinit var tvLockoutCountdown: TextView

    private val handler = Handler(Looper.getMainLooper())
    private val lockoutTicker = object : Runnable {
        override fun run() {
            val remaining = pinAuthManager.getRemainingLockoutSeconds()
            if (remaining > 0) {
                val minutes = remaining / 60
                val seconds = remaining % 60
                tvLockoutCountdown.text = getString(R.string.pin_locked_countdown_format, minutes, seconds)
                handler.postDelayed(this, 1000L)
            } else {
                applyLockoutState(0L)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setFlags(
            WindowManager.LayoutParams.FLAG_SECURE,
            WindowManager.LayoutParams.FLAG_SECURE
        )
        setContentView(R.layout.activity_pin_auth)
        UiHelper.applyEdgeToEdgeAndInsets(this)

        pinAuthManager = PinAuthManager(this)
        inputController = PinInputController(maxDigits = 7, visibleDots = 6)

        dotsContainer = findViewById(R.id.pinDotsContainer)
        lockTile = findViewById(R.id.lockTile)
        ivLockIcon = findViewById(R.id.ivLockIcon)
        tvPinTitle = findViewById(R.id.tvPinTitle)
        tvPinSubtitle = findViewById(R.id.tvPinSubtitle)
        tvPinNote = findViewById(R.id.tvPinNote)
        tvPinError = findViewById(R.id.tvPinError)
        cardLockout = findViewById(R.id.cardLockout)
        tvLockoutCountdown = findViewById(R.id.tvLockoutCountdown)

        findViewById<ImageButton>(R.id.btnBack).setOnClickListener {
            finish()
        }

        PinKeypadBinder.bind(
            activity = this,
            onDigit = { digit ->
                if (inputController.appendDigit(digit)) {
                    tvPinError.visibility = View.GONE
                    renderDots()
                }
            },
            onBackspace = {
                if (inputController.backspace()) {
                    tvPinError.visibility = View.GONE
                    renderDots()
                }
            },
            onSubmit = {
                submitPin()
            }
        )
    }

    override fun onResume() {
        super.onResume()
        val remaining = pinAuthManager.getRemainingLockoutSeconds()
        applyLockoutState(remaining)
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(lockoutTicker)
    }

    private fun submitPin() {
        if (inputController.isLockedOut) return
        val entered = inputController.currentPin
        if (entered.isEmpty()) {
            tvPinError.text = getString(R.string.pin_login_empty)
            tvPinError.visibility = View.VISIBLE
            return
        }

        when (pinAuthManager.authenticate(entered)) {
            PinAuthResult.REAL -> {
                AuthSession.start(isDecoy = false)
                if (intent.getBooleanExtra(SchoolTimeActivity.EXTRA_RETURN_RESULT, false)) {
                    setResult(RESULT_OK)
                    finish()
                    return
                }
                AuthSession.beginInternalNavigation()
                startActivity(DashboardActivity.createIntent(this, isDecoy = false))
                finish()
            }
            PinAuthResult.DECOY -> {
                AuthSession.start(isDecoy = true)
                AuthSession.beginInternalNavigation()
                startActivity(DashboardActivity.createIntent(this, isDecoy = true))
                finish()
            }
            PinAuthResult.LOCKED_OUT -> {
                inputController.clear()
                applyLockoutState(pinAuthManager.getRemainingLockoutSeconds())
            }
            PinAuthResult.INVALID -> {
                inputController.clear()
                renderDots()
                val remaining = pinAuthManager.getRemainingLockoutSeconds()
                if (remaining > 0) {
                    applyLockoutState(remaining)
                } else {
                    tvPinError.text = getString(R.string.pin_login_invalid)
                    tvPinError.visibility = View.VISIBLE
                }
            }
        }
    }

    private fun applyLockoutState(remainingSeconds: Long) {
        handler.removeCallbacks(lockoutTicker)
        val locked = remainingSeconds > 0
        inputController.setLockedOut(locked)
        PinKeypadBinder.setKeypadEnabled(this, !locked)
        renderDots()

        if (locked) {
            lockTile.setBackgroundResource(R.drawable.bg_tile_icon_danger)
            ivLockIcon.setColorFilter(ContextCompat.getColor(this, R.color.pg_danger))
            tvPinTitle.text = getString(R.string.pin_locked_title)
            tvPinSubtitle.text = getString(R.string.pin_locked_subtitle)
            tvPinNote.visibility = View.GONE
            tvPinError.visibility = View.GONE
            cardLockout.visibility = View.VISIBLE

            val minutes = remainingSeconds / 60
            val seconds = remainingSeconds % 60
            tvLockoutCountdown.text = getString(R.string.pin_locked_countdown_format, minutes, seconds)
            handler.postDelayed(lockoutTicker, 1000L)
        } else {
            lockTile.setBackgroundResource(R.drawable.bg_tile_icon)
            ivLockIcon.setColorFilter(ContextCompat.getColor(this, R.color.pg_accent))
            tvPinTitle.text = getString(R.string.pin_login_title)
            tvPinSubtitle.text = getString(R.string.pin_login_subtitle)
            tvPinNote.visibility = View.VISIBLE
            cardLockout.visibility = View.GONE
        }
    }

    private fun renderDots() {
        PinKeypadBinder.renderDots(
            container = dotsContainer,
            totalDots = inputController.visibleDots,
            filledDots = inputController.filledDotCount
        )
    }
}
