package id.parentguard

import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.android.material.button.MaterialButton

/**
 * Layar status yang transparan untuk anak: app ini terlihat dan menjelaskan
 * bahwa HP dikelola orang tua.
 * Tombol Pengaturan Orang Tua membuka layar penuh PIN (login atau setup awal).
 */
class MainActivity : AppCompatActivity() {

    private lateinit var tvStatus: TextView
    private lateinit var tvHomeTitle: TextView
    private lateinit var tvStatusPill: TextView
    private lateinit var pillStatus: LinearLayout
    private lateinit var dotStatus: View
    private lateinit var tvProtectionValue: TextView
    private lateinit var tvLockedCountValue: TextView
    private lateinit var cardTimeLimitExtensions: LinearLayout
    private lateinit var containerTimeLimitExtensions: LinearLayout

    private lateinit var pinAuthManager: PinAuthManager
    private lateinit var policy: PolicyManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // FLAG_SECURE untuk memblokir screenshot dan menyamarkan Recent Apps
        window.setFlags(
            WindowManager.LayoutParams.FLAG_SECURE,
            WindowManager.LayoutParams.FLAG_SECURE
        )
        setContentView(R.layout.activity_main)
        UiHelper.applyEdgeToEdgeAndInsets(this)

        policy = PolicyManager(this)
        pinAuthManager = PinAuthManager(this)
        if (policy.isAnyDeviceLocked()) {
            DeviceLockActivity.launch(this)
        }

        tvStatus = findViewById(R.id.tvStatus)
        tvHomeTitle = findViewById(R.id.tvHomeTitle)
        tvStatusPill = findViewById(R.id.tvStatusPill)
        pillStatus = findViewById(R.id.pillStatus)
        dotStatus = findViewById(R.id.dotStatus)
        tvProtectionValue = findViewById(R.id.tvProtectionValue)
        tvLockedCountValue = findViewById(R.id.tvLockedCountValue)
        cardTimeLimitExtensions = findViewById(R.id.cardTimeLimitExtensions)
        containerTimeLimitExtensions = findViewById(R.id.containerTimeLimitExtensions)

        findViewById<Button>(R.id.btnChatParent).setOnClickListener {
            startActivity(Intent(this, ChatActivity::class.java))
        }

        findViewById<Button>(R.id.btnParentSettings).setOnClickListener {
            if (pinAuthManager.isPinConfigured()) {
                startActivity(Intent(this, PinAuthActivity::class.java))
            } else {
                startActivity(PinSetupActivity.createIntent(this, changeMode = false))
            }
        }

        updateStatus()

        if (policy.isOwner()) {
            policy.applyBaseline()
            ReportWorker.schedule(this)
            TimeLimitWorker.schedule(this)
            TimeLimitWorker.runNow(this)
        }
    }

    override fun onResume() {
        super.onResume()
        updateStatus()
    }

    private fun updateStatus() {
        val isOwner = policy.isOwner()
        val lockedCount = policy.savedLocked().size

        tvLockedCountValue.text = lockedCount.toString()

        if (isOwner) {
            pillStatus.setBackgroundResource(R.drawable.bg_pill_accent)
            dotStatus.visibility = View.VISIBLE
            tvStatusPill.setText(R.string.home_pill_active)
            tvStatusPill.setTextColor(ContextCompat.getColor(this, R.color.pg_accent))
            tvHomeTitle.setText(R.string.home_title_active)
            tvStatus.setText(R.string.home_subtitle_active)
            tvProtectionValue.setText(R.string.home_status_active)
            tvProtectionValue.setTextColor(ContextCompat.getColor(this, R.color.pg_accent))
        } else {
            pillStatus.setBackgroundResource(R.drawable.bg_pill_muted)
            dotStatus.visibility = View.GONE
            tvStatusPill.setText(R.string.home_pill_inactive)
            tvStatusPill.setTextColor(ContextCompat.getColor(this, R.color.pg_muted))
            tvHomeTitle.setText(R.string.home_title_inactive)
            tvStatus.setText(R.string.home_subtitle_inactive)
            tvProtectionValue.setText(R.string.home_status_inactive)
            tvProtectionValue.setTextColor(ContextCompat.getColor(this, R.color.pg_muted))
        }

        renderTimeLimitExtensions()
    }

    private fun renderTimeLimitExtensions() {
        val limitedPkgs = TimeLimitManager(this).getTimeLimitLocked().sorted()
        containerTimeLimitExtensions.removeAllViews()
        if (limitedPkgs.isEmpty()) {
            cardTimeLimitExtensions.visibility = View.GONE
            return
        }

        cardTimeLimitExtensions.visibility = View.VISIBLE
        val density = resources.displayMetrics.density
        val pm = packageManager

        for (pkg in limitedPkgs) {
            val appName = try {
                pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
            } catch (_: Exception) {
                pkg
            }

            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, (6 * density).toInt(), 0, (6 * density).toInt())
            }

            val label = TextView(this).apply {
                text = appName
                textSize = 14f
                setTextColor(ContextCompat.getColor(this@MainActivity, R.color.pg_ink))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }

            val btnRequest = MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
                text = "Minta +15 mnt"
                textSize = 12f
                isAllCaps = false
                minHeight = (44 * density).toInt()
                setOnClickListener {
                    isEnabled = false
                    text = "Mengirim..."
                    Thread {
                        val ok = ApiClient.requestTimeExtension(applicationContext, pkg, appName, 15)
                        runOnUiThread {
                            if (ok) {
                                text = "Terkirim"
                                Toast.makeText(
                                    this@MainActivity,
                                    "Permintaan +15 menit untuk $appName dikirim ke orang tua",
                                    Toast.LENGTH_SHORT
                                ).show()
                            } else {
                                isEnabled = true
                                text = "Minta +15 mnt"
                                Toast.makeText(
                                    this@MainActivity,
                                    "Gagal mengirim permintaan. Periksa koneksi.",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                    }.start()
                }
            }

            row.addView(label)
            row.addView(btnRequest)
            containerTimeLimitExtensions.addView(row)
        }
    }
}
