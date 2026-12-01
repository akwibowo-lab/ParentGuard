package id.parentguard

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.Network
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.util.UUID

/**
 * Layar chat ringan anak <-> orang tua tanpa login/PIN.
 * Tidak menyentuh AuthSession dan tidak melemahkan kebijakan penguncian.
 */
class ChatActivity : AppCompatActivity() {

    private lateinit var rvMessages: RecyclerView
    private lateinit var tvEmpty: TextView
    private lateinit var etMessage: EditText
    private lateinit var btnSend: ImageButton
    private lateinit var chipArrived: Button
    private lateinit var chipPickup: Button
    private lateinit var chipRequestTime: Button
    private lateinit var adapter: ChatAdapter

    private lateinit var cooldownManager: ChatCooldownManager
    private lateinit var offlineQueue: ChatOfflineQueue

    private val handler = Handler(Looper.getMainLooper())
    private var pollIntervalMs = 10_000L
    private var isOpen = false
    private var serverMessages: List<ChatMessage> = emptyList()
    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    private val pushReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            pollIntervalMs = 10_000L
            syncNow()
        }
    }

    private val pollRunnable = object : Runnable {
        override fun run() {
            if (!isOpen) return
            syncNow(scheduleNext = true)
        }
    }

    private val cooldownRunnable = object : Runnable {
        override fun run() {
            if (!isOpen) return
            updateCooldownUi()
            if (!cooldownManager.canSendNow()) {
                handler.postDelayed(this, 1_000L)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        }
        setContentView(R.layout.activity_chat)
        UiHelper.applyEdgeToEdgeAndInsets(this)

        cooldownManager = ChatCooldownManager(PrefsKeyValueStore(this, "pg_chat_cooldown"))
        offlineQueue = ChatOfflineQueue(PrefsKeyValueStore(this, "pg_chat_queue"))

        rvMessages = findViewById(R.id.rvChatMessages)
        tvEmpty = findViewById(R.id.tvChatEmpty)
        etMessage = findViewById(R.id.etChatMessage)
        btnSend = findViewById(R.id.btnSendChat)
        chipArrived = findViewById(R.id.chipArrived)
        chipPickup = findViewById(R.id.chipPickup)
        chipRequestTime = findViewById(R.id.chipRequestTime)

        adapter = ChatAdapter()
        rvMessages.layoutManager = LinearLayoutManager(this).apply { stackFromEnd = true }
        rvMessages.adapter = adapter

        findViewById<ImageButton>(R.id.btnBackChat).setOnClickListener { finish() }

        btnSend.setOnClickListener { submitTextMessage() }
        etMessage.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEND) {
                submitTextMessage()
                true
            } else {
                false
            }
        }

        chipArrived.setOnClickListener { sendMessage("text", getString(R.string.chat_chip_arrived)) }
        chipPickup.setOnClickListener { sendMessage("text", getString(R.string.chat_chip_pickup)) }
        chipRequestTime.setOnClickListener { showTimeRequestPicker() }

        serverMessages = ChatCacheStore.load(this)
        renderMessages()
    }

    override fun onStart() {
        super.onStart()
        isOpen = true
        ChatUnreadStore.clear(this)
        pollIntervalMs = 10_000L
        ContextCompat.registerReceiver(
            this,
            pushReceiver,
            IntentFilter(CommandService.ACTION_CHAT_UPDATED),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        registerNetworkSync()
        updateCooldownUi()
        if (!cooldownManager.canSendNow()) {
            handler.postDelayed(cooldownRunnable, 1_000L)
        }
        flushOfflineAndSync()
    }

    override fun onStop() {
        super.onStop()
        isOpen = false
        handler.removeCallbacks(pollRunnable)
        handler.removeCallbacks(cooldownRunnable)
        try {
            unregisterReceiver(pushReceiver)
        } catch (_: Exception) {
        }
        unregisterNetworkSync()
    }

    private fun submitTextMessage() {
        val text = etMessage.text?.toString()?.trim().orEmpty()
        if (text.isEmpty()) return
        etMessage.setText("")
        sendMessage("text", text)
    }

    private fun showTimeRequestPicker() {
        val rules = TimeLimitManager(this).getRules()
        if (rules.isEmpty()) {
            Toast.makeText(this, "Belum ada aplikasi dengan batas waktu aktif.", Toast.LENGTH_SHORT).show()
            return
        }
        val labels = rules.map { rule ->
            val appName = try {
                packageManager.getApplicationLabel(packageManager.getApplicationInfo(rule.packageName, 0)).toString()
            } catch (_: Exception) {
                rule.packageName
            }
            "$appName (batas ${rule.dailyLimitMinutes} mnt)"
        }.toTypedArray()

        AlertDialog.Builder(this)
            .setTitle("Pilih aplikasi")
            .setItems(labels) { _, which ->
                val chosen = rules[which]
                sendMessage("time_request", "", chosen.packageName)
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun sendMessage(type: String, body: String, packageName: String? = null) {
        if (!cooldownManager.canSendNow()) {
            updateCooldownUi()
            return
        }

        val queued = offlineQueue.enqueue(
            type = type,
            body = body,
            packageName = packageName,
            clientUuid = UUID.randomUUID().toString(),
        )
        cooldownManager.recordSent()
        updateCooldownUi()
        handler.removeCallbacks(cooldownRunnable)
        handler.postDelayed(cooldownRunnable, 1_000L)
        renderMessages()

        Thread {
            val result = ApiClient.sendChatMessage(
                applicationContext,
                queued.type,
                queued.body,
                queued.clientUuid,
                queued.packageName,
            )
            runOnUiThread {
                when (result) {
                    is ChatSendResult.Success -> {
                        offlineQueue.removeByUuid(queued.clientUuid)
                        pollIntervalMs = 10_000L
                        syncNow()
                    }
                    is ChatSendResult.RateLimited -> {
                        offlineQueue.removeByUuid(queued.clientUuid)
                        cooldownManager.applyServerRetryAfter(result.retryAfterSeconds)
                        updateCooldownUi()
                        handler.removeCallbacks(cooldownRunnable)
                        handler.postDelayed(cooldownRunnable, 1_000L)
                        Toast.makeText(this, result.message, Toast.LENGTH_SHORT).show()
                        renderMessages()
                    }
                    is ChatSendResult.ValidationError -> {
                        offlineQueue.removeByUuid(queued.clientUuid)
                        Toast.makeText(this, result.message, Toast.LENGTH_SHORT).show()
                        renderMessages()
                    }
                    is ChatSendResult.NetworkError -> {
                        // Tetap di antrean offline agar otomatis terkirim saat jaringan kembali
                        renderMessages()
                    }
                }
            }
        }.start()
    }

    private fun flushOfflineAndSync() {
        Thread {
            for (item in offlineQueue.peekAll()) {
                val res = ApiClient.sendChatMessage(
                    applicationContext,
                    item.type,
                    item.body,
                    item.clientUuid,
                    item.packageName,
                )
                if (res is ChatSendResult.Success || res is ChatSendResult.ValidationError) {
                    offlineQueue.removeByUuid(item.clientUuid)
                } else if (res is ChatSendResult.RateLimited) {
                    cooldownManager.applyServerRetryAfter(res.retryAfterSeconds)
                    break
                } else {
                    break
                }
            }
            runOnUiThread {
                updateCooldownUi()
                syncNow(scheduleNext = true)
            }
        }.start()
    }

    private fun syncNow(scheduleNext: Boolean = false) {
        Thread {
            val fetched = ApiClient.getChatMessages(applicationContext, sinceId = 0L, limit = 100)
            if (fetched != null) {
                val prevLastId = serverMessages.lastOrNull()?.id ?: 0L
                val newLastId = fetched.messages.lastOrNull()?.id ?: 0L
                serverMessages = fetched.messages
                ChatCacheStore.save(applicationContext, serverMessages)

                if (newLastId > 0L && fetched.unreadCount > 0) {
                    ApiClient.markChatRead(applicationContext, newLastId)
                }

                pollIntervalMs = if (newLastId > prevLastId) {
                    10_000L
                } else {
                    (pollIntervalMs + 5_000L).coerceAtMost(30_000L)
                }
            } else {
                pollIntervalMs = (pollIntervalMs + 5_000L).coerceAtMost(30_000L)
            }

            runOnUiThread {
                renderMessages()
                if (scheduleNext && isOpen) {
                    handler.removeCallbacks(pollRunnable)
                    handler.postDelayed(pollRunnable, pollIntervalMs)
                }
            }
        }.start()
    }

    private fun renderMessages() {
        val pending = offlineQueue.peekAll().map { q ->
            ChatMessage(
                id = 0L,
                sender = "child",
                type = q.type,
                body = if (q.body.isNotBlank()) q.body else "Minta tambah waktu",
                packageName = q.packageName,
                appName = q.packageName,
                status = "pending",
                clientUuid = q.clientUuid,
                isPendingOffline = true,
            )
        }
        val combined = serverMessages + pending
        adapter.submitList(combined)
        tvEmpty.visibility = if (combined.isEmpty()) View.VISIBLE else View.GONE
        if (combined.isNotEmpty()) {
            rvMessages.scrollToPosition(combined.size - 1)
        }
    }

    private fun updateCooldownUi() {
        val waitSec = cooldownManager.remainingCooldownSeconds()
        val enabled = waitSec <= 0L
        btnSend.isEnabled = enabled
        btnSend.alpha = if (enabled) 1f else 0.45f
        etMessage.isEnabled = enabled
        etMessage.hint = if (enabled) {
            getString(R.string.chat_input_hint)
        } else {
            "Tunggu $waitSec detik sebelum kirim lagi"
        }
        listOf(chipArrived, chipPickup, chipRequestTime).forEach { chip ->
            chip.isEnabled = enabled
            chip.alpha = if (enabled) 1f else 0.5f
        }
    }

    private fun registerNetworkSync() {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                handler.post {
                    if (isOpen) flushOfflineAndSync()
                }
            }
        }
        networkCallback = cb
        try {
            cm.registerDefaultNetworkCallback(cb)
        } catch (_: Exception) {
        }
    }

    private fun unregisterNetworkSync() {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        val cb = networkCallback ?: return
        networkCallback = null
        try {
            cm.unregisterNetworkCallback(cb)
        } catch (_: Exception) {
        }
    }

    private class ChatAdapter : RecyclerView.Adapter<ChatAdapter.Holder>() {
        private var items: List<ChatMessage> = emptyList()

        fun submitList(list: List<ChatMessage>) {
            items = list
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val view = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_chat_message, parent, false)
            return Holder(view)
        }

        override fun getItemCount(): Int = items.size

        override fun onBindViewHolder(holder: Holder, position: Int) {
            holder.bind(items[position])
        }

        class Holder(view: View) : RecyclerView.ViewHolder(view) {
            private val root: LinearLayout = view.findViewById(R.id.rowMessageRoot)
            private val tvBubble: TextView = view.findViewById(R.id.tvBubbleBody)
            private val cardTime: LinearLayout = view.findViewById(R.id.cardTimeRequest)
            private val tvTimeDetail: TextView = view.findViewById(R.id.tvTimeRequestDetail)
            private val tvMeta: TextView = view.findViewById(R.id.tvMessageMeta)

            fun bind(msg: ChatMessage) {
                val ctx = itemView.context
                val isChild = msg.sender == "child"
                root.gravity = if (isChild) Gravity.END else Gravity.START

                if (msg.type == "time_request") {
                    tvBubble.visibility = View.GONE
                    cardTime.visibility = View.VISIBLE
                    val app = msg.appName ?: msg.packageName ?: "Aplikasi"
                    val statusLabel = when (msg.status) {
                        "approved" -> "disetujui +${msg.minutes ?: 15} mnt"
                        "rejected" -> "ditolak"
                        else -> "menunggu jawaban"
                    }
                    tvTimeDetail.text = "$app · $statusLabel"
                } else {
                    cardTime.visibility = View.GONE
                    tvBubble.visibility = View.VISIBLE
                    tvBubble.text = msg.body
                    tvBubble.setBackgroundResource(
                        if (isChild) R.drawable.bg_chat_bubble_child else R.drawable.bg_chat_bubble_parent
                    )
                    tvBubble.setTextColor(
                        ContextCompat.getColor(
                            ctx,
                            if (isChild) R.color.pg_on_accent else R.color.pg_ink
                        )
                    )
                }

                val who = if (isChild) "Kamu" else "Orang tua"
                val timePart = msg.createdAt?.let {
                    if (it.length >= 16) it.substring(11, 16) else ""
                }.orEmpty()
                val statusPart = when {
                    msg.isPendingOffline -> " · Menunggu jaringan"
                    isChild && msg.readAt != null -> " · Dibaca"
                    else -> ""
                }
                tvMeta.text = buildString {
                    append(who)
                    if (timePart.isNotEmpty()) append(" · ").append(timePart)
                    append(statusPart)
                }
            }
        }
    }
}
