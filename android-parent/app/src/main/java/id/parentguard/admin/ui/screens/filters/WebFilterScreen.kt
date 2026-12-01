package id.parentguard.admin.ui.screens.filters

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.parentguard.admin.data.api.ApiClient
import id.parentguard.admin.data.local.SecurePrefs
import id.parentguard.admin.data.model.SetDnsRequest
import id.parentguard.admin.data.model.WebFilterConfigDto
import id.parentguard.admin.ui.components.BadgeTone
import id.parentguard.admin.ui.components.PgCard
import id.parentguard.admin.ui.components.PgErrorState
import id.parentguard.admin.ui.components.PgGhostButton
import id.parentguard.admin.ui.components.PgHeaderIconButton
import id.parentguard.admin.ui.components.PgInfoBanner
import id.parentguard.admin.ui.components.PgInputField
import id.parentguard.admin.ui.components.PgListGroup
import id.parentguard.admin.ui.components.PgLoadingState
import id.parentguard.admin.ui.components.PgPageHeader
import id.parentguard.admin.ui.components.PgPrimaryButton
import id.parentguard.admin.ui.components.PgRowItem
import id.parentguard.admin.ui.components.PgSegmentedControl
import id.parentguard.admin.ui.components.PgSwitch
import id.parentguard.admin.ui.components.StatusBadge
import id.parentguard.admin.ui.theme.PgRadius
import id.parentguard.admin.ui.theme.PgTheme
import kotlinx.coroutines.launch

