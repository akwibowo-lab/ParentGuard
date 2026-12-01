package id.parentguard.admin.ui.screens.alerts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccessTime
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import id.parentguard.admin.data.api.ApiClient
import id.parentguard.admin.data.local.SecurePrefs
import id.parentguard.admin.data.model.TimeExtensionRequestDto
import id.parentguard.admin.ui.components.BadgeTone
import id.parentguard.admin.ui.components.PgEmptyState
import id.parentguard.admin.ui.components.PgErrorState
import id.parentguard.admin.ui.components.PgGhostButton
import id.parentguard.admin.ui.components.PgHeaderIconButton
import id.parentguard.admin.ui.components.PgListGroup
import id.parentguard.admin.ui.components.PgLoadingState
import id.parentguard.admin.ui.components.PgPageHeader
import id.parentguard.admin.ui.components.PgPrimaryButton
import id.parentguard.admin.ui.components.StatusBadge
import id.parentguard.admin.ui.theme.PgTheme
import kotlinx.coroutines.launch

@Composable
fun RequestsScreen(
    prefs: SecurePrefs,
    onSessionExpired: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var requests by remember { mutableStateOf<List<TimeExtensionRequestDto>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var busyId by remember { mutableStateOf<Long?>(null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    fun loadRequests() {
        loading = true
        errorMsg = null
        scope.launch {
            try {
                val res = ApiClient.create(prefs).allTimeExtensions()
                if (res.code() == 401) {
                    onSessionExpired()
                    return@launch
                }
                if (res.isSuccessful) {
                    requests = res.body().orEmpty()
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

    fun decide(req: TimeExtensionRequestDto, approve: Boolean) {
        busyId = req.id
        scope.launch {
            try {
                val api = ApiClient.create(prefs)
                if (approve) api.approveTimeExtension(req.deviceId, req.id)
                else api.rejectTimeExtension(req.deviceId, req.id)
                loadRequests()
            } finally {
                busyId = null
            }
        }
    }

    LaunchedEffect(Unit) { loadRequests() }

    val c = PgTheme.colors

    Column(modifier = Modifier.fillMaxSize()) {
        PgPageHeader(
            title = "Permintaan",
            subtitle = "Tambahan waktu dari HP anak",
            actions = {
                PgHeaderIconButton(
                    icon = Icons.Rounded.Refresh,
                    contentDescription = "Muat ulang permintaan",
                    onClick = { loadRequests() },
                )
            },
        )

        when {
            loading -> PgLoadingState("Memuat permintaan tambah waktu...")
            errorMsg != null -> PgErrorState(message = errorMsg!!, onRetry = { loadRequests() })
            requests.isEmpty() -> PgEmptyState(
                icon = Icons.Rounded.AccessTime,
                title = "Belum ada permintaan",
                description = "Permintaan +15 menit akan muncul di sini dan lewat notifikasi.",
                actionLabel = "Muat ulang",
                onAction = { loadRequests() },
            )
            else -> LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
            ) {
                item {
                    PgListGroup {
                        requests.forEachIndexed { index, req ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = req.device?.name ?: "HP #${req.deviceId}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = c.textMuted,
                                    )
                                    val (label, tone) = when (req.status) {
                                        "approved" -> "Disetujui" to BadgeTone.SUCCESS
                                        "rejected" -> "Ditolak" to BadgeTone.DANGER
                                        else -> "Menunggu" to BadgeTone.WARNING
                                    }
                                    StatusBadge(label, tone)
                                }
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = "${req.appName?.takeIf { it.isNotBlank() } ?: req.packageName} (+${req.requestedMinutes} menit)",
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                    color = c.text,
                                )
                                if (req.status == "pending") {
                                    Spacer(Modifier.height(12.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        PgGhostButton(
                                            text = "Tolak",
                                            onClick = { decide(req, approve = false) },
                                            enabled = busyId != req.id,
                                            modifier = Modifier.weight(1f),
                                        )
                                        PgPrimaryButton(
                                            text = "Setujui",
                                            onClick = { decide(req, approve = true) },
                                            enabled = busyId != req.id,
                                            loading = busyId == req.id,
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                }
                            }
                            if (index < requests.lastIndex) {
                                HorizontalDivider(thickness = 1.dp, color = c.line)
                            }
                        }
                    }
                }
            }
        }
    }
}
