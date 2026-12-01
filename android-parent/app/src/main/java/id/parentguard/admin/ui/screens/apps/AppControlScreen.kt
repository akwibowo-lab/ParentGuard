package id.parentguard.admin.ui.screens.apps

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
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.Search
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.parentguard.admin.data.api.ApiClient
import id.parentguard.admin.data.local.SecurePrefs
import id.parentguard.admin.data.model.InstalledAppPolicyDto
import id.parentguard.admin.data.model.SetAppPolicyRequest
import id.parentguard.admin.ui.components.BadgeTone
import id.parentguard.admin.ui.components.PgBottomSheet
import id.parentguard.admin.ui.components.PgEmptyState
import id.parentguard.admin.ui.components.PgErrorState
import id.parentguard.admin.ui.components.PgFilterChip
import id.parentguard.admin.ui.components.PgGhostButton
import id.parentguard.admin.ui.components.PgHeaderIconButton
import id.parentguard.admin.ui.components.PgInputField
import id.parentguard.admin.ui.components.PgListGroup
import id.parentguard.admin.ui.components.PgLoadingState
import id.parentguard.admin.ui.components.PgPageHeader
import id.parentguard.admin.ui.components.PgPrimaryButton
import id.parentguard.admin.ui.components.PgSegmentedControl
import id.parentguard.admin.ui.components.StatusBadge
import id.parentguard.admin.ui.theme.PgTheme
import kotlinx.coroutines.launch

