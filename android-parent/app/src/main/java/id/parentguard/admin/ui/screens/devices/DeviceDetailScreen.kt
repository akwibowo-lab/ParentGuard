package id.parentguard.admin.ui.screens.devices

import android.graphics.Color as AndroidColor
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import org.json.JSONArray
import org.json.JSONObject
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.sources.GeoJsonSource
import id.parentguard.admin.data.api.ApiClient
import id.parentguard.admin.data.local.SecurePrefs
import id.parentguard.admin.data.model.BonusTimeRequest
import id.parentguard.admin.data.model.CommandRequest
import id.parentguard.admin.data.model.DeviceAlertDto
import id.parentguard.admin.data.model.DeviceDetailResponse
import id.parentguard.admin.data.model.InstalledAppPolicyDto
import id.parentguard.admin.data.model.TimeExtensionRequestDto
import id.parentguard.admin.ui.components.BadgeTone
import id.parentguard.admin.ui.components.PgBottomSheet
import id.parentguard.admin.ui.components.PgCard
import id.parentguard.admin.ui.components.PgErrorState
import id.parentguard.admin.ui.components.PgGhostButton
import id.parentguard.admin.ui.components.PgHeaderIconButton
import id.parentguard.admin.ui.components.PgListGroup
import id.parentguard.admin.ui.components.PgLoadingState
import id.parentguard.admin.ui.components.PgPrimaryButton
import id.parentguard.admin.ui.components.PgRowItem
import id.parentguard.admin.ui.components.PgSectionLabel
import id.parentguard.admin.ui.components.PgStatCard
import id.parentguard.admin.ui.components.StatusBadge
import id.parentguard.admin.ui.components.formatReadableTimestamp
import id.parentguard.admin.ui.theme.PgRadius
import id.parentguard.admin.ui.theme.PgTheme
import kotlinx.coroutines.launch

