package id.parentguard

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat

/**
 * Layar setup & ubah PIN 4 langkah:
 * Langkah 1-2: PIN asli (7 digit), Langkah 3-4: PIN umpan (6 digit).
 */
class PinSetupActivity : AppCompatActivity() {

    private lateinit var pinAuthManager: PinAuthManager
    private lateinit var inputController: PinInputController

    private lateinit var dotsContainer: LinearLayout
    private lateinit var tvTitle: TextView
    private lateinit var tvSubtitle: TextView
    private lateinit var tvTip: TextView
    private lateinit var tvError: TextView
    private lateinit var stepSegments: List<View>

    private var currentStep = 1
    private var isChangeMode = false
    private var realPinDraft = ""
    private var confirmRealDraft = ""
    private var decoyPinDraft = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AuthSession.applyRecentsAndScreenshotProtection(this)
        AuthSession.registerScreenOffReceiver(this)
        setContentView(R.layout.activity_pin_setup)
        UiHelper.applyEdgeToEdgeAndInsets(this)

        pinAuthManager = PinAuthManager(this)
        isChangeMode = intent.getBooleanExtra(EXTRA_CHANGE_MODE, false)

        if (isChangeMode && !AuthSession.enforceOrRedirect(this, expectDecoy = false)) {
            return
        }

        dotsContainer = findViewById(R.id.pinDotsContainer)
        tvTitle = findViewById(R.id.tvSetupTitle)
        tvSubtitle = findViewById(R.id.tvSetupSubtitle)
        tvTip = findViewById(R.id.tvSetupTip)
        tvError = findViewById(R.id.tvSetupError)
        stepSegments = listOf(
            findViewById(R.id.stepSeg1),
            findViewById(R.id.stepSeg2),
            findViewById(R.id.stepSeg3),
            findViewById(R.id.stepSeg4)
        )

        findViewById<ImageButton>(R.id.btnBack).setOnClickListener {
            if (currentStep > 1) {
                currentStep -= 1
                applyStepUi()
            } else {
                if (isChangeMode) {
                    AuthSession.beginInternalNavigation()
                }
                finish()
            }
        }

        PinKeypadBinder.bind(
            activity = this,
            onDigit = { digit ->
                if (inputController.appendDigit(digit)) {
                    tvError.visibility = View.GONE
                    renderDots()
                }
            },
            onBackspace = {
                if (inputController.backspace()) {
                    tvError.visibility = View.GONE
                    renderDots()
                }
            },
            onSubmit = {
                handleStepSubmit()
            }
        )

        applyStepUi()
    }

    private fun applyStepUi() {
        val targetLen = if (currentStep <= 2) 7 else 6
        inputController = PinInputController(maxDigits = targetLen, visibleDots = targetLen)

        val activeColor = ContextCompat.getColor(this, R.color.pg_accent)
        val inactiveColor = ContextCompat.getColor(this, R.color.pg_dot)
        stepSegments.forEachIndexed { index, view ->
            view.setBackgroundColor(if (index < currentStep) activeColor else inactiveColor)
        }

        when (currentStep) {
            1 -> {
                tvTitle.setText(R.string.pin_setup_title_step1)
                tvSubtitle.setText(R.string.pin_setup_subtitle_step1)
                tvTip.setText(R.string.pin_setup_tip_step1)
            }
            2 -> {
                tvTitle.setText(R.string.pin_setup_title_step2)
                tvSubtitle.setText(R.string.pin_setup_subtitle_step2)
                tvTip.setText(R.string.pin_setup_tip_step2)
            }
            3 -> {
                tvTitle.setText(R.string.pin_setup_title_step3)
                tvSubtitle.setText(R.string.pin_setup_subtitle_step3)
                tvTip.setText(R.string.pin_setup_tip_step3)
            }
            else -> {
                tvTitle.setText(R.string.pin_setup_title_step4)
                tvSubtitle.setText(R.string.pin_setup_subtitle_step4)
                tvTip.setText(R.string.pin_setup_tip_step4)
            }
        }
        tvError.visibility = View.GONE
        renderDots()
    }

    private fun handleStepSubmit() {
        val pin = inputController.currentPin
        when (currentStep) {
            1 -> {
                if (pin.length != 7) {
                    showError(getString(R.string.pin_setup_err_length_7))
                    return
                }
                realPinDraft = pin
                currentStep = 2
                applyStepUi()
            }
            2 -> {
                if (pin.length != 7) {
                    showError(getString(R.string.pin_setup_err_length_7))
                    return
                }
                if (pin != realPinDraft) {
                    showError(getString(R.string.pin_setup_err_mismatch_real))
                    inputController.clear()
                    renderDots()
                    return
                }
                confirmRealDraft = pin
                currentStep = 3
                applyStepUi()
            }
            3 -> {
                if (pin.length != 6) {
                    showError(getString(R.string.pin_setup_err_length_6))
                    return
                }
                if (pin == realPinDraft) {
                    showError(getString(R.string.pin_setup_err_same_as_real))
                    inputController.clear()
                    renderDots()
                    return
                }
                decoyPinDraft = pin
                currentStep = 4
                applyStepUi()
            }
            4 -> {
                if (pin.length != 6) {
                    showError(getString(R.string.pin_setup_err_length_6))
                    return
                }
                if (pin != decoyPinDraft) {
                    showError(getString(R.string.pin_setup_err_mismatch_decoy))
                    inputController.clear()
                    renderDots()
                    return
                }
                savePins(pin)
            }
        }
    }

    private fun savePins(confirmDecoy: String) {
        val result = if (isChangeMode) {
            pinAuthManager.changePins(realPinDraft, confirmRealDraft, decoyPinDraft, confirmDecoy)
        } else {
            pinAuthManager.setupPins(realPinDraft, confirmRealDraft, decoyPinDraft, confirmDecoy)
        }
        when (result) {
            is PinSetupResult.Success -> {
                val msg = if (isChangeMode) R.string.pin_change_success else R.string.pin_setup_success
                Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
                if (!isChangeMode) {
                    startActivity(Intent(this, PinAuthActivity::class.java))
                } else {
                    AuthSession.beginInternalNavigation()
                }
                finish()
            }
            is PinSetupResult.Error -> {
                showError(result.message)
            }
        }
    }

    override fun onStart() {
        super.onStart()
        if (isChangeMode) {
            AuthSession.enforceOrRedirect(this, expectDecoy = false)
        }
    }

    override fun onResume() {
        super.onResume()
        if (isChangeMode) {
            AuthSession.enforceOrRedirect(this, expectDecoy = false)
        }
    }

    override fun onUserInteraction() {
        super.onUserInteraction()
        if (isChangeMode) {
            AuthSession.touch()
        }
    }

    override fun onStop() {
        super.onStop()
        if (isChangeMode) {
            AuthSession.onSensitiveActivityStop(this)
        }
    }

    private fun showError(message: String) {
        tvError.text = message
        tvError.visibility = View.VISIBLE
    }

    private fun renderDots() {
        PinKeypadBinder.renderDots(
            container = dotsContainer,
            totalDots = inputController.visibleDots,
            filledDots = inputController.filledDotCount
        )
    }

    companion object {
        private const val EXTRA_CHANGE_MODE = "extra_change_mode"

        fun createIntent(context: Context, changeMode: Boolean): Intent {
            return Intent(context, PinSetupActivity::class.java).apply {
                putExtra(EXTRA_CHANGE_MODE, changeMode)
            }
        }
    }
}