@Composable
fun AppControlScreen(
    prefs: SecurePrefs,
    deviceId: Long,
    onBack: () -> Unit,
    onSessionExpired: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val c = PgTheme.colors

    var apps by remember { mutableStateOf<List<InstalledAppPolicyDto>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    var searchQuery by remember { mutableStateOf("") }
    var filterStatus by remember { mutableStateOf("all") }
    var selectedApp by remember { mutableStateOf<InstalledAppPolicyDto?>(null) }
    var uninstallCandidate by remember { mutableStateOf<InstalledAppPolicyDto?>(null) }

    fun loadApps() {
        loading = true
        errorMsg = null
        scope.launch {
            try {
                val res = ApiClient.create(prefs).getApps(deviceId)
                if (res.code() == 401) {
                    onSessionExpired()
                    return@launch
                }
                if (res.isSuccessful) {
                    apps = res.body()?.apps.orEmpty()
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

    LaunchedEffect(deviceId) { loadApps() }

    val filteredApps = remember(apps, searchQuery, filterStatus) {
        val q = searchQuery.trim().lowercase()
        apps.filter { app ->
            val matchStatus = filterStatus == "all" || app.status == filterStatus
            val matchQuery = q.isBlank() ||
                app.name.lowercase().contains(q) ||
                app.packageName.lowercase().contains(q)
            matchStatus && matchQuery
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
            PgPageHeader(
                title = "Aplikasi",
                subtitle = if (apps.isNotEmpty()) "${apps.size} aplikasi terpasang" else "Atur batas & blokir aplikasi",
                onBack = onBack,
                actions = {
                    PgHeaderIconButton(
                        icon = Icons.Outlined.Refresh,
                        contentDescription = "Muat ulang aplikasi",
                        enabled = !loading,
                        onClick = { loadApps() },
                    )
                },
            )

            when {
                loading && apps.isEmpty() -> PgLoadingState("Memuat daftar aplikasi HP anak...")
                errorMsg != null && apps.isEmpty() -> PgErrorState(message = errorMsg!!, onRetry = { loadApps() })
                apps.isEmpty() -> PgEmptyState(
                    icon = Icons.Outlined.Apps,
                    title = "Daftar aplikasi belum tersedia",
                    description = "HP anak belum mengirim daftar aplikasi terpasang. Tekan Sync Aturan di halaman beranda perangkat.",
                    actionLabel = "Muat ulang",
                    onAction = { loadApps() },
                )
                else -> Column(modifier = Modifier.fillMaxSize()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        PgInputField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = "Cari nama atau nama paket",
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Outlined.Search,
                                    contentDescription = null,
                                    tint = c.textMuted,
                                )
                            },
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            val counts = mapOf(
                                "all" to apps.size,
                                "limit" to apps.count { it.status == "limit" },
                                "blocked" to apps.count { it.status == "blocked" },
                                "free" to apps.count { it.status == "free" },
                            )
                            listOf(
                                "all" to "Semua ${counts["all"]}",
                                "limit" to "Dibatasi ${counts["limit"]}",
                                "blocked" to "Diblokir ${counts["blocked"]}",
                                "free" to "Bebas ${counts["free"]}",
                            ).forEach { (key, label) ->
                                PgFilterChip(
                                    label = label,
                                    selected = filterStatus == key,
                                    onClick = { filterStatus = key },
                                )
                            }
                        }
                    }

                    if (filteredApps.isEmpty()) {
                        PgEmptyState(
                            icon = Icons.Outlined.Search,
                            title = "Tidak ada aplikasi cocok",
                            description = "Ubah kata kunci pencarian atau pilih filter status lain.",
                            actionLabel = "Reset filter",
                            onAction = {
                                searchQuery = ""
                                filterStatus = "all"
                            },
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        ) {
                            item {
                                PgListGroup {
                                    filteredApps.forEachIndexed { idx, app ->
                                        AppPolicyRow(
                                            app = app,
                                            showDivider = idx < filteredApps.lastIndex,
                                            onClick = { selectedApp = app },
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

    selectedApp?.let { app ->
        AppPolicyBottomSheet(
            app = app,
            busy = busy,
            onDismiss = { selectedApp = null },
            onSave = { status, minutes, weekendMinutes ->
                busy = true
                scope.launch {
                    try {
                        val res = ApiClient.create(prefs).setAppPolicy(
                            deviceId,
                            app.packageName,
                            SetAppPolicyRequest(
                                status = status,
                                dailyLimitMinutes = if (status == "limit") minutes else null,
                                weekendLimitMinutes = if (status == "limit") weekendMinutes else null,
                            ),
                        )
                        if (res.isSuccessful) {
                            selectedApp = null
                            snackbarHostState.showSnackbar("Kebijakan '${app.name}' diperbarui.")
                            loadApps()
                        } else {
                            snackbarHostState.showSnackbar("Gagal menyimpan kebijakan (HTTP ${res.code()}).")
                        }
                    } finally {
                        busy = false
                    }
                }
            },
            onRequestUninstall = {
                selectedApp = null
                uninstallCandidate = app
            },
        )
    }

    uninstallCandidate?.let { app ->
        PgBottomSheet(
            onDismissRequest = { uninstallCandidate = null },
            title = "Uninstall ${app.name}?",
            subtitle = "Perintah uninstall jarak jauh akan dikirim untuk paket ${app.packageName}. Tindakan ini tidak dapat dibatalkan.",
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                PgGhostButton(
                    text = "Batal",
                    onClick = { uninstallCandidate = null },
                    modifier = Modifier.weight(1f),
                )
                PgPrimaryButton(
                    text = "Uninstall",
                    onClick = {
                        val pkg = app.packageName
                        val appName = app.name
                        uninstallCandidate = null
                        busy = true
                        scope.launch {
                            try {
                                val res = ApiClient.create(prefs).uninstallApp(deviceId, pkg)
                                val msg = if (res.isSuccessful) {
                                    "Perintah uninstall '$appName' dikirim ke HP anak."
                                } else {
                                    "Aplikasi tidak dapat di-uninstall (HTTP ${res.code()})."
                                }
                                snackbarHostState.showSnackbar(msg)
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

@Composable
private fun AppPolicyRow(
    app: InstalledAppPolicyDto,
    showDivider: Boolean,
    onClick: () -> Unit,
) {
    val c = PgTheme.colors
    val usedMin = app.usedSecondsToday / 60
    val (badgeText, badgeTone) = when (app.status) {
        "blocked" -> "Diblokir" to BadgeTone.DANGER
        "limit" -> "Batas ${app.dailyLimitMinutes ?: 60}m" to BadgeTone.WARNING
        else -> "Bebas" to BadgeTone.NEUTRAL
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 68.dp)
                .clickable(onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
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
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = app.name,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = c.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = buildString {
                        append(app.packageName)
                        if (app.status == "limit") {
                            append(" · Batas ${app.dailyLimitMinutes ?: 60} mnt")
                            app.weekendLimitMinutes?.let { wk ->
                                append(" (akhir pekan $wk mnt)")
                            }
                        }
                        if (usedMin > 0) append(" · Terpakai ${usedMin} mnt")
                    },
                    fontSize = 12.sp,
                    color = c.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(10.dp))
            StatusBadge(badgeText, badgeTone)
        }
        if (showDivider) {
            HorizontalDivider(thickness = 1.dp, color = c.line)
        }
    }
}

@Composable
private fun AppPolicyBottomSheet(
    app: InstalledAppPolicyDto,
    busy: Boolean,
    onDismiss: () -> Unit,
    onSave: (status: String, dailyLimitMinutes: Int, weekendLimitMinutes: Int?) -> Unit,
    onRequestUninstall: () -> Unit,
) {
    val c = PgTheme.colors
    var status by remember { mutableStateOf(app.status) }
    var minutes by remember { mutableStateOf((app.dailyLimitMinutes ?: 60).toString()) }
    var weekendMinutes by remember { mutableStateOf(app.weekendLimitMinutes?.toString().orEmpty()) }
    var errorText by remember { mutableStateOf<String?>(null) }

    PgBottomSheet(
        onDismissRequest = onDismiss,
        title = app.name,
        subtitle = app.packageName,
    ) {
        Text(
            text = "Kebijakan (satu per aplikasi)",
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = c.textMuted,
        )
        Spacer(Modifier.height(8.dp))
        PgSegmentedControl(
            options = listOf("free" to "Bebas", "limit" to "Batas waktu", "blocked" to "Diblokir"),
            selected = status,
            onSelect = { status = it; errorText = null },
        )

        if (status == "limit") {
            val limitInt = (minutes.toIntOrNull() ?: 60).coerceIn(1, 1440)
            val usedMin = app.usedSecondsToday / 60
            val remMin = (limitInt - usedMin).coerceAtLeast(0)
            val progress = (usedMin.toFloat() / limitInt.toFloat()).coerceIn(0f, 1f)

            Spacer(Modifier.height(14.dp))
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = c.surface,
                border = BorderStroke(1.dp, c.line),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Batas harian",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = c.text,
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 8.dp),
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Surface(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .clickable {
                                        val next = (limitInt - 5).coerceAtLeast(5)
                                        minutes = next.toString()
                                        errorText = null
                                    },
                                shape = CircleShape,
                                color = c.surface,
                                border = BorderStroke(1.dp, c.line),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Outlined.Remove,
                                        contentDescription = "Kurangi 5 menit",
                                        tint = c.text,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                            Text(
                                text = "$limitInt mnt",
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                color = c.text,
                                modifier = Modifier.padding(horizontal = 8.dp),
                            )
                            Surface(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .clickable {
                                        val next = (limitInt + 5).coerceAtMost(1440)
                                        minutes = next.toString()
                                        errorText = null
                                    },
                                shape = CircleShape,
                                color = c.surface,
                                border = BorderStroke(1.dp, c.line),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Outlined.Add,
                                        contentDescription = "Tambah 5 menit",
                                        tint = c.text,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("Terpakai $usedMin mnt", fontSize = 13.sp, color = c.textMuted)
                        Text("Sisa $remMin mnt", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = c.text)
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(c.keyBg),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(progress.coerceAtLeast(0.02f))
                                .height(8.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(c.accent),
                        )
                    }

                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        listOf(15, 30, 45, 60, 120).forEach { preset ->
                            PgFilterChip(
                                label = "${preset}m",
                                selected = minutes == preset.toString(),
                                onClick = { minutes = preset.toString(); errorText = null },
                            )
                        }
                    }
                    PgInputField(
                        value = minutes,
                        onValueChange = { if (it.all(Char::isDigit)) { minutes = it; errorText = null } },
                        label = "Atau ketik menit (1–1440)",
                        placeholder = "60",
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    )
                    PgInputField(
                        value = weekendMinutes,
                        onValueChange = { if (it.all(Char::isDigit)) { weekendMinutes = it; errorText = null } },
                        label = "Batas akhir pekan · Sabtu–Minggu (opsional)",
                        placeholder = "Kosongkan = sama dengan hari biasa",
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))
        Text(
            text = "Memilih Diblokir menonaktifkan batas waktu. Batas disimpan dan dipulihkan jika blokir dibuka lagi.",
            fontSize = 12.sp,
            lineHeight = 18.sp,
            color = c.textMuted,
        )

        if (!errorText.isNullOrBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(errorText!!, style = MaterialTheme.typography.bodySmall, color = c.dangerText)
        }

        Spacer(Modifier.height(16.dp))
        PgPrimaryButton(
            text = "Terapkan ke HP",
            loading = busy,
            onClick = {
                val m = minutes.toIntOrNull() ?: 0
                if (status == "limit" && m !in 1..1440) {
                    errorText = "Masukkan batas waktu antara 1 hingga 1440 menit."
                    return@PgPrimaryButton
                }
                val wk = if (weekendMinutes.isBlank()) null else weekendMinutes.toIntOrNull()
                if (status == "limit" && weekendMinutes.isNotBlank() && (wk == null || wk !in 1..1440)) {
                    errorText = "Batas akhir pekan harus antara 1 hingga 1440 menit."
                    return@PgPrimaryButton
                }
                onSave(status, if (m > 0) m else 60, wk)
            },
        )

        if (!app.isSystem && app.packageName != "id.parentguard") {
            Spacer(Modifier.height(10.dp))
            PgGhostButton(
                text = "Uninstall dari HP anak",
                danger = true,
                enabled = !busy,
                onClick = onRequestUninstall,
            )
        }
    }
}
