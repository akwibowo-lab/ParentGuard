package id.parentguard.admin.ui.screens.devices

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.parentguard.admin.data.api.ApiClient
import id.parentguard.admin.data.local.SecurePrefs
import id.parentguard.admin.data.model.CreateDeviceRequest
import id.parentguard.admin.data.model.DeviceSummary
import id.parentguard.admin.ui.components.BadgeTone
import id.parentguard.admin.ui.components.PgBottomSheet
import id.parentguard.admin.ui.components.PgCard
import id.parentguard.admin.ui.components.PgEmptyState
import id.parentguard.admin.ui.components.PgErrorState
import id.parentguard.admin.ui.components.PgGhostButton
import id.parentguard.admin.ui.components.PgHeaderIconButton
import id.parentguard.admin.ui.components.PgInputField
import id.parentguard.admin.ui.components.PgLoadingState
import id.parentguard.admin.ui.components.PgPageHeader
import id.parentguard.admin.ui.components.PgPrimaryButton
import id.parentguard.admin.ui.components.StatusBadge
import id.parentguard.admin.ui.theme.PgRadius
import id.parentguard.admin.ui.theme.PgTheme
import kotlinx.coroutines.launch

@Composable
fun DeviceListScreen(
    prefs: SecurePrefs,
    openAddTrigger: Int = 0,
    onSelectDevice: (Long) -> Unit,
    onOpenPairNewDevice: (Long) -> Unit,
    onSessionExpired: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var devices by remember { mutableStateOf<List<DeviceSummary>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var showAddSheet by remember { mutableStateOf(false) }
    var newDeviceName by remember { mutableStateOf("") }
    var creating by remember { mutableStateOf(false) }
    var createError by remember { mutableStateOf<String?>(null) }

    fun loadDevices() {
        loading = true
        errorMsg = null
        scope.launch {
            try {
                val res = ApiClient.create(prefs).listDevices()
                if (res.code() == 401) {
                    onSessionExpired()
                    return@launch
                }
                if (res.isSuccessful) {
                    devices = res.body().orEmpty()
                } else {
                    errorMsg = "Server mengembalikan HTTP ${res.code()}."
                }
            } catch (e: Exception) {
                errorMsg = e.localizedMessage ?: "Periksa koneksi internet Anda."
            } finally {
                loading = false
            }
        }
    }

    LaunchedEffect(Unit) { loadDevices() }
    LaunchedEffect(openAddTrigger) {
        if (openAddTrigger > 0) {
            newDeviceName = ""
            createError = null
            showAddSheet = true
        }
    }

    val connectedCount = devices.count { it.unpairedAt == null && it.lastSeenAt != null }
    val subtitleText = when {
        loading -> "Memuat perangkat..."
        errorMsg != null -> "Gagal memuat daftar"
        else -> "$connectedCount perangkat terhubung"
    }

    Column(modifier = Modifier.fillMaxSize()) {
        PgPageHeader(
            title = "Perangkat",
            subtitle = subtitleText,
            actions = {
                PgHeaderIconButton(
                    icon = Icons.Outlined.Add,
                    contentDescription = "Tambah perangkat anak",
                    onClick = {
                        newDeviceName = ""
                        createError = null
                        showAddSheet = true
                    },
                )
                PgHeaderIconButton(
                    icon = Icons.Outlined.Refresh,
                    contentDescription = "Muat ulang daftar perangkat",
                    onClick = { loadDevices() },
                )
            },
        )

        when {
            loading -> PgLoadingState("Memuat daftar perangkat anak...")
            errorMsg != null -> PgErrorState(message = errorMsg!!, onRetry = { loadDevices() })
            devices.isEmpty() -> PgEmptyState(
                icon = Icons.Outlined.Devices,
                title = "Belum ada HP anak terdaftar",
                description = "Tambahkan HP anak baru lalu pindai kode QR dari aplikasi ParentGuard di HP anak.",
                actionLabel = "Hubungkan HP anak",
                onAction = {
                    newDeviceName = ""
                    createError = null
                    showAddSheet = true
                },
            )
            else -> LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(devices, key = { it.id }) { device ->
                    DeviceSummaryCard(
                        device = device,
                        onClick = { onSelectDevice(device.id) },
                    )
                }
                item {
                    DashedAddDeviceCard(
                        onClick = {
                            newDeviceName = ""
                            createError = null
                            showAddSheet = true
                        },
                    )
                }
            }
        }
    }

    if (showAddSheet) {
        val c = PgTheme.colors
        PgBottomSheet(
            onDismissRequest = { if (!creating) showAddSheet = false },
            title = "Hubungkan HP anak",
            subtitle = "Masukkan nama perangkat untuk membuat kode QR pairing.",
        ) {
            PgInputField(
                value = newDeviceName,
                onValueChange = { newDeviceName = it; createError = null },
                label = "Nama perangkat",
                placeholder = "Misal: HP Kakak / Tablet Adik",
            )
            if (!createError.isNullOrBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = createError!!,
                    style = MaterialTheme.typography.bodySmall,
                    color = c.dangerText,
                )
            }
            Spacer(Modifier.height(18.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                PgGhostButton(
                    text = "Batal",
                    onClick = { if (!creating) showAddSheet = false },
                    enabled = !creating,
                    modifier = Modifier.weight(1f),
                )
                PgPrimaryButton(
                    text = "Lanjut ke QR",
                    loading = creating,
                    onClick = {
                        val clean = newDeviceName.trim()
                        if (clean.isBlank()) {
                            createError = "Nama perangkat wajib diisi."
                            return@PgPrimaryButton
                        }
                        creating = true
                        scope.launch {
                            try {
                                val res = ApiClient.create(prefs).createDevice(CreateDeviceRequest(clean))
                                val body = res.body()
                                if (res.isSuccessful && body != null) {
                                    showAddSheet = false
                                    onOpenPairNewDevice(body.id)
                                } else {
                                    createError = "Gagal membuat perangkat (HTTP ${res.code()})."
                                }
                            } catch (e: Exception) {
                                createError = e.localizedMessage ?: "Gagal terhubung."
                            } finally {
                                creating = false
                            }
                        }
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun DeviceSummaryCard(
    device: DeviceSummary,
    onClick: () -> Unit,
) {
    val c = PgTheme.colors
    val (statusLabel, statusTone) = when {
        device.unpairedAt != null -> "Diputus" to BadgeTone.DANGER
        device.deviceLocked -> "Layar Terkunci" to BadgeTone.DANGER
        device.lastSeenAt != null -> "Terhubung" to BadgeTone.SUCCESS
        else -> "Menunggu Pairing" to BadgeTone.WARNING
    }

    val batteryLevel = device.batteryLevel?.coerceIn(0, 100)
    val batteryText = batteryLevel?.let { lvl ->
        "Baterai $lvl%${if (device.isCharging) " · Mengisi" else ""}"
    } ?: "Baterai tidak tersedia"

    PgCard(onClick = onClick) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = device.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = c.text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!device.networkLabel.isNullOrBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Outlined.Wifi,
                                contentDescription = null,
                                tint = c.textMuted,
                                modifier = Modifier.size(14.dp),
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = device.networkLabel,
                                style = MaterialTheme.typography.bodySmall,
                                color = c.textMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                Spacer(Modifier.width(10.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (device.unreadChatCount > 0) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(c.dangerText)
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.ChatBubbleOutline,
                                contentDescription = "Pesan baru",
                                tint = c.onAccent,
                                modifier = Modifier.size(12.dp),
                            )
                            Text(
                                text = if (device.unreadChatCount > 9) "9+" else device.unreadChatCount.toString(),
                                color = c.onAccent,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                    StatusBadge(label = statusLabel, tone = statusTone)
                }
            }

            Spacer(Modifier.height(14.dp))

            val fraction = (batteryLevel ?: 0) / 100f
            val barColor = when {
                batteryLevel == null -> c.neutralBg
                batteryLevel <= 20 -> c.dangerText
                batteryLevel <= 40 -> c.warnText
                else -> c.accent
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(c.neutralBg),
            ) {
                if (batteryLevel != null && fraction > 0f) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(fraction)
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(barColor),
                    )
                }
            }

            Spacer(Modifier.height(8.dp))

            Text(
                text = batteryText,
                style = MaterialTheme.typography.bodySmall,
                color = c.textMuted,
            )

            if (device.pendingExtensionsCount > 0 || !device.inSync) {
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (device.pendingExtensionsCount > 0) {
                        StatusBadge(
                            label = "${device.pendingExtensionsCount} permintaan +15 mnt",
                            tone = BadgeTone.WARNING,
                        )
                    }
                    if (!device.inSync) {
                        StatusBadge(
                            label = "Menunggu sinkron",
                            tone = BadgeTone.NEUTRAL,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DashedAddDeviceCard(
    onClick: () -> Unit,
) {
    val c = PgTheme.colors
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp)
            .clip(PgRadius.buttonShape)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val stroke = Stroke(
                width = 1.2.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f), 0f),
            )
            drawRoundRect(
                color = c.inputBorder,
                cornerRadius = CornerRadius(PgRadius.button.toPx(), PgRadius.button.toPx()),
                style = stroke,
            )
        }
        Text(
            text = "+ Hubungkan HP anak",
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
            color = c.textMuted,
            modifier = Modifier.padding(vertical = 16.dp, horizontal = 16.dp),
        )
    }
}
