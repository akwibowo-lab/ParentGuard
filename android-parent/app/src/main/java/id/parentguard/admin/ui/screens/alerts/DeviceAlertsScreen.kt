package id.parentguard.admin.ui.screens.alerts

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BatteryAlert
import androidx.compose.material.icons.outlined.DoneAll
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.parentguard.admin.data.api.ApiClient
import id.parentguard.admin.data.local.SecurePrefs
import id.parentguard.admin.data.model.DeviceAlertDto
import id.parentguard.admin.data.model.ParentAuditLogDto
import id.parentguard.admin.ui.components.BadgeTone
import id.parentguard.admin.ui.components.PgEmptyState
import id.parentguard.admin.ui.components.PgErrorState
import id.parentguard.admin.ui.components.PgFilterChip
import id.parentguard.admin.ui.components.PgHeaderIconButton
import id.parentguard.admin.ui.components.PgLoadingState
import id.parentguard.admin.ui.components.PgPageHeader
import id.parentguard.admin.ui.components.PgSegmentedControl
import id.parentguard.admin.ui.components.StatusBadge
import id.parentguard.admin.ui.components.formatReadableTimestamp
import id.parentguard.admin.ui.theme.PgTheme
import kotlinx.coroutines.launch

@Composable
fun DeviceAlertsScreen(
    prefs: SecurePrefs,
    deviceId: Long,
    onBack: () -> Unit,
    onAlertsRead: () -> Unit = {},
    onSessionExpired: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val c = PgTheme.colors
    var alerts by remember { mutableStateOf<List<DeviceAlertDto>>(emptyList()) }
    var auditLogs by remember { mutableStateOf<List<ParentAuditLogDto>>(emptyList()) }
    var activeTab by remember { mutableStateOf("alerts") }
    var category by remember { mutableStateOf("all") }
    var loading by remember { mutableStateOf(true) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    fun loadAlerts() {
        loading = true
        errorMsg = null
        scope.launch {
            try {
                val api = ApiClient.create(prefs)
                val res = api.getAlerts(deviceId)
                if (res.code() == 401) {
                    onSessionExpired()
                    return@launch
                }
                if (res.isSuccessful) {
                    alerts = res.body().orEmpty()
                    runCatching {
                        val logsRes = api.getAuditLogs(deviceId)
                        if (logsRes.isSuccessful) {
                            auditLogs = logsRes.body().orEmpty()
                        }
                    }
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

    LaunchedEffect(deviceId) { loadAlerts() }

    val filtered = remember(alerts, category) {
        when (category) {
            "security" -> alerts.filter {
                it.type in setOf("pin_lockout", "tamper_detected", "unpair_attempted", "usb_debugging", "decoy_pin")
            }
            "apps" -> alerts.filter { it.type.contains("app") || it.type.contains("time") }
            "location" -> alerts.filter { it.type.contains("geofence") || it.type.contains("location") || it.type.contains("gps") }
            else -> alerts
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        PgPageHeader(
            title = "Peringatan",
            subtitle = if (alerts.isNotEmpty()) "${alerts.size} catatan" else "Riwayat keamanan perangkat",
            onBack = onBack,
            actions = {
                if (activeTab == "alerts" && alerts.any { it.readAt.isNullOrBlank() }) {
                    PgHeaderIconButton(
                        icon = Icons.Outlined.DoneAll,
                        contentDescription = "Tandai semua dibaca",
                        enabled = !loading,
                        onClick = {
                            scope.launch {
                                runCatching {
                                    val res = ApiClient.create(prefs).markAllAlertsRead(deviceId)
                                    if (res.isSuccessful) {
                                        alerts = alerts.map { it.copy(readAt = it.readAt ?: "read") }
                                        onAlertsRead()
                                    }
                                }
                            }
                        },
                    )
                }
                PgHeaderIconButton(
                    icon = Icons.Outlined.Refresh,
                    contentDescription = "Muat ulang peringatan",
                    enabled = !loading,
                    onClick = { loadAlerts() },
                )
            },
        )

        when {
            loading -> PgLoadingState("Memuat riwayat peringatan...")
            errorMsg != null -> PgErrorState(errorMsg!!, onRetry = { loadAlerts() })
            else -> Column(modifier = Modifier.fillMaxSize()) {
                Box(modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp)) {
                    PgSegmentedControl(
                        options = listOf("alerts" to "Peringatan", "audit" to "Aktivitas Ortu"),
                        selected = activeTab,
                        onSelect = { activeTab = it },
                    )
                }
                if (activeTab == "audit") {
                    if (auditLogs.isEmpty()) {
                        PgEmptyState(
                            icon = Icons.Outlined.Shield,
                            title = "Belum ada aktivitas orang tua",
                            description = "Perubahan aturan, kunci layar, atau bonus waktu oleh orang tua & co-parent akan tercatat di sini.",
                            actionLabel = "Muat ulang",
                            onAction = { loadAlerts() },
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            items(auditLogs, key = { it.id }) { log ->
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(20.dp),
                                    color = c.surface,
                                    border = BorderStroke(1.dp, c.line),
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text(
                                                text = log.userName,
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = c.text,
                                                modifier = Modifier.weight(1f),
                                            )
                                            StatusBadge(log.action.replace('_', ' '), BadgeTone.NEUTRAL)
                                        }
                                        Text(
                                            text = log.summary,
                                            fontSize = 13.sp,
                                            color = c.textMuted,
                                        )
                                        if (!log.createdAt.isNullOrBlank()) {
                                            Text(
                                                text = formatReadableTimestamp(log.createdAt),
                                                fontSize = 12.sp,
                                                color = c.textMuted,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else if (alerts.isEmpty()) {
                    PgEmptyState(
                        icon = Icons.Outlined.Shield,
                        title = "Tidak ada peringatan keamanan",
                        description = "Percobaan PIN salah, keluar zona aman, atau baterai kritis akan tercatat di sini.",
                        actionLabel = "Muat ulang",
                        onAction = { loadAlerts() },
                    )
                } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf(
                        "all" to "Semua",
                        "security" to "Keamanan",
                        "apps" to "Aplikasi",
                        "location" to "Lokasi",
                    ).forEach { (key, label) ->
                        PgFilterChip(
                            label = label,
                            selected = category == key,
                            onClick = { category = key },
                        )
                    }
                }
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(filtered, key = { it.id }) { alert ->
                        val (tone, levelLabel) = when (alert.type) {
                            "pin_lockout", "tamper_detected", "geofence_breach", "unpair_attempted" -> BadgeTone.DANGER to "Penting"
                            "low_battery" -> BadgeTone.WARNING to "Perhatian"
                            else -> BadgeTone.NEUTRAL to "Info"
                        }
                        val (iconBg, iconFg) = when (tone) {
                            BadgeTone.DANGER -> c.dangerBg to c.dangerText
                            BadgeTone.WARNING -> c.warnBg to c.warnText
                            else -> c.accentSoft to c.accent
                        }
                        val icon = when {
                            alert.type.contains("geofence") || alert.type.contains("location") -> Icons.Outlined.LocationOn
                            alert.type.contains("battery") -> Icons.Outlined.BatteryAlert
                            alert.type.contains("pin") -> Icons.Outlined.Lock
                            else -> Icons.Outlined.WarningAmber
                        }
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(20.dp),
                            color = c.surface,
                            border = BorderStroke(1.dp, c.line),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.Top,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(iconBg),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = icon,
                                        contentDescription = null,
                                        tint = iconFg,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = alert.type.replace('_', ' ').replaceFirstChar { it.uppercase() },
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = c.text,
                                            modifier = Modifier.weight(1f),
                                        )
                                        StatusBadge(levelLabel, tone)
                                    }
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = alert.message,
                                        fontSize = 13.sp,
                                        lineHeight = 18.sp,
                                        color = c.textMuted,
                                    )
                                    if (!alert.createdAt.isNullOrBlank()) {
                                        Spacer(Modifier.height(4.dp))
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
            }
        }
    }
}
