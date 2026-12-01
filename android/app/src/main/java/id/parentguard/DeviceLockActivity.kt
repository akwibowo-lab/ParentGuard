package id.parentguard

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Bundle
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

/**
 * Layar kunci penuh permanen (Lock Task Mode) saat orang tua mengunci HP dari web.
 * Tidak dapat dilewati anak sampai orang tua menekan tombol buka kunci di web.
 */
class DeviceLockActivity : AppCompatActivity() {

    companion object {
        const val ACTION_UNLOCK_DEVICE = "id.parentguard.ACTION_UNLOCK_DEVICE"
        @Volatile
        var isForeground: Boolean = false

        fun launch(ctx: Context) {
            val intent = Intent(ctx, DeviceLockActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
            ctx.startActivity(intent)
        }
    }

    private val parentPinLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            val policy = PolicyManager(applicationContext)
            DowntimeManager(applicationContext).markCurrentActiveWindowUnlocked()
            policy.setDowntimeDeviceLocked(false)
            policy.setRemoteDeviceLocked(false)
            policy.markUnlockedAtDesiredVersion(SyncStateManager.getSyncVersion(applicationContext))
            SyncStateManager.syncLocalChangeAsync(applicationContext)
            releaseLockAndFinish()
        }
    }

    private val unlockReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == ACTION_UNLOCK_DEVICE) {
                releaseLockAndFinish()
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

        val density = resources.displayMetrics.density
        val pad = (28 * density).toInt()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(pad, pad, pad, pad)
            setBackgroundColor(ContextCompat.getColor(this@DeviceLockActivity, R.color.pg_bg))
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
            text = "HP Dikunci oleh Orang Tua"
            textSize = 22f
            gravity = Gravity.CENTER
            setTextColor(ContextCompat.getColor(this@DeviceLockActivity, R.color.pg_ink))
        }

        val subtitle = TextView(this).apply {
            text = "Perangkat ini sedang dikunci sementara. Hubungi orang tua untuk membuka kunci."
            textSize = 14f
            gravity = Gravity.CENTER
            setPadding(0, (12 * density).toInt(), 0, (24 * density).toInt())
            setTextColor(ContextCompat.getColor(this@DeviceLockActivity, R.color.pg_muted))
        }

        val btnCheck = MaterialButton(this).apply {
            text = "Cek Status Sinkron"
            isAllCaps = false
            setOnClickListener {
                isEnabled = false
                text = "Memeriksa..."
                Thread {
                    SyncStateManager.syncWithServer(applicationContext, "sync")
                    ApiClient.pollAndExecuteCommands(applicationContext)
                    runOnUiThread {
                        if (!PolicyManager(applicationContext).isAnyDeviceLocked()) {
                            releaseLockAndFinish()
                        } else {
                            isEnabled = true
                            text = "Cek Status Sinkron"
                            Toast.makeText(this@DeviceLockActivity, "Perangkat masih dikunci oleh orang tua.", Toast.LENGTH_SHORT).show()
                        }
                    }
                }.start()
            }
        }

        val btnDialer = MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = "Telepon"
            isAllCaps = false
            setOnClickListener {
                try {
                    startActivity(Intent(Intent.ACTION_DIAL))
                } catch (_: Exception) {
                    Toast.makeText(this@DeviceLockActivity, "Aplikasi telepon tidak tersedia.", Toast.LENGTH_SHORT).show()
                }
            }
        }

        val btnParent = MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = "Orang tua"
            textSize = 12f
            isAllCaps = false
            setOnClickListener {
                val pinIntent = Intent(this@DeviceLockActivity, PinAuthActivity::class.java).apply {
                    putExtra(SchoolTimeActivity.EXTRA_RETURN_RESULT, true)
                }
                parentPinLauncher.launch(pinIntent)
            }
        }

        btnChat = MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = "Pesan"
            isAllCaps = false
            setOnClickListener {
                startActivity(Intent(this@DeviceLockActivity, ChatActivity::class.java))
            }
        }

        root.addView(logo)
        root.addView(title)
        root.addView(subtitle)
        root.addView(btnCheck)
        root.addView(btnChat)
        root.addView(btnDialer)
        root.addView(btnParent)
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            addView(root)
        }
        setContentView(scroll)
        UiHelper.applyEdgeToEdgeAndInsets(this)

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                // Diblokir saat perangkat dikunci oleh orang tua
            }
        })

        val filter = IntentFilter(ACTION_UNLOCK_DEVICE)
        val chatFilter = IntentFilter(CommandService.ACTION_CHAT_UPDATED)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(unlockReceiver, filter, RECEIVER_NOT_EXPORTED)
            registerReceiver(chatReceiver, chatFilter, RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            registerReceiver(unlockReceiver, filter)
            @Suppress("UnspecifiedRegisterReceiverFlag")
            registerReceiver(chatReceiver, chatFilter)
        }
    }

    override fun onResume() {
        super.onResume()
        updateChatBadge()
        val policy = PolicyManager(this)
        if (!policy.isAnyDeviceLocked()) {
            isForeground = false
            releaseLockAndFinish()
            return
        }
        isForeground = true
        if (policy.isOwner()) {
            try {
                startLockTask()
            } catch (_: Exception) {
            }
        }
    }

    override fun onPause() {
        isForeground = false
        super.onPause()
    }

    override fun onDestroy() {
        try {
            unregisterReceiver(unlockReceiver)
            unregisterReceiver(chatReceiver)
        } catch (_: Exception) {
        }
        super.onDestroy()
    }

    private fun releaseLockAndFinish() {
        try {
            stopLockTask()
        } catch (_: Exception) {
        }
        finish()
    }
}