@Composable
fun WebFilterScreen(
    prefs: SecurePrefs,
    deviceId: Long,
    onBack: () -> Unit,
    onSessionExpired: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val c = PgTheme.colors

    var mode by remember { mutableStateOf("off") }
    var domains by remember { mutableStateOf<List<String>>(emptyList()) }
    var domainInput by remember { mutableStateOf("") }
    var disableIncognito by remember { mutableStateOf(true) }
    var disableDoh by remember { mutableStateOf(true) }
    var forceSafeSearch by remember { mutableStateOf(false) }
    var suspendOtherBrowsers by remember { mutableStateOf(false) }
    var dnsPreset by remember { mutableStateOf("off") }

    var loading by remember { mutableStateOf(true) }
    var saving by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    fun loadFilter() {
        loading = true
        errorMsg = null
        scope.launch {
            try {
                val api = ApiClient.create(prefs)
                val res = api.getWebFilter(deviceId)
                if (res.code() == 401) {
                    onSessionExpired()
                    return@launch
                }
                val dnsRes = runCatching { api.getDns(deviceId) }.getOrNull()
                if (res.isSuccessful && res.body() != null) {
                    val wf = res.body()!!.webFilter
                    mode = wf.mode
                    domains = wf.domains
                    disableIncognito = wf.disableIncognito
                    disableDoh = wf.disableDoh
                    forceSafeSearch = wf.forceSafeSearch
                    suspendOtherBrowsers = wf.suspendOtherBrowsers
                    val host = dnsRes?.body()?.dnsHost?.lowercase().orEmpty()
                    dnsPreset = when {
                        host.contains("cloudflare") -> "cloudflare"
                        host.contains("adguard") -> "adguard"
                        host.contains("cleanbrowsing") -> "cleanbrowsing"
                        host.contains("quad9") -> "quad9"
                        else -> "off"
                    }
                } else {
                    errorMsg = "Gagal memuat filter situs web (HTTP ${res.code()})."
                }
            } catch (e: Exception) {
                errorMsg = e.localizedMessage ?: "Periksa koneksi internet Anda."
            } finally {
                loading = false
            }
        }
    }

    LaunchedEffect(deviceId) { loadFilter() }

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
                title = "Filter situs dan DNS",
                subtitle = "Kontrol domain Chrome & Private DNS",
                onBack = onBack,
                actions = {
                    PgHeaderIconButton(
                        icon = Icons.Outlined.Refresh,
                        contentDescription = "Muat ulang filter situs web",
                        enabled = !loading,
                        onClick = { loadFilter() },
                    )
                },
            )

            when {
                loading -> PgLoadingState("Memuat pengaturan filter web...")
                errorMsg != null -> PgErrorState(errorMsg!!, onRetry = { loadFilter() })
                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(20.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    item {
                        PgCard {
                            Column(
                                modifier = Modifier.padding(20.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = "Kunjungan situs",
                                        fontSize = 17.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = c.text,
                                    )
                                    StatusBadge(
                                        label = when (mode) {
                                            "block" -> "Blokir"
                                            "allow" -> "Whitelist"
                                            else -> "Nonaktif"
                                        },
                                        tone = if (mode == "off") BadgeTone.NEUTRAL else BadgeTone.SUCCESS,
                                    )
                                }
                                PgSegmentedControl(
                                    options = listOf("off" to "Nonaktif", "block" to "Blokir daftar", "allow" to "Whitelist saja"),
                                    selected = mode,
                                    onSelect = { mode = it },
                                )
                                Text(
                                    text = "Blokir: domain di daftar tidak bisa dibuka. Whitelist: hanya domain di daftar yang bisa dibuka, sisanya ditolak.",
                                    fontSize = 12.sp,
                                    lineHeight = 18.sp,
                                    color = c.textMuted,
                                )

                                if (mode != "off") {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        PgInputField(
                                            value = domainInput,
                                            onValueChange = { domainInput = it },
                                            placeholder = "contoh.com (subdomain ikut)",
                                            modifier = Modifier.weight(1f),
                                        )
                                        Button(
                                            onClick = {
                                                val clean = domainInput.trim().lowercase()
                                                    .removePrefix("https://")
                                                    .removePrefix("http://")
                                                    .substringBefore("/")
                                                if (clean.contains(".") && !domains.contains(clean)) {
                                                    domains = domains + clean
                                                    domainInput = ""
                                                }
                                            },
                                            modifier = Modifier.height(48.dp),
                                            shape = PgRadius.inputShape,
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = c.accent,
                                                contentColor = c.onAccent,
                                            ),
                                            elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp, 0.dp),
                                        ) {
                                            Text("Tambah", fontWeight = FontWeight.SemiBold)
                                        }
                                    }

                                    if (mode == "allow") {
                                        PgGhostButton(
                                            text = "Tambahkan Situs Belajar Esensial",
                                            onClick = {
                                                val essentials = listOf(
                                                    "google.com",
                                                    "classroom.google.com",
                                                    "wikipedia.org",
                                                    "kemdikbud.go.id",
                                                )
                                                domains = (domains + essentials).distinct()
                                            },
                                        )
                                    }

                                    domains.forEachIndexed { idx, d ->
                                        if (idx > 0) {
                                            HorizontalDivider(thickness = 1.dp, color = c.line)
                                        }
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .defaultMinSize(minHeight = 48.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text(d, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = c.text)
                                            Box(
                                                modifier = Modifier
                                                    .size(44.dp)
                                                    .clip(PgRadius.iconBoxShape)
                                                    .clickable { domains = domains.filterNot { it == d } },
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Icon(
                                                    Icons.Outlined.Close,
                                                    contentDescription = "Hapus $d",
                                                    tint = c.textMuted,
                                                    modifier = Modifier.size(18.dp),
                                                )
                                            }
                                        }
                                    }

                                    Text(
                                        text = "${domains.size} domain dalam daftar",
                                        fontSize = 12.sp,
                                        color = c.textMuted,
                                    )
                                }
                            }
                        }
                    }

                    if (mode != "off") {
                        item {
                            PgListGroup {
                                PgRowItem(
                                    title = "Matikan mode incognito",
                                    subtitle = "Chrome tidak bisa membuka tab penyamaran",
                                    trailingContent = {
                                        PgSwitch(
                                            checked = disableIncognito,
                                            contentDescription = "Matikan mode incognito",
                                            onCheckedChange = { disableIncognito = it },
                                        )
                                    },
                                )
                                PgRowItem(
                                    title = "Paksa SafeSearch",
                                    subtitle = "Hasil pencarian disaring",
                                    trailingContent = {
                                        PgSwitch(
                                            checked = forceSafeSearch,
                                            contentDescription = "Paksa SafeSearch",
                                            onCheckedChange = { forceSafeSearch = it },
                                        )
                                    },
                                )
                                PgRowItem(
                                    title = "Matikan DNS-over-HTTPS Chrome",
                                    subtitle = "Agar filter DNS tidak dilewati",
                                    trailingContent = {
                                        PgSwitch(
                                            checked = disableDoh,
                                            contentDescription = "Matikan DNS-over-HTTPS Chrome",
                                            onCheckedChange = { disableDoh = it },
                                        )
                                    },
                                )
                                PgRowItem(
                                    title = "Suspend browser lain",
                                    subtitle = "Mis. Samsung Internet; agar filter tetap berlaku",
                                    trailingContent = {
                                        PgSwitch(
                                            checked = suspendOtherBrowsers,
                                            contentDescription = "Suspend browser lain",
                                            onCheckedChange = { suspendOtherBrowsers = it },
                                        )
                                    },
                                    showDivider = false,
                                )
                            }
                        }
                    }

                    item {
                        PgInfoBanner(
                            text = "Filter ini hanya berlaku di Chrome. Browser di dalam aplikasi lain (WebView) dan aplikasi yang memakai jaringan sendiri tidak tercakup.",
                            tone = BadgeTone.WARNING,
                            icon = Icons.Outlined.Info,
                        )
                    }

                    item {
                        PgCard {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(20.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = "Filter DNS",
                                        fontSize = 17.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = c.text,
                                    )
                                    Text(
                                        text = "Private DNS",
                                        fontSize = 12.sp,
                                        color = c.textMuted,
                                    )
                                }
                                val dnsOptions = listOf(
                                    Triple("off", "Otomatis", "Bawaan jaringan, tanpa filter tambahan"),
                                    Triple("cloudflare", "Cloudflare", "Cepat dan privat (family.cloudflare-dns.com)"),
                                    Triple("adguard", "AdGuard", "Blokir iklan dan pelacak (family.adguard-dns.com)"),
                                    Triple("cleanbrowsing", "CleanBrowsing", "Filter konten dewasa"),
                                    Triple("quad9", "Quad9", "Blokir domain berbahaya"),
                                )
                                dnsOptions.forEach { (key, title, sub) ->
                                    val selected = dnsPreset == key
                                    Surface(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(PgRadius.buttonShape)
                                            .clickable(enabled = !saving) {
                                                dnsPreset = key
                                                scope.launch {
                                                    val res = runCatching {
                                                        ApiClient.create(prefs).setDns(deviceId, SetDnsRequest(preset = key))
                                                    }.getOrNull()
                                                    if (res?.isSuccessful == true) {
                                                        snackbarHostState.showSnackbar("Private DNS diatur ke $title.")
                                                    }
                                                }
                                            },
                                        shape = PgRadius.buttonShape,
                                        color = if (selected) c.accentSoft else c.surface,
                                        border = BorderStroke(1.dp, if (selected) c.accent else c.line),
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 14.dp, vertical = 12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(20.dp)
                                                    .clip(CircleShape)
                                                    .border(2.dp, if (selected) c.accent else c.textMuted, CircleShape),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                if (selected) {
                                                    Box(
                                                        modifier = Modifier
                                                            .size(10.dp)
                                                            .clip(CircleShape)
                                                            .background(c.accent),
                                                    )
                                                }
                                            }
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = c.text)
                                                Text(sub, fontSize = 12.sp, color = c.textMuted)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    item {
                        PgPrimaryButton(
                            text = "Simpan Filter Situs Web",
                            loading = saving,
                            onClick = {
                                saving = true
                                scope.launch {
                                    try {
                                        val res = ApiClient.create(prefs).updateWebFilter(
                                            deviceId,
                                            WebFilterConfigDto(
                                                mode = mode,
                                                domains = domains,
                                                disableIncognito = disableIncognito,
                                                disableDoh = disableDoh,
                                                forceSafeSearch = forceSafeSearch,
                                                suspendOtherBrowsers = suspendOtherBrowsers,
                                            ),
                                        )
                                        if (res.isSuccessful && res.body() != null) {
                                            domains = res.body()!!.webFilter.domains
                                            snackbarHostState.showSnackbar("Filter situs web disimpan & disinkronkan.")
                                        } else {
                                            snackbarHostState.showSnackbar("Gagal menyimpan filter (HTTP ${res.code()}).")
                                        }
                                    } finally {
                                        saving = false
                                    }
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}
