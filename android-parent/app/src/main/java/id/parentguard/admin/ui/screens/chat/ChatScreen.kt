package id.parentguard.admin.ui.screens.chat

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.parentguard.admin.data.api.ApiClient
import id.parentguard.admin.data.local.SecurePrefs
import id.parentguard.admin.data.model.ChatMessageDto
import id.parentguard.admin.data.model.MarkChatReadRequest
import id.parentguard.admin.data.model.RespondTimeRequest
import id.parentguard.admin.data.model.SendChatMessageRequest
import id.parentguard.admin.ui.components.PgErrorState
import id.parentguard.admin.ui.components.PgHeaderIconButton
import id.parentguard.admin.ui.components.PgLoadingState
import id.parentguard.admin.ui.theme.PgTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.UUID

@Composable
fun ChatScreen(
    prefs: SecurePrefs,
    deviceId: Long,
    onBack: () -> Unit,
    onSessionExpired: () -> Unit,
) {
    val c = PgTheme.colors
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val listState = rememberLazyListState()

    var deviceName by remember { mutableStateOf("HP Anak") }
    var messages by remember { mutableStateOf<List<ChatMessageDto>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var draft by remember { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    var busyActionMsgId by remember { mutableStateOf<Long?>(null) }

    suspend fun fetchMessages() {
        val api = ApiClient.create(prefs)
        val res = runCatching { api.getChatMessages(deviceId, sinceId = 0L, limit = 100) }.getOrNull()
        if (res == null) {
            if (messages.isEmpty()) errorMsg = "Gagal memuat percakapan."
            loading = false
            return
        }
        if (res.code() == 401) {
            onSessionExpired()
            return
        }
        if (res.isSuccessful) {
            val body = res.body()
            val list = body?.messages.orEmpty()
            messages = list
            errorMsg = null
            val lastId = list.lastOrNull()?.id
            if (lastId != null && (body?.unreadCount ?: 0) > 0) {
                runCatching { api.markChatRead(deviceId, MarkChatReadRequest(lastId)) }
            }
        } else if (messages.isEmpty()) {
            errorMsg = "Gagal memuat pesan (HTTP ${res.code()})."
        }
        loading = false
    }

    LaunchedEffect(deviceId) {
        runCatching {
            val dRes = ApiClient.create(prefs).getDevice(deviceId)
            if (dRes.isSuccessful) {
                dRes.body()?.device?.name?.let { deviceName = it }
            }
        }
        fetchMessages()
    }

    // Adaptive polling 10-30s hanya saat layar Chat terbuka
    LaunchedEffect(deviceId) {
        var intervalMs = 10_000L
        var lastKnownId = messages.lastOrNull()?.id ?: 0L
        while (true) {
            delay(intervalMs)
            val prevId = lastKnownId
            fetchMessages()
            val curId = messages.lastOrNull()?.id ?: 0L
            if (curId > prevId) {
                lastKnownId = curId
                intervalMs = 10_000L
            } else {
                intervalMs = (intervalMs + 5_000L).coerceAtMost(30_000L)
            }
        }
    }

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.size - 1)
        }
    }

    fun sendText(rawText: String) {
        val clean = rawText.trim()
        if (clean.isEmpty() || sending) return
        sending = true
        val uuid = UUID.randomUUID().toString()
        scope.launch {
            val res = runCatching {
                ApiClient.create(prefs).sendChatMessage(deviceId, SendChatMessageRequest(clean, uuid))
            }.getOrNull()
            sending = false
            when {
                res == null -> snackbarHostState.showSnackbar("Gagal mengirim pesan.")
                res.code() == 401 -> onSessionExpired()
                res.isSuccessful -> {
                    if (rawText == draft) draft = ""
                    fetchMessages()
                }
                else -> snackbarHostState.showSnackbar("Gagal mengirim (HTTP ${res.code()}).")
            }
        }
    }

    fun respondTime(messageId: Long, action: String) {
        if (busyActionMsgId != null) return
        busyActionMsgId = messageId
        scope.launch {
            val res = runCatching {
                ApiClient.create(prefs).respondTimeRequest(deviceId, messageId, RespondTimeRequest(action))
            }.getOrNull()
            busyActionMsgId = null
            when {
                res == null -> snackbarHostState.showSnackbar("Gagal memproses permintaan.")
                res.code() == 401 -> onSessionExpired()
                res.isSuccessful -> fetchMessages()
                else -> snackbarHostState.showSnackbar("Permintaan sudah diproses atau gagal.")
            }
        }
    }

    Scaffold(
        containerColor = c.bg,
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            // Header
            Surface(color = c.surface) {
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        PgHeaderIconButton(
                            icon = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = "Kembali ke Beranda",
                            onClick = onBack,
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = deviceName,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                color = c.text,
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(c.accent),
                                )
                                Text(
                                    text = "Terhubung · riwayat 30 hari",
                                    fontSize = 12.sp,
                                    color = c.textMuted,
                                )
                            }
                        }
                    }
                    HorizontalDivider(color = c.line)
                }
            }

            // Messages list
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                when {
                    loading && messages.isEmpty() -> PgLoadingState("Memuat percakapan...")
                    errorMsg != null && messages.isEmpty() -> PgErrorState(
                        message = errorMsg!!,
                        onRetry = {
                            loading = true
                            scope.launch { fetchMessages() }
                        },
                    )
                    messages.isEmpty() -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(24.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "Belum ada pesan dalam 30 hari terakhir.",
                                fontSize = 14.sp,
                                color = c.textMuted,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                    else -> {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            items(messages, key = { it.id }) { msg ->
                                ChatMessageItem(
                                    msg = msg,
                                    busy = busyActionMsgId == msg.id,
                                    onRespondTime = { action -> respondTime(msg.id, action) },
                                )
                            }
                        }
                    }
                }
            }

            // Composer
            Surface(color = c.surface) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    HorizontalDivider(color = c.line)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            listOf("Oke", "Segera pulang", "Nanti ya").forEach { quickText ->
                                Surface(
                                    modifier = Modifier
                                        .heightIn(min = 44.dp)
                                        .clip(RoundedCornerShape(22.dp))
                                        .clickable(enabled = !sending) { sendText(quickText) },
                                    shape = RoundedCornerShape(22.dp),
                                    color = c.bg,
                                    border = BorderStroke(1.dp, c.line),
                                ) {
                                    Box(
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = quickText,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = c.text,
                                        )
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedTextField(
                                value = draft,
                                onValueChange = { if (it.length <= 500) draft = it },
                                modifier = Modifier.weight(1f),
                                placeholder = { Text("Tulis pesan", fontSize = 14.sp) },
                                singleLine = true,
                                shape = RoundedCornerShape(24.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedContainerColor = c.bg,
                                    unfocusedContainerColor = c.bg,
                                    focusedBorderColor = c.accent,
                                    unfocusedBorderColor = c.line,
                                ),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                                keyboardActions = KeyboardActions(onSend = { sendText(draft) }),
                            )

                            Surface(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .clickable(enabled = !sending && draft.isNotBlank()) { sendText(draft) },
                                shape = CircleShape,
                                color = if (!sending && draft.isNotBlank()) c.accent else c.keyBg,
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Outlined.Send,
                                        contentDescription = "Kirim pesan",
                                        tint = if (!sending && draft.isNotBlank()) c.onAccent else c.textMuted,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                        }

                        Text(
                            text = "Teks saja · disimpan 30 hari · anak tahu pesan ini dibaca orang tua",
                            fontSize = 11.sp,
                            color = c.textMuted,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ChatMessageItem(
    msg: ChatMessageDto,
    busy: Boolean,
    onRespondTime: (String) -> Unit,
) {
    val c = PgTheme.colors
    val isParent = msg.sender == "parent"
    val align = if (isParent) Alignment.End else Alignment.Start
    val timePart = msg.createdAt?.let { if (it.length >= 16) it.substring(11, 16) else "" }.orEmpty()

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = align,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (msg.type == "time_request") {
            val status = msg.meta?.status ?: "pending"
            val appLabel = msg.meta?.appName ?: msg.meta?.packageName ?: "Aplikasi"
            val detailText = when (status) {
                "approved" -> "$appLabel · disetujui +${msg.meta?.minutes ?: 15} mnt"
                "rejected" -> "$appLabel · ditolak"
                else -> {
                    val rem = msg.meta?.remainingMinutes
                    val lim = msg.meta?.dailyLimitMinutes
                    if (lim != null && rem != null) "$appLabel · batas $lim mnt, sisa $rem" else appLabel
                }
            }

            Surface(
                modifier = Modifier.widthIn(max = 300.dp),
                shape = RoundedCornerShape(20.dp),
                color = c.surface,
                border = BorderStroke(1.dp, c.line),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(c.warnBg),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Schedule,
                                contentDescription = null,
                                tint = c.warnText,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Minta tambah waktu",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = c.text,
                            )
                            Text(
                                text = detailText,
                                fontSize = 12.sp,
                                color = c.textMuted,
                            )
                        }
                    }

                    if (status == "pending") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Button(
                                onClick = { onRespondTime("approve_15") },
                                enabled = !busy,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(44.dp),
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = c.accent,
                                    contentColor = c.onAccent,
                                ),
                                contentPadding = PaddingValues(horizontal = 8.dp),
                            ) {
                                Text("Setujui +15 mnt", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                            Button(
                                onClick = { onRespondTime("approve_30") },
                                enabled = !busy,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(44.dp),
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = c.accent,
                                    contentColor = c.onAccent,
                                ),
                                contentPadding = PaddingValues(horizontal = 8.dp),
                            ) {
                                Text("Setujui +30 mnt", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                        OutlinedButton(
                            onClick = { onRespondTime("reject") },
                            enabled = !busy,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(44.dp),
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, c.line),
                        ) {
                            Text("Tolak", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = c.text)
                        }
                    }
                }
            }
        } else {
            Surface(
                modifier = Modifier.widthIn(max = 280.dp),
                shape = RoundedCornerShape(18.dp),
                color = if (isParent) c.accent else c.surface,
                border = if (isParent) null else BorderStroke(1.dp, c.line),
            ) {
                Text(
                    text = msg.body,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    color = if (isParent) c.onAccent else c.text,
                )
            }
        }

        val who = if (isParent) "Kamu" else "Anak"
        val readPart = if (isParent && msg.readAt != null) " · Dibaca" else ""
        Text(
            text = buildString {
                append(who)
                if (timePart.isNotEmpty()) append(" · ").append(timePart)
                append(readPart)
            },
            fontSize = 11.sp,
            color = c.textMuted,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
    }
}
