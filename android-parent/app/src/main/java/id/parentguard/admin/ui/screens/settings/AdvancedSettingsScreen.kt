package id.parentguard.admin.ui.screens.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import id.parentguard.admin.data.api.ApiClient
import id.parentguard.admin.data.local.SecurePrefs
import id.parentguard.admin.data.model.CommandRequest
import id.parentguard.admin.data.model.FrpConfigDto
import id.parentguard.admin.data.model.SetDnsRequest
import id.parentguard.admin.ui.components.PgBottomSheet
import id.parentguard.admin.ui.components.PgCard
import id.parentguard.admin.ui.components.PgErrorState
import id.parentguard.admin.ui.components.PgFilterChip
import id.parentguard.admin.ui.components.PgGhostButton
import id.parentguard.admin.ui.components.PgHeaderIconButton
import id.parentguard.admin.ui.components.PgInputField
import id.parentguard.admin.ui.components.PgListGroup
import id.parentguard.admin.ui.components.PgLoadingState
import id.parentguard.admin.ui.components.PgPageHeader
import id.parentguard.admin.ui.components.PgPrimaryButton
import id.parentguard.admin.ui.components.PgRowItem
import id.parentguard.admin.ui.components.PgSegmentedControl
import id.parentguard.admin.ui.components.PgSwitch
import id.parentguard.admin.ui.theme.PgRadius
import id.parentguard.admin.ui.theme.PgTheme
import kotlinx.coroutines.launch

