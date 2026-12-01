package id.parentguard

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.WindowManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.android.material.button.MaterialButton
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Layar School Time (Lock Task Mode).
 * Pengaman wajib: tombol "Orang tua" (verifikasi PIN), perintah jarak jauh "Akhiri sekarang",
 * serta akhir otomatis sesuai jadwal lokal.
 */
class SchoolTimeActivity : AppCompatActivity() {

    private lateinit var tvCountdown: TextView
    private val handler = Handler(Looper.getMainLooper())

    private val endReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == ACTION_END_SCHOOL_TIME) {
                releaseAndFinish()
            }
        }
    }

    private lateinit var btnChat: MaterialButton
    private val chatReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            updateChatBadge()
        }
    }

    private fun updateChatBadge() {
        if (!::btnChat.isInitialized) return
        val unread = ChatUnreadStore.get(applicationContext)
        btnChat.text = if (unread > 0) "Pesan ($unread baru)" else "Pesan"
    }

    private val parentPinLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            SchoolTimeManager.endSessionOverride(applicationContext)
            releaseAndFinish()
        }
    }

    private val tickRunnable = object : Runnable {
        override fun run() {
            val now = System.currentTimeMillis()
            val endMs = SchoolTimeManager.getActiveWindowEndMs(applicationContext)
            if (!SchoolTimeManager.isActive(applicationContext) || (endMs > 0L && now >= endMs)) {
                SchoolTimeManager.evaluateAndApply(applicationContext, now)
                if (!SchoolTimeManager.isActive(applicationContext)) {
                    releaseAndFinish()
                    return
                }
            }
            val remaining = (endMs - now).coerceAtLeast(0L)
            val hrs = TimeUnit.MILLISECONDS.toHours(remaining)
            val mins = TimeUnit.MILLISECONDS.toMinutes(remaining) % 60
            val secs = TimeUnit.MILLISECONDS.toSeconds(remaining) % 60
            tvCountdown.text = String.format(Locale.US, "Sisa waktu: %02d:%02d:%02d", hrs, mins, secs)
            handler.postDelayed(this, 1000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setFlags(
            WindowManager.LayoutParams.FLAG_SECURE,
            WindowManager.LayoutParams.FLAG_SECURE
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        }

        val config = SchoolTimeManager.getConfig(this)
        val density = resources.displayMetrics.density
        val pad = (24 * density).toInt()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(pad, pad, pad, pad)
            setBackgroundColor(ContextCompat.getColor(this@SchoolTimeActivity, R.color.pg_bg))
        }

        val logo = ImageView(this).apply {
            setImageResource(R.drawable.ic_parentguard_logo)
            contentDescription = getString(R.string.cd_brand_logo)
            layoutParams = LinearLayout.LayoutParams(
                (44 * density).toInt(),
                (52 * density).toInt()
            ).apply {
                bottomMargin = (16 * density).toInt()
            }
        }

        val title = TextView(this).apply {
            text = "School Time Aktif"
            textSize = 24f
            gravity = Gravity.CENTER
            setTextColor(ContextCompat.getColor(this@SchoolTimeActivity, R.color.pg_ink))
        }

        val modeLabel = if (config.mode == SchoolTimeMode.WHITELIST) {
            "Mode Whitelist · Hanya aplikasi terpilih, telepon & darurat"
        } else {
            "Terkunci Penuh · Hanya telepon & panggilan darurat"
        }
        val subtitle = TextView(this).apply {
            text = "$modeLabel\nPerangkat dalam mode senyap tanpa suara & getar."
            textSize = 14f
            gravity = Gravity.CENTER
            setPadding(0, (8 * density).toInt(), 0, (12 * density).toInt())
            setTextColor(ContextCompat.getColor(this@SchoolTimeActivity, R.color.pg_muted))
        }

        tvCountdown = TextView(this).apply {
            text = "Sisa waktu: --:--:--"
            textSize = 18f
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, (20 * density).toInt())
            setTextColor(ContextCompat.getColor(this@SchoolTimeActivity, R.color.pg_accent))
        }

        root.addView(logo)
        root.addView(title)
        root.addView(subtitle)
        root.addView(tvCountdown)

        if (config.mode == SchoolTimeMode.WHITELIST && config.whitelistPackages.isNotEmpty()) {
            val locked = PolicyManager(this).savedLocked()
            val pm = packageManager
            val allowedApps = config.whitelistPackages.filter { !locked.contains(it) }
            allowedApps.forEach { pkg ->
                val launchIntent = pm.getLaunchIntentForPackage(pkg) ?: return@forEach
                val appLabel = try {
                    pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
                } catch (_: Exception) {
                    pkg
                }
                val btnApp = MaterialButton(this).apply {
                    text = appLabel
                    isAllCaps = false
                    setOnClickListener {
                        try {
                            startActivity(launchIntent)
                        } catch (_: Exception) {
                            Toast.makeText(this@SchoolTimeActivity, "Gagal membuka $appLabel", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
                root.addView(btnApp)
            }
        }

        val btnDialer = MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = "Telepon"
            isAllCaps = false
            setOnClickListener {
                try {
                    startActivity(Intent(Intent.ACTION_DIAL))
                } catch (_: Exception) {
                    Toast.makeText(this@SchoolTimeActivity, "Aplikasi telepon tidak tersedia.", Toast.LENGTH_SHORT).show()
                }
            }
        }

        val btnEmergency = MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = "Panggilan Darurat"
            isAllCaps = false
            setOnClickListener {
                try {
                    startActivity(Intent(Intent.ACTION_DIAL, android.net.Uri.parse("tel:112")))
                } catch (_: Exception) {
                    startActivity(Intent(Intent.ACTION_DIAL))
                }
            }
        }

        val btnParent = MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = "Orang tua"
            textSize = 12f
            isAllCaps = false
            setOnClickListener {
                val pinIntent = Intent(this@SchoolTimeActivity, PinAuthActivity::class.java).apply {
                    putExtra(EXTRA_RETURN_RESULT, true)
                }
                parentPinLauncher.launch(pinIntent)
            }
        }

        btnChat = MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = "Pesan"
            isAllCaps = false
            setOnClickListener {
                startActivity(Intent(this@SchoolTimeActivity, ChatActivity::class.java))
            }
        }

        root.addView(btnChat)
        root.addView(btnDialer)
        root.addView(btnEmergency)
        root.addView(btnParent)

        val scroll = ScrollView(this).apply {
            isFillViewport = true
            addView(root)
        }
        setContentView(scroll)
        UiHelper.applyEdgeToEdgeAndInsets(this)

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                // Diblokir selama School Time aktif
            }
        })

        val filter = IntentFilter(ACTION_END_SCHOOL_TIME)
        ContextCompat.registerReceiver(this, endReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        ContextCompat.registerReceiver(
            this,
            chatReceiver,
            IntentFilter(CommandService.ACTION_CHAT_UPDATED),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        updateChatBadge()

        try {
            startLockTask()
        } catch (_: Exception) {
        }
    }

    override fun onResume() {
        super.onResume()
        updateChatBadge()
        if (!SchoolTimeManager.isActive(applicationContext)) {
            releaseAndFinish()
            return
        }
        handler.removeCallbacks(tickRunnable)
        handler.post(tickRunnable)
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(tickRunnable)
    }

    override fun onDestroy() {
        handler.removeCallbacks(tickRunnable)
        try {
            unregisterReceiver(endReceiver)
            unregisterReceiver(chatReceiver)
        } catch (_: Exception) {
        }
        super.onDestroy()
    }

    private fun releaseAndFinish() {
        try {
            stopLockTask()
        } catch (_: Exception) {
        }
        finishAndRemoveTask()
    }

    companion object {
        const val ACTION_END_SCHOOL_TIME = "id.parentguard.ACTION_END_SCHOOL_TIME"
        const val EXTRA_RETURN_RESULT = "return_result"

        fun launch(ctx: Context) {
            val intent = Intent(ctx, SchoolTimeActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
            ctx.startActivity(intent)
        }
    }
}
