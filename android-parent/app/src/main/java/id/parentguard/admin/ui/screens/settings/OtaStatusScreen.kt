package id.parentguard.admin.ui.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import id.parentguard.admin.data.api.ApiClient
import id.parentguard.admin.data.local.SecurePrefs
import id.parentguard.admin.data.model.OtaStatusResponse
import id.parentguard.admin.ui.components.BadgeTone
import id.parentguard.admin.ui.components.PgCard
import id.parentguard.admin.ui.components.PgErrorState
import id.parentguard.admin.ui.components.PgHeaderIconButton
import id.parentguard.admin.ui.components.PgListGroup
import id.parentguard.admin.ui.components.PgLoadingState
import id.parentguard.admin.ui.components.PgPageHeader
import id.parentguard.admin.ui.components.PgPrimaryButton
import id.parentguard.admin.ui.components.PgRowItem
import id.parentguard.admin.ui.components.StatusBadge
import id.parentguard.admin.ui.theme.PgTheme
import kotlinx.coroutines.launch

@Composable
fun OtaStatusScreen(
    prefs: SecurePrefs,
    onBack: () -> Unit,
    onSessionExpired: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val c = PgTheme.colors

    var data by remember { mutableStateOf<OtaStatusResponse?>(null) }
    var loading by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    fun loadOta() {
        loading = true
        errorMsg = null
        scope.launch {
            try {
                val res = ApiClient.create(prefs).getOtaStatus()
                if (res.code() == 401) {
                    onSessionExpired()
                    return@launch
                }
                if (res.isSuccessful && res.body() != null) {
                    data = res.body()
                } else {
                    errorMsg = "Gagal memuat status OTA (HTTP ${res.code()})."
                }
            } catch (e: Exception) {
                errorMsg = e.localizedMessage ?: "Periksa koneksi internet Anda."
            } finally {
                loading = false
            }
        }
    }

    LaunchedEffect(Unit) { loadOta() }

    Scaffold(
        containerColor = c.bg,
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            PgPageHeader(
                title = "Pembaruan Aplikasi",
                subtitle = "Status OTA perangkat anak",
                onBack = onBack,
                actions = {
                    PgHeaderIconButton(
                        icon = Icons.Rounded.Refresh,
                        contentDescription = "Muat ulang status OTA",
                        enabled = !loading,
                        onClick = { loadOta() },
                    )
                },
            )

            when {
                loading && data == null -> PgLoadingState("Memuat status OTA...")
                errorMsg != null && data == null -> PgErrorState(errorMsg!!, onRetry = { loadOta() })
                data != null -> {
                    val latest = data!!.latestRelease
                    val devices = data!!.devices

                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        item {
                            PgCard {
                                Column(modifier = Modifier.padding(16.dp)) {
                                    Text("Rilis APK Anak Terbaru", style = MaterialTheme.typography.titleMedium, color = c.text)
                                    Spacer(Modifier.height(6.dp))
                                    if (latest != null) {
                                        Text(
                                            text = "v${latest.versionName} (code ${latest.versionCode}) · channel ${latest.channel}",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = c.text,
                                        )
                                        if (!latest.notes.isNullOrBlank()) {
                                            Spacer(Modifier.height(4.dp))
                                            Text(
                                                text = latest.notes,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = c.textMuted,
                                            )
                                        }
                                    } else {
                                        Text(
                                            text = "Belum ada rilis APK di server.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = c.textMuted,
                                        )
                                    }
                                }
                            }
                        }

                        item {
                            PgPrimaryButton(
                                text = "Cek Pembaruan ke Semua HP",
                                loading = busy,
                                enabled = devices.isNotEmpty(),
                                onClick = {
                                    busy = true
                                    scope.launch {
                                        try {
                                            val res = ApiClient.create(prefs).checkAllUpdates()
                                            val body = res.body()
                                            val msg = if (res.isSuccessful && body != null) {
                                                "Perintah cek pembaruan dikirim ke ${body.dispatched}/${body.totalDevices} HP anak."
                                            } else {
                                                "Gagal mengirim perintah cek pembaruan."
                                            }
                                            snackbarHostState.showSnackbar(msg)
                                            loadOta()
                                        } finally {
                                            busy = false
                                        }
                                    }
                                },
                            )
                        }

                        if (devices.isNotEmpty()) {
                            item {
                                PgListGroup {
                                    devices.forEachIndexed { idx, d ->
                                        val isUpToDate = latest != null && (d.appVersionCode ?: 0) >= latest.versionCode
                                        val versionLabel = d.appVersionName?.let { "v$it (${d.appVersionCode ?: 0})" } ?: "Belum terlapor"
                                        PgRowItem(
                                            title = d.name,
                                            subtitle = d.otaMessage?.takeIf { it.isNotBlank() } ?: versionLabel,
                                            trailingContent = {
                                                StatusBadge(
                                                    label = when {
                                                        d.otaStatus == "failed" -> "Gagal"
                                                        isUpToDate -> "Terbaru"
                                                        latest != null -> "Perlu Update"
                                                        else -> versionLabel
                                                    },
                                                    tone = when {
                                                        d.otaStatus == "failed" -> BadgeTone.DANGER
                                                        isUpToDate -> BadgeTone.SUCCESS
                                                        else -> BadgeTone.WARNING
                                                    },
                                                )
                                            },
                                            showDivider = idx < devices.lastIndex,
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