@Composable
fun DeviceDetailScreen(
    prefs: SecurePrefs,
    deviceId: Long,
    onBack: () -> Unit,
    onOpenMap: () -> Unit,
    onOpenApps: () -> Unit,
    onOpenAlerts: () -> Unit,
    onOpenDowntimes: () -> Unit,
    onOpenSchoolTime: () -> Unit,
    onOpenWebFilter: () -> Unit,
    onOpenAdvanced: () -> Unit,
    onOpenChat: () -> Unit = {},
    onSessionExpired: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val c = PgTheme.colors

    var detail by remember { mutableStateOf<DeviceDetailResponse?>(null) }
    var topApps by remember { mutableStateOf<List<InstalledAppPolicyDto>>(emptyList()) }
    var recentAlerts by remember { mutableStateOf<List<DeviceAlertDto>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var actionBusy by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var confirmAction by remember { mutableStateOf<String?>(null) }

    fun loadDetail() {
        loading = true
        errorMsg = null
        scope.launch {
            try {
                val api = ApiClient.create(prefs)
                val res = api.getDevice(deviceId)
                if (res.code() == 401) {
                    onSessionExpired()
                    return@launch
                }
                if (res.isSuccessful && res.body() != null) {
                    detail = res.body()
                    runCatching {
                        val appsRes = api.getApps(deviceId)
                        if (appsRes.isSuccessful) {
                            topApps = appsRes.body()?.apps.orEmpty()
                                .sortedByDescending { it.usedSecondsToday }
                                .take(3)
                        }
                    }
                    runCatching {
                        val alertsRes = api.getAlerts(deviceId)
                        if (alertsRes.isSuccessful) {
                            recentAlerts = alertsRes.body().orEmpty().take(2)
                        }
                    }
                } else {
                    errorMsg = "Gagal memuat detail perangkat (HTTP ${res.code()})."
                }
            } catch (e: Exception) {
                errorMsg = e.localizedMessage ?: "Periksa koneksi internet Anda."
            } finally {
                loading = false
            }
        }
    }

    fun sendRemoteCommand(cmd: String, label: String) {
        actionBusy = true
        scope.launch {
            try {
                val res = ApiClient.create(prefs).sendCommand(deviceId, CommandRequest(cmd = cmd))
                val body = res.body()
                val msg = if (res.isSuccessful && body?.sent == true) {
                    val via = if (body.deliveryChannel == "fcm") "dikirim instan ke HP" else "disimpan di antrean sinkron"
                    "$label $via."
                } else {
                    "Gagal memproses $label."
                }
                snackbarHostState.showSnackbar(msg)
                loadDetail()
            } catch (e: Exception) {
                snackbarHostState.showSnackbar("Kesalahan jaringan: ${e.localizedMessage ?: "coba lagi"}")
            } finally {
                actionBusy = false
            }
        }
    }

    fun grantBonusTime(minutes: Int) {
        actionBusy = true
        scope.launch {
            try {
                val res = ApiClient.create(prefs).grantBonusTime(deviceId, BonusTimeRequest(minutes))
                val body = res.body()
                val msg = if (res.isSuccessful && body != null) {
                    if (minutes == 0) {
                        "Bonus waktu hari ini direset."
                    } else {
                        "Bonus +$minutes menit diberikan (total +${body.bonusMinutesToday} mnt hari ini)."
                    }
                } else {
                    "Gagal memproses bonus waktu."
                }
                snackbarHostState.showSnackbar(msg)
                loadDetail()
            } catch (e: Exception) {
                snackbarHostState.showSnackbar("Kesalahan jaringan: ${e.localizedMessage ?: "coba lagi"}")
            } finally {
                actionBusy = false
            }
        }
    }

    fun handleExtensionDecision(req: TimeExtensionRequestDto, approve: Boolean) {
        actionBusy = true
        scope.launch {
            try {
                val api = ApiClient.create(prefs)
                val res = if (approve) {
                    api.approveTimeExtension(deviceId, req.id)
                } else {
                    api.rejectTimeExtension(deviceId, req.id)
                }
                val appLabel = req.appName?.takeIf { it.isNotBlank() } ?: req.packageName
                val msg = if (res.isSuccessful) {
                    if (approve) "Tambahan +${req.requestedMinutes} mnt untuk $appLabel disetujui."
                    else "Permintaan $appLabel ditolak."
                } else {
                    "Gagal memproses permintaan (HTTP ${res.code()})."
                }
                snackbarHostState.showSnackbar(msg)
                loadDetail()
            } catch (e: Exception) {
                snackbarHostState.showSnackbar("Kesalahan jaringan: ${e.localizedMessage ?: "coba lagi"}")
            } finally {
                actionBusy = false
            }
        }
    }

    LaunchedEffect(deviceId) { loadDetail() }

    val device = detail?.device
    val isLocked = device?.desiredState?.deviceLocked == true

    Scaffold(
        containerColor = c.bg,
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Surface(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .padding(end = 10.dp)
                        .heightIn(min = 44.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .clickable(onClick = onBack),
                    shape = RoundedCornerShape(22.dp),
                    color = c.surface,
                    border = BorderStroke(1.dp, c.line),
                ) {
                    Row(
                        modifier = Modifier.padding(start = 8.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(c.accentSoft),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.PhoneAndroid,
                                contentDescription = null,
                                tint = c.accent,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                        Text(
                            text = device?.name ?: "Pilih perangkat",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = c.text,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        Icon(
                            imageVector = Icons.Outlined.KeyboardArrowDown,
                            contentDescription = "Ganti perangkat",
                            tint = c.textMuted,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box {
                        PgHeaderIconButton(
                            icon = Icons.Outlined.ChatBubbleOutline,
                            contentDescription = "Chat dengan anak",
                            onClick = onOpenChat,
                        )
                        val unreadChat = detail?.counts?.unreadChat ?: 0
                        if (unreadChat > 0) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .size(18.dp)
                                    .clip(CircleShape)
                                    .background(c.dangerText),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = if (unreadChat > 9) "9+" else unreadChat.toString(),
                                    color = c.onAccent,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }
                    PgHeaderIconButton(
                        icon = Icons.Outlined.Refresh,
                        contentDescription = "Muat ulang detail perangkat",
                        enabled = !loading,
                        onClick = { loadDetail() },
                    )
                }
            }

            when {
                loading && detail == null -> PgLoadingState("Memuat status perangkat...")
                errorMsg != null && detail == null -> PgErrorState(message = errorMsg!!, onRetry = { loadDetail() })
                detail != null -> {
                    val d = detail!!.device
                    val counts = detail!!.counts
                    val pending = detail!!.pendingExtensions

                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        // Kartu Hero Status
                        item {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = PgRadius.cardShape,
                                color = if (isLocked) c.dangerText else c.accent,
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(20.dp),
                                    verticalArrangement = Arrangement.spacedBy(16.dp),
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(44.dp)
                                                .clip(CircleShape)
                                                .background(c.heroTile),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(
                                                imageVector = if (isLocked) Icons.Outlined.Lock else Icons.Outlined.Shield,
                                                contentDescription = null,
                                                tint = c.onAccent,
                                                modifier = Modifier.size(24.dp),
                                            )
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = if (isLocked) "HP anak sedang dikunci" else "HP anak terlindungi",
                                                fontSize = 18.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = c.onAccent,
                                            )
                                            Text(
                                                text = if (d.inSync) "Tersinkron · ${formatReadableTimestamp(d.lastSeenAt)}" else "Menunggu sinkronisasi",
                                                fontSize = 13.sp,
                                                color = c.onAccent.copy(alpha = 0.92f),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        PgStatCard(
                                            label = "Baterai",
                                            value = d.batteryLevel?.let { "$it%" } ?: "-",
                                            containerColor = c.heroTile,
                                            labelColor = c.onAccent.copy(alpha = 0.92f),
                                            valueColor = c.onAccent,
                                            modifier = Modifier.weight(1f),
                                        )
                                        PgStatCard(
                                            label = "Sinyal",
                                            value = formatSignalValue(d.networkLabel),
                                            containerColor = c.heroTile,
                                            labelColor = c.onAccent.copy(alpha = 0.92f),
                                            valueColor = c.onAccent,
                                            modifier = Modifier.weight(1f),
                                        )
                                        PgStatCard(
                                            label = "Layar",
                                            value = if (isLocked) "Terkunci" else if (d.inSync) "Aktif" else "Tunggu",
                                            containerColor = c.heroTile,
                                            labelColor = c.onAccent.copy(alpha = 0.92f),
                                            valueColor = c.onAccent,
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                }
                            }
                        }

                        if (pending.isNotEmpty()) {
                            item {
                                PgCard {
                                    Column(modifier = Modifier.padding(20.dp)) {
                                        Text(
                                            text = "Permintaan Tambah Waktu",
                                            fontSize = 17.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = c.text,
                                        )
                                        Spacer(Modifier.height(10.dp))
                                        pending.forEachIndexed { idx, req ->
                                            if (idx > 0) Spacer(Modifier.height(12.dp))
                                            val appLabel = req.appName?.takeIf { it.isNotBlank() } ?: req.packageName
                                            Text(
                                                text = "$appLabel (+${req.requestedMinutes} menit)",
                                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                                color = c.text,
                                            )
                                            Text(
                                                text = req.packageName,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = c.textMuted,
                                            )
                                            Spacer(Modifier.height(10.dp))
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            ) {
                                                PgGhostButton(
                                                    text = "Tolak",
                                                    enabled = !actionBusy,
                                                    onClick = { handleExtensionDecision(req, approve = false) },
                                                    modifier = Modifier.weight(1f),
                                                )
                                                PgPrimaryButton(
                                                    text = "Setujui (+${req.requestedMinutes}m)",
                                                    enabled = !actionBusy,
                                                    onClick = { handleExtensionDecision(req, approve = true) },
                                                    modifier = Modifier.weight(1f),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Kartu Kontrol Cepat
                        item {
                            PgCard {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(20.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Text(
                                        text = "Kontrol cepat",
                                        fontSize = 17.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = c.text,
                                    )
                                    Button(
                                        onClick = { confirmAction = "lock_toggle" },
                                        enabled = !actionBusy,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 52.dp),
                                        shape = PgRadius.buttonShape,
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = if (isLocked) c.dangerText else c.accent,
                                            contentColor = c.onAccent,
                                        ),
                                        elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp, 0.dp),
                                    ) {
                                        Icon(
                                            imageVector = if (isLocked) Icons.Outlined.LockOpen else Icons.Outlined.Lock,
                                            contentDescription = null,
                                            modifier = Modifier.size(20.dp),
                                        )
                                        Spacer(Modifier.width(10.dp))
                                        Text(
                                            text = if (isLocked) "Buka kunci layar" else "Kunci layar sekarang",
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        HomeTileButton(
                                            label = "School Time",
                                            sub = "Jadwal belajar",
                                            icon = Icons.Outlined.MenuBook,
                                            modifier = Modifier.weight(1f),
                                            onClick = onOpenSchoolTime,
                                        )
                                        HomeTileButton(
                                            label = "Filter situs",
                                            sub = "Chrome & DNS",
                                            icon = Icons.Outlined.Language,
                                            modifier = Modifier.weight(1f),
                                            onClick = onOpenWebFilter,
                                        )
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        HomeTileButton(
                                            label = "Lokasi",
                                            sub = "Peta & zona aman",
                                            icon = Icons.Outlined.LocationOn,
                                            modifier = Modifier.weight(1f),
                                            onClick = onOpenMap,
                                        )
                                        HomeTileButton(
                                            label = "Perangkat",
                                            sub = "Detail & keamanan",
                                            icon = Icons.Outlined.PhoneAndroid,
                                            modifier = Modifier.weight(1f),
                                            onClick = onOpenAdvanced,
                                        )
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        QuickActionButton(
                                            label = "Lacak",
                                            icon = Icons.Outlined.MyLocation,
                                            isDanger = false,
                                            enabled = !actionBusy,
                                            modifier = Modifier.weight(1f),
                                            onClick = { sendRemoteCommand("locate_now", "Lacak lokasi") },
                                        )
                                        QuickActionButton(
                                            label = "Bunyikan",
                                            icon = Icons.Outlined.NotificationsActive,
                                            isDanger = false,
                                            enabled = !actionBusy,
                                            modifier = Modifier.weight(1f),
                                            onClick = { confirmAction = "ring_beacon" },
                                        )
                                    }
                                    Button(
                                        onClick = { sendRemoteCommand("sync_rules", "Sinkronisasi aturan") },
                                        enabled = !actionBusy,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 50.dp),
                                        shape = PgRadius.buttonShape,
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = if (!d.inSync) c.warnText else c.accent,
                                            contentColor = c.onAccent,
                                        ),
                                        elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp, 0.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Sync,
                                            contentDescription = null,
                                            modifier = Modifier.size(19.dp),
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            text = "Sync",
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    }
                                }
                            }
                        }

                        // Bonus Waktu Hari Ini
                        item {
                            PgCard {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(20.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "Bonus waktu hari ini",
                                                fontSize = 17.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = c.text,
                                            )
                                            Text(
                                                text = if (d.bonusMinutesToday > 0) {
                                                    "Tambahan aktif +${d.bonusMinutesToday} menit, reset otomatis besok"
                                                } else {
                                                    "Tambahan sementara tanpa ubah kuota permanen"
                                                },
                                                fontSize = 12.sp,
                                                color = c.textMuted,
                                            )
                                        }
                                        if (d.bonusMinutesToday > 0) {
                                            StatusBadge(
                                                label = "+${d.bonusMinutesToday} mnt",
                                                tone = BadgeTone.SUCCESS,
                                            )
                                        }
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        listOf(15, 30, 60).forEach { mins ->
                                            PgGhostButton(
                                                text = "+$mins mnt",
                                                enabled = !actionBusy,
                                                onClick = { grantBonusTime(mins) },
                                                modifier = Modifier.weight(1f),
                                            )
                                        }
                                        if (d.bonusMinutesToday > 0) {
                                            PgGhostButton(
                                                text = "Reset",
                                                enabled = !actionBusy,
                                                onClick = { grantBonusTime(0) },
                                                modifier = Modifier.weight(1f),
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Peta Lokasi Terakhir
                        detail?.latestLocation?.let { loc ->
                            item {
                                PgCard {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(20.dp),
                                        verticalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = "Lokasi terakhir",
                                                    fontSize = 17.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = c.text,
                                                )
                                                Text(
                                                    text = formatReadableTimestamp(loc.recordedAt),
                                                    fontSize = 12.sp,
                                                    color = c.textMuted,
                                                )
                                            }
                                            Box(
                                                modifier = Modifier
                                                    .defaultMinSize(minHeight = 44.dp)
                                                    .clickable(onClick = onOpenMap),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Text(
                                                    text = "Peta lengkap",
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = c.accent,
                                                )
                                            }
                                        }
                                        HomeMiniMap(
                                            latitude = loc.latitude,
                                            longitude = loc.longitude,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(180.dp)
                                                .clip(PgRadius.inputShape),
                                        )
                                    }
                                }
                            }
                        }

                        // Kesehatan Izin Perangkat
                        d.permissionHealth?.let { ph ->
                            item {
                                PgCard {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(20.dp),
                                        verticalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = "Kesehatan izin",
                                                    fontSize = 17.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = c.text,
                                                )
                                                d.permissionHealthUpdatedAt?.let { updated ->
                                                    Text(
                                                        text = "Diperbarui ${formatReadableTimestamp(updated)}",
                                                        fontSize = 12.sp,
                                                        color = c.textMuted,
                                                    )
                                                }
                                            }
                                            StatusBadge(
                                                label = if (ph.allCoreHealthy) "4/4 aktif" else "${ph.coreHealthyCount}/4 aktif",
                                                tone = if (ph.allCoreHealthy) BadgeTone.SUCCESS else BadgeTone.WARNING,
                                            )
                                        }
                                        PermissionHealthRow("Device Owner", ph.deviceOwner)
                                        PermissionHealthRow("Akses Pemakaian", ph.usageStats)
                                        PermissionHealthRow("Izin Lokasi", ph.location)
                                        PermissionHealthRow("Bebas Optimasi Baterai", ph.batteryOptimization)
                                        PermissionHealthRow("VPN Always-On", ph.alwaysOnVpn, required = false)
                                    }
                                }
                            }
                        }

                        // Pemakaian hari ini
                        if (topApps.isNotEmpty()) {
                            item {
                                PgCard {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(20.dp),
                                        verticalArrangement = Arrangement.spacedBy(14.dp),
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text(
                                                text = "Pemakaian hari ini",
                                                fontSize = 17.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = c.text,
                                            )
                                            Box(
                                                modifier = Modifier
                                                    .defaultMinSize(minHeight = 44.dp)
                                                    .clickable(onClick = onOpenApps),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Text(
                                                    text = "Semua aplikasi",
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = c.accent,
                                                )
                                            }
                                        }
                                        topApps.forEach { app ->
                                            val usedMin = app.usedSecondsToday / 60
                                            val limitMin = app.dailyLimitMinutes
                                            val rightText = when {
                                                app.status == "blocked" -> "Diblokir"
                                                limitMin != null && limitMin > 0 -> "$usedMin / $limitMin mnt"
                                                else -> "$usedMin mnt"
                                            }
                                            val pct = when {
                                                app.status == "blocked" -> 1f
                                                limitMin != null && limitMin > 0 -> (usedMin.toFloat() / limitMin.toFloat()).coerceIn(0f, 1f)
                                                else -> 0.25f
                                            }
                                            val barColor = when {
                                                app.status == "blocked" -> c.dangerText
                                                pct >= 0.8f -> c.warnText
                                                else -> c.accent
                                            }
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(40.dp)
                                                        .clip(RoundedCornerShape(12.dp))
                                                        .background(c.accentSoft),
                                                    contentAlignment = Alignment.Center,
                                                ) {
                                                    Text(
                                                        text = app.name.firstOrNull()?.uppercase() ?: "A",
                                                        fontSize = 16.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = c.accent,
                                                    )
                                                }
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.SpaceBetween,
                                                    ) {
                                                        Text(
                                                            text = app.name,
                                                            fontSize = 14.sp,
                                                            fontWeight = FontWeight.SemiBold,
                                                            color = c.text,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                            modifier = Modifier.weight(1f),
                                                        )
                                                        Spacer(Modifier.width(8.dp))
                                                        Text(
                                                            text = rightText,
                                                            fontSize = 13.sp,
                                                            color = c.textMuted,
                                                        )
                                                    }
                                                    Spacer(Modifier.height(8.dp))
                                                    Box(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .height(6.dp)
                                                            .clip(RoundedCornerShape(3.dp))
                                                            .background(c.keyBg),
                                                    ) {
                                                        Box(
                                                            modifier = Modifier
                                                                .fillMaxWidth(pct.coerceAtLeast(0.03f))
                                                                .height(6.dp)
                                                                .clip(RoundedCornerShape(3.dp))
                                                                .background(barColor),
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Peringatan terbaru
                        if (recentAlerts.isNotEmpty()) {
                            item {
                                PgCard {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(20.dp),
                                        verticalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text(
                                                text = "Peringatan terbaru",
                                                fontSize = 17.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = c.text,
                                            )
                                            Box(
                                                modifier = Modifier
                                                    .defaultMinSize(minHeight = 44.dp)
                                                    .clickable(onClick = onOpenAlerts),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Text(
                                                    text = "Lihat semua",
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = c.accent,
                                                )
                                            }
                                        }
                                        recentAlerts.forEach { alert ->
                                            val isCritical = alert.type in setOf("pin_lockout", "tamper_detected", "geofence_breach", "unpair_attempted")
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                                verticalAlignment = Alignment.Top,
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(36.dp)
                                                        .clip(RoundedCornerShape(12.dp))
                                                        .background(if (isCritical) c.dangerBg else c.warnBg),
                                                    contentAlignment = Alignment.Center,
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Outlined.WarningAmber,
                                                        contentDescription = null,
                                                        tint = if (isCritical) c.dangerText else c.warnText,
                                                        modifier = Modifier.size(18.dp),
                                                    )
                                                }
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = alert.message,
                                                        fontSize = 14.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = c.text,
                                                        maxLines = 2,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                    Text(
                                                        text = formatReadableTimestamp(alert.createdAt),
                                                        fontSize = 12.sp,
                                                        color = c.textMuted,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // ListGroup menu lanjutan
                        item {
                            PgListGroup {
                                PgRowItem(
                                    title = "Kontrol Aplikasi",
                                    subtitle = "${counts.lockedPackages} diblokir, ${counts.timeLimitsActive} dibatasi",
                                    onClick = onOpenApps,
                                )
                                PgRowItem(
                                    title = "Jadwal Istirahat & Belajar",
                                    trailingText = if (counts.downtimesActive > 0) "${counts.downtimesActive} jadwal" else "Belum diatur",
                                    onClick = onOpenDowntimes,
                                )
                                PgRowItem(
                                    title = "Perintah Instan (FCM)",
                                    subtitle = d.fcmStatus?.detail,
                                    trailingContent = {
                                        StatusBadge(
                                            label = if (d.fcmStatus?.active == true) "Aktif" else "Antrean",
                                            tone = if (d.fcmStatus?.active == true) BadgeTone.SUCCESS else BadgeTone.WARNING,
                                        )
                                    },
                                )
                                PgRowItem(
                                    title = "Pengaturan Lanjutan",
                                    showDivider = false,
                                    onClick = onOpenAdvanced,
                                )
                            }
                        }

                        // Riwayat Perintah Terakhir
                        if (detail!!.recentCommands.isNotEmpty()) {
                            item {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    PgSectionLabel("Riwayat Perintah Terakhir")
                                    PgListGroup {
                                        detail!!.recentCommands.forEachIndexed { idx, cmd ->
                                            val statusTone = when (cmd.status) {
                                                "executed" -> BadgeTone.SUCCESS
                                                "failed" -> BadgeTone.DANGER
                                                "sent" -> BadgeTone.WARNING
                                                else -> BadgeTone.NEUTRAL
                                            }
                                            val statusText = when (cmd.status) {
                                                "executed" -> "Diterapkan"
                                                "failed" -> "Gagal"
                                                "sent" -> "Terkirim"
                                                else -> "Antrean"
                                            }
                                            val timeText = formatReadableTimestamp(cmd.executedAt ?: cmd.createdAt)
                                            val sub = if (!cmd.errorMessage.isNullOrBlank()) {
                                                "${cmd.errorMessage} · $timeText"
                                            } else {
                                                timeText
                                            }
                                            PgRowItem(
                                                title = formatCommandTitle(cmd.command),
                                                subtitle = sub,
                                                trailingContent = { StatusBadge(statusText, statusTone) },
                                                showDivider = idx < detail!!.recentCommands.lastIndex,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (confirmAction == "lock_toggle") {
        PgBottomSheet(
            onDismissRequest = { confirmAction = null },
            title = if (isLocked) "Buka Kunci Layar?" else "Kunci Layar HP Anak?",
            subtitle = if (isLocked) {
                "HP anak akan dibuka kembali dan dapat digunakan seperti biasa."
            } else {
                "HP anak akan dikunci penuh hingga Anda membukanya kembali."
            },
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                PgGhostButton(
                    text = "Batal",
                    onClick = { confirmAction = null },
                    modifier = Modifier.weight(1f),
                )
                PgPrimaryButton(
                    text = if (isLocked) "Buka Kunci" else "Kunci Sekarang",
                    onClick = {
                        confirmAction = null
                        if (isLocked) sendRemoteCommand("unlock_device", "Buka kunci layar")
                        else sendRemoteCommand("lock_device", "Kunci layar")
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }

    if (confirmAction == "ring_beacon") {
        PgBottomSheet(
            onDismissRequest = { confirmAction = null },
            title = "Bunyikan HP Anak?",
            subtitle = "HP anak akan berdering keras selama 30 detik meskipun dalam mode senyap.",
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                PgGhostButton(
                    text = "Batal",
                    onClick = { confirmAction = null },
                    modifier = Modifier.weight(1f),
                )
                PgPrimaryButton(
                    text = "Bunyikan",
                    onClick = {
                        confirmAction = null
                        sendRemoteCommand("ring_beacon", "Bunyikan HP")
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

private fun formatCommandTitle(command: String): String = when (command) {
    "lock_device" -> "Kunci layar"
    "unlock_device" -> "Buka kunci layar"
    "locate_now" -> "Lacak lokasi"
    "ring_beacon" -> "Bunyikan HP"
    "sync_rules" -> "Sync aturan"
    "set_usb_debugging" -> "Atur USB Debugging"
    else -> command.replace('_', ' ').replaceFirstChar { it.uppercase() }
}

@Composable
private fun HomeTileButton(
    label: String,
    sub: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val c = PgTheme.colors
    Surface(
        modifier = modifier.heightIn(min = 92.dp),
        shape = PgRadius.buttonShape,
        color = c.bg,
        border = BorderStroke(1.dp, c.line),
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        onClick = onClick,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = c.accent,
                modifier = Modifier.size(22.dp),
            )
            Column {
                Text(
                    text = label,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = c.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = sub,
                    fontSize = 12.sp,
                    color = c.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun QuickActionButton(
    label: String,
    icon: ImageVector,
    isDanger: Boolean,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val c = PgTheme.colors
    Surface(
        modifier = modifier.heightIn(min = 50.dp),
        shape = PgRadius.buttonShape,
        color = if (isDanger) c.dangerBg else c.surface,
        border = BorderStroke(1.dp, if (isDanger) c.dangerBg else c.line),
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        onClick = onClick,
        enabled = enabled,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Start,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (isDanger) c.dangerText else c.accent,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = if (isDanger) c.dangerText else c.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private fun formatSignalValue(raw: String?): String {
    val cleaned = raw?.trim()
        ?.replaceFirst(Regex("^Sinyal:\\s*", RegexOption.IGNORE_CASE), "")
        ?.trim()
    return when {
        cleaned.isNullOrBlank() || cleaned == "—" -> "-"
        else -> cleaned
    }
}

private const val MINI_MAP_STYLE_JSON = """
{
  "version": 8,
  "sources": {
    "osm": {
      "type": "raster",
      "tiles": ["https://tile.openstreetmap.org/{z}/{x}/{y}.png"],
      "tileSize": 256,
      "attribution": "OpenStreetMap"
    }
  },
  "layers": [
    { "id": "osm-tiles", "type": "raster", "source": "osm", "minzoom": 0, "maxzoom": 19 }
  ]
}
"""

@Composable
private fun HomeMiniMap(
    latitude: Double,
    longitude: Double,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val mapView = remember(context) {
        MapLibre.getInstance(context)
        MapView(context).apply { onCreate(null) }
    }
    var mapRef by remember { mutableStateOf<MapLibreMap?>(null) }

    DisposableEffect(lifecycleOwner, mapView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> mapView.onStart()
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                Lifecycle.Event.ON_STOP -> mapView.onStop()
                Lifecycle.Event.ON_DESTROY -> mapView.onDestroy()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            mapView.onDestroy()
        }
    }

    LaunchedEffect(mapRef, latitude, longitude) {
        val map = mapRef ?: return@LaunchedEffect
        val geoJson = JSONObject().apply {
            put("type", "FeatureCollection")
            put(
                "features",
                JSONArray().put(
                    JSONObject().apply {
                        put("type", "Feature")
                        put(
                            "geometry",
                            JSONObject().apply {
                                put("type", "Point")
                                put("coordinates", JSONArray().put(longitude).put(latitude))
                            },
                        )
                    },
                ),
            )
        }.toString()
        map.style?.getSourceAs<GeoJsonSource>("pg-home-pin")?.setGeoJson(geoJson)
        map.animateCamera(
            CameraUpdateFactory.newCameraPosition(
                CameraPosition.Builder()
                    .target(LatLng(latitude, longitude))
                    .zoom(15.5)
                    .build(),
            ),
            400,
        )
    }

    AndroidView(
        factory = {
            mapView.getMapAsync { map ->
                mapRef = map
                map.uiSettings.isRotateGesturesEnabled = false
                map.uiSettings.isTiltGesturesEnabled = false
                map.setStyle(Style.Builder().fromJson(MINI_MAP_STYLE_JSON)) { style ->
                    val source = GeoJsonSource("pg-home-pin")
                    style.addSource(source)
                    style.addLayer(
                        CircleLayer("pg-home-pin-layer", "pg-home-pin").withProperties(
                            PropertyFactory.circleRadius(8f),
                            PropertyFactory.circleColor(AndroidColor.parseColor("#10B981")),
                            PropertyFactory.circleStrokeWidth(2.5f),
                            PropertyFactory.circleStrokeColor(AndroidColor.WHITE),
                        ),
                    )
                    val initGeoJson = JSONObject().apply {
                        put("type", "FeatureCollection")
                        put(
                            "features",
                            JSONArray().put(
                                JSONObject().apply {
                                    put("type", "Feature")
                                    put(
                                        "geometry",
                                        JSONObject().apply {
                                            put("type", "Point")
                                            put("coordinates", JSONArray().put(longitude).put(latitude))
                                        },
                                    )
                                },
                            ),
                        )
                    }.toString()
                    source.setGeoJson(initGeoJson)
                    map.moveCamera(
                        CameraUpdateFactory.newCameraPosition(
                            CameraPosition.Builder()
                                .target(LatLng(latitude, longitude))
                                .zoom(15.5)
                                .build(),
                        ),
                    )
                }
            }
            mapView
        },
        modifier = modifier,
    )
}

@Composable
private fun PermissionHealthRow(
    label: String,
    active: Boolean,
    required: Boolean = true,
) {
    val c = PgTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            fontSize = 14.sp,
            color = c.text,
            modifier = Modifier.weight(1f),
        )
        StatusBadge(
            label = if (active) "Aktif" else if (required) "Mati" else "Nonaktif",
            tone = when {
                active -> BadgeTone.SUCCESS
                required -> BadgeTone.DANGER
                else -> BadgeTone.NEUTRAL
            },
        )
    }
}