@Composable
fun AdvancedSettingsScreen(
    prefs: SecurePrefs,
    deviceId: Long,
    onBack: () -> Unit,
    onOpenPairQr: () -> Unit,
    onDeviceDeleted: () -> Unit,
    onSessionExpired: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val c = PgTheme.colors

    var dnsPreset by remember { mutableStateOf("off") }
    var dnsHost by remember { mutableStateOf("") }
    var showMoreDns by remember { mutableStateOf(false) }

    var usbLockSelected by remember { mutableStateOf(true) }

    var frpEnabled by remember { mutableStateOf(false) }
    var frpAccounts by remember { mutableStateOf<List<String>>(emptyList()) }
    var frpInput by remember { mutableStateOf("") }

    var loading by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var confirmAction by remember { mutableStateOf<String?>(null) }

    val mainDnsSegments = remember {
        listOf(
            "off" to "Nonaktif",
            "cloudflare_family" to "Cloudflare",
            "adguard_family" to "AdGuard",
        )
    }
    val extraDnsPresets = remember {
        listOf(
            "cleanbrowsing_family" to "CleanBrowsing",
            "quad9" to "Quad9",
            "custom" to "Kustom",
        )
    }
    val hostToPreset = remember {
        mapOf(
            "family.cloudflare-dns.com" to "cloudflare_family",
            "security.cloudflare-dns.com" to "cloudflare_security",
            "family.adguard-dns.com" to "adguard_family",
            "dns.adguard-dns.com" to "adguard_default",
            "family-filter-dns.cleanbrowsing.org" to "cleanbrowsing_family",
            "dns.quad9.net" to "quad9",
        )
    }

    fun loadSettings() {
        loading = true
        errorMsg = null
        scope.launch {
            try {
                val api = ApiClient.create(prefs)
                val dnsRes = api.getDns(deviceId)
                if (dnsRes.code() == 401) {
                    onSessionExpired()
                    return@launch
                }
                val frpRes = api.getFrp(deviceId)
                if (dnsRes.isSuccessful && frpRes.isSuccessful) {
                    val dns = dnsRes.body()
                    if (dns?.dnsMode == "specified" && !dns.dnsHost.isNullOrBlank()) {
                        val mapped = hostToPreset[dns.dnsHost] ?: "custom"
                        dnsPreset = mapped
                        dnsHost = dns.dnsHost
                        if (mapped !in listOf("off", "cloudflare_family", "adguard_family")) {
                            showMoreDns = true
                        }
                    } else {
                        dnsPreset = "off"
                        dnsHost = ""
                    }
                    val frp = frpRes.body()?.frp
                    frpEnabled = frp?.enabled == true
                    frpAccounts = frp?.accounts.orEmpty()
                } else {
                    errorMsg = "Gagal memuat pengaturan lanjutan."
                }
            } catch (e: Exception) {
                errorMsg = e.localizedMessage ?: "Periksa koneksi internet Anda."
            } finally {
                loading = false
            }
        }
    }

    LaunchedEffect(deviceId) { loadSettings() }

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
                title = "Pengaturan Lanjutan",
                onBack = onBack,
                actions = {
                    PgHeaderIconButton(
                        icon = Icons.Rounded.Refresh,
                        contentDescription = "Muat ulang pengaturan lanjutan",
                        enabled = !loading,
                        onClick = { loadSettings() },
                    )
                },
            )

            when {
                loading -> PgLoadingState("Memuat pengaturan lanjutan...")
                errorMsg != null -> PgErrorState(errorMsg!!, onRetry = { loadSettings() })
                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    // 1. Filter DNS
                    item {
                        PgCard {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Text("Filter DNS", style = MaterialTheme.typography.titleMedium, color = c.text)
                                PgSegmentedControl(
                                    options = mainDnsSegments,
                                    selected = dnsPreset,
                                    onSelect = { dnsPreset = it },
                                )
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    extraDnsPresets.forEach { (key, label) ->
                                        PgFilterChip(
                                            label = label,
                                            selected = dnsPreset == key,
                                            onClick = { dnsPreset = key },
                                        )
                                    }
                                }
                                if (dnsPreset == "custom") {
                                    PgInputField(
                                        value = dnsHost,
                                        onValueChange = { dnsHost = it },
                                        label = "Host Private DNS (DoT)",
                                        placeholder = "family.cloudflare-dns.com",
                                    )
                                }
                                PgPrimaryButton(
                                    text = "Simpan Filter",
                                    loading = busy,
                                    onClick = {
                                        if (dnsPreset == "custom" && dnsHost.isBlank()) {
                                            scope.launch { snackbarHostState.showSnackbar("Host Private DNS wajib diisi.") }
                                            return@PgPrimaryButton
                                        }
                                        busy = true
                                        scope.launch {
                                            try {
                                                val res = ApiClient.create(prefs).setDns(
                                                    deviceId,
                                                    SetDnsRequest(
                                                        preset = dnsPreset,
                                                        dnsHost = if (dnsPreset == "custom") dnsHost.trim() else null,
                                                    ),
                                                )
                                                val msg = if (res.isSuccessful) {
                                                    "Filter DNS disimpan & dikirim ke HP anak."
                                                } else {
                                                    "Gagal menyimpan DNS (HTTP ${res.code()})."
                                                }
                                                snackbarHostState.showSnackbar(msg)
                                            } finally {
                                                busy = false
                                            }
                                        }
                                    },
                                )
                            }
                        }
                    }

                    // 2. USB Debugging
                    item {
                        PgCard {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Text("USB Debugging", style = MaterialTheme.typography.titleMedium, color = c.text)
                                PgSegmentedControl(
                                    options = listOf(true to "Kunci USB", false to "Buka USB"),
                                    selected = usbLockSelected,
                                    onSelect = { lock ->
                                        usbLockSelected = lock
                                        confirmAction = if (lock) "lock_usb" else "unlock_usb"
                                    },
                                )
                            }
                        }
                    }

                    // 3. Factory Reset Protection (FRP)
                    item {
                        PgCard {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = "Factory Reset Protection",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = c.text,
                                        modifier = Modifier.weight(1f),
                                    )
                                    PgSwitch(
                                        checked = frpEnabled,
                                        contentDescription = "Aktifkan Factory Reset Protection",
                                        onCheckedChange = { frpEnabled = it },
                                    )
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    PgInputField(
                                        value = frpInput,
                                        onValueChange = { frpInput = it },
                                        placeholder = "email-ortu@gmail.com",
                                        modifier = Modifier.weight(1f),
                                        trailingIcon = {
                                            IconButton(
                                                onClick = {
                                                    val clean = frpInput.trim().lowercase()
                                                    if (clean.isNotBlank() && !frpAccounts.contains(clean)) {
                                                        frpAccounts = frpAccounts + clean
                                                        frpInput = ""
                                                    }
                                                },
                                            ) {
                                                Icon(
                                                    Icons.Rounded.Add,
                                                    contentDescription = "Tambah akun Google",
                                                    tint = c.accent,
                                                )
                                            }
                                        },
                                    )
                                }
                                frpAccounts.forEach { acc ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .defaultMinSize(minHeight = 44.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(acc, style = MaterialTheme.typography.bodyMedium, color = c.text)
                                        Box(
                                            modifier = Modifier
                                                .size(44.dp)
                                                .clip(PgRadius.iconBoxShape)
                                                .clickable { frpAccounts = frpAccounts.filterNot { it == acc } },
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(
                                                Icons.Rounded.Close,
                                                contentDescription = "Hapus $acc",
                                                tint = c.textMuted,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                    }
                                }
                                PgPrimaryButton(
                                    text = "Simpan Kebijakan FRP",
                                    loading = busy,
                                    onClick = {
                                        if (frpEnabled && frpAccounts.isEmpty()) {
                                            scope.launch { snackbarHostState.showSnackbar("Tambahkan minimal 1 akun Google untuk mengaktifkan FRP.") }
                                            return@PgPrimaryButton
                                        }
                                        busy = true
                                        scope.launch {
                                            try {
                                                val res = ApiClient.create(prefs).updateFrp(
                                                    deviceId,
                                                    FrpConfigDto(enabled = frpEnabled, accounts = frpAccounts),
                                                )
                                                val msg = if (res.isSuccessful) {
                                                    "Kebijakan FRP disimpan & disinkronkan."
                                                } else {
                                                    "Gagal menyimpan FRP (HTTP ${res.code()})."
                                                }
                                                snackbarHostState.showSnackbar(msg)
                                            } finally {
                                                busy = false
                                            }
                                        }
                                    },
                                )
                            }
                        }
                    }

                    // 4. Pairing QR & Putus Hubungan
                    item {
                        PgListGroup {
                            PgRowItem(
                                title = "Hubungkan HP / Kode QR",
                                subtitle = "Kode sekali pakai berlaku 10 menit",
                                onClick = onOpenPairQr,
                            )
                            PgRowItem(
                                title = "Putus Hubungan",
                                titleColor = c.dangerText,
                                onClick = { confirmAction = "unpair" },
                            )
                            PgRowItem(
                                title = "Hapus Perangkat Permanen",
                                titleColor = c.dangerText,
                                showDivider = false,
                                onClick = { confirmAction = "delete" },
                            )
                        }
                    }
                }
            }
        }
    }

    when (confirmAction) {
        "lock_usb", "unlock_usb" -> {
            val isLock = confirmAction == "lock_usb"
            PgBottomSheet(
                onDismissRequest = { confirmAction = null },
                title = if (isLock) "Kunci USB Debugging?" else "Buka USB Debugging?",
                subtitle = if (isLock) {
                    "Mematikan USB debugging dan menyembunyikan Opsi Pengembang di HP anak."
                } else {
                    "Mengizinkan Opsi Pengembang dan USB Debugging (ADB) pada HP anak."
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
                        text = if (isLock) "Kunci" else "Buka",
                        onClick = {
                            confirmAction = null
                            busy = true
                            scope.launch {
                                try {
                                    val res = ApiClient.create(prefs).sendCommand(
                                        deviceId,
                                        CommandRequest(cmd = "set_usb_debugging", locked = isLock),
                                    )
                                    snackbarHostState.showSnackbar(
                                        if (res.isSuccessful && res.body()?.sent == true) {
                                            if (isLock) "Perintah kunci USB Debugging dikirim." else "Perintah buka USB Debugging dikirim."
                                        } else {
                                            "Gagal mengirim perintah USB Debugging."
                                        },
                                    )
                                } finally {
                                    busy = false
                                }
                            }
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
        "unpair" -> PgBottomSheet(
            onDismissRequest = { confirmAction = null },
            title = "Putus Hubungan HP Anak?",
            subtitle = "Token pairing akan dicabut dan HP anak harus dipasangkan ulang bila ingin dikelola kembali.",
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
                    text = "Ya, Putus",
                    onClick = {
                        confirmAction = null
                        busy = true
                        scope.launch {
                            try {
                                val res = ApiClient.create(prefs).unpairDevice(deviceId)
                                snackbarHostState.showSnackbar(
                                    if (res.isSuccessful) "Hubungan HP anak berhasil diputuskan." else "Gagal memutus hubungan.",
                                )
                            } finally {
                                busy = false
                            }
                        }
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }
        "delete" -> PgBottomSheet(
            onDismissRequest = { confirmAction = null },
            title = "Hapus Perangkat Permanen?",
            subtitle = "Semua riwayat lokasi, alert, dan aturan perangkat ini akan dihapus permanen.",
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
                    text = "Hapus Permanen",
                    onClick = {
                        confirmAction = null
                        busy = true
                        scope.launch {
                            try {
                                val res = ApiClient.create(prefs).deleteDevice(deviceId)
                                if (res.isSuccessful) {
                                    onDeviceDeleted()
                                } else {
                                    snackbarHostState.showSnackbar("Gagal menghapus perangkat (HTTP ${res.code()}).")
                                }
                            } finally {
                                busy = false
                            }
                        }
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}
