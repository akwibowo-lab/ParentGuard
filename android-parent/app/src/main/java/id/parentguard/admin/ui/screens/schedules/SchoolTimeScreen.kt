package id.parentguard.admin.ui.screens.schedules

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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.parentguard.admin.data.api.ApiClient
import id.parentguard.admin.data.local.SecurePrefs
import id.parentguard.admin.data.model.DowntimeDto
import id.parentguard.admin.data.model.InstalledAppPolicyDto
import id.parentguard.admin.data.model.SchoolTimeScheduleDto
import id.parentguard.admin.data.model.UpdateSchoolTimeRequest
import id.parentguard.admin.ui.components.BadgeTone
import id.parentguard.admin.ui.components.PgCard
import id.parentguard.admin.ui.components.PgErrorState
import id.parentguard.admin.ui.components.PgGhostButton
import id.parentguard.admin.ui.components.PgHeaderIconButton
import id.parentguard.admin.ui.components.PgInfoBanner
import id.parentguard.admin.ui.components.PgListGroup
import id.parentguard.admin.ui.components.PgLoadingState
import id.parentguard.admin.ui.components.PgPageHeader
import id.parentguard.admin.ui.components.PgPrimaryButton
import id.parentguard.admin.ui.components.PgRowItem
import id.parentguard.admin.ui.components.PgSectionLabel
import id.parentguard.admin.ui.components.PgSegmentedControl
import id.parentguard.admin.ui.components.PgSwitch
import id.parentguard.admin.ui.components.StatusBadge
import id.parentguard.admin.ui.theme.PgRadius
import id.parentguard.admin.ui.theme.PgTheme
import kotlinx.coroutines.launch

@Composable
fun SchoolTimeScreen(
    prefs: SecurePrefs,
    deviceId: Long,
    onBack: () -> Unit,
    onSessionExpired: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val c = PgTheme.colors

    var enabled by remember { mutableStateOf(false) }
    var activeNow by remember { mutableStateOf(false) }
    var mode by remember { mutableStateOf("full_lock") }
    var schedules by remember { mutableStateOf<List<SchoolTimeScheduleDto>>(emptyList()) }
    var whitelist by remember { mutableStateOf<Set<String>>(emptySet()) }
    var availableApps by remember { mutableStateOf<List<InstalledAppPolicyDto>>(emptyList()) }
    var downtimes by remember { mutableStateOf<List<DowntimeDto>>(emptyList()) }

    var loading by remember { mutableStateOf(true) }
    var saving by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var showAddSchedule by remember { mutableStateOf(false) }

    fun loadAll() {
        loading = true
        errorMsg = null
        scope.launch {
            try {
                val api = ApiClient.create(prefs)
                val stRes = api.getSchoolTime(deviceId)
                if (stRes.code() == 401) {
                    onSessionExpired()
                    return@launch
                }
                val appsRes = api.getApps(deviceId)
                val dtRes = runCatching { api.getDowntimes(deviceId) }.getOrNull()
                if (stRes.isSuccessful && stRes.body() != null) {
                    val cfg = stRes.body()!!.schoolTime
                    enabled = cfg.enabled
                    activeNow = stRes.body()!!.activeNow
                    mode = cfg.mode
                    schedules = cfg.schedules
                    whitelist = cfg.whitelistPackages.toSet()
                    availableApps = appsRes.body()?.apps.orEmpty().filter { it.status != "blocked" }
                    downtimes = dtRes?.body().orEmpty()
                } else {
                    errorMsg = "Gagal memuat pengaturan School Time (HTTP ${stRes.code()})."
                }
            } catch (e: Exception) {
                errorMsg = e.localizedMessage ?: "Periksa koneksi internet Anda."
            } finally {
                loading = false
            }
        }
    }

    fun saveConfig(
        nextEnabled: Boolean = enabled,
        nextMode: String = mode,
        nextSchedules: List<SchoolTimeScheduleDto> = schedules,
        nextWhitelist: Set<String> = whitelist,
    ) {
        saving = true
        scope.launch {
            try {
                val res = ApiClient.create(prefs).updateSchoolTime(
                    deviceId,
                    UpdateSchoolTimeRequest(
                        enabled = nextEnabled,
                        mode = nextMode,
                        schedules = nextSchedules,
                        whitelistPackages = nextWhitelist.toList(),
                    ),
                )
                if (res.isSuccessful && res.body() != null) {
                    val cfg = res.body()!!.schoolTime
                    enabled = cfg.enabled
                    mode = cfg.mode
                    schedules = cfg.schedules
                    whitelist = cfg.whitelistPackages.toSet()
                    snackbarHostState.showSnackbar("Pengaturan School Time disimpan & disinkronkan.")
                } else {
                    snackbarHostState.showSnackbar("Gagal menyimpan School Time (HTTP ${res.code()}).")
                }
            } catch (e: Exception) {
                snackbarHostState.showSnackbar("Kesalahan jaringan: ${e.localizedMessage ?: "coba lagi"}")
            } finally {
                saving = false
            }
        }
    }

    LaunchedEffect(deviceId) { loadAll() }

    Scaffold(
        containerColor = c.bg,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            if (!loading && errorMsg == null) {
                Surface(
                    color = c.bg,
                    tonalElevation = 0.dp,
                    shadowElevation = 0.dp,
                ) {
                    Column {
                        HorizontalDivider(thickness = 1.dp, color = c.line)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .navigationBarsPadding()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                        ) {
                            PgPrimaryButton(
                                text = "Simpan Pengaturan",
                                loading = saving,
                                onClick = { saveConfig() },
                            )
                        }
                    }
                }
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            PgPageHeader(
                title = "Jadwal",
                subtitle = "School Time & waktu istirahat",
                onBack = onBack,
                actions = {
                    PgHeaderIconButton(
                        icon = Icons.Outlined.Refresh,
                        contentDescription = "Muat ulang School Time",
                        enabled = !loading,
                        onClick = { loadAll() },
                    )
                },
            )

            when {
                loading -> PgLoadingState("Memuat pengaturan School Time...")
                errorMsg != null -> PgErrorState(errorMsg!!, onRetry = { loadAll() })
                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(20.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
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
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "School Time",
                                            fontSize = 17.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = c.text,
                                        )
                                        Text(
                                            text = "HP praktis terkunci, tanpa suara dan getar",
                                            fontSize = 13.sp,
                                            color = c.textMuted,
                                        )
                                    }
                                    PgSwitch(
                                        checked = enabled,
                                        enabled = !saving,
                                        contentDescription = "Aktifkan School Time",
                                        onCheckedChange = { enabled = it },
                                    )
                                }

                                PgInfoBanner(
                                    text = if (activeNow) {
                                        "School Time sedang berlangsung sekarang"
                                    } else {
                                        "Tidak sedang School Time · aktif setelah jadwal disimpan"
                                    },
                                    tone = if (activeNow) BadgeTone.WARNING else BadgeTone.NEUTRAL,
                                )

                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        text = "Mode",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = c.textMuted,
                                    )
                                    PgSegmentedControl(
                                        options = listOf("full_lock" to "Terkunci penuh", "whitelist" to "Whitelist"),
                                        selected = mode,
                                        onSelect = { mode = it },
                                    )
                                    Text(
                                        text = if (mode == "full_lock") {
                                            "Terkunci penuh: hanya telepon dan panggilan darurat. Panggilan masuk tetap bisa dijawab."
                                        } else {
                                            "Whitelist: hanya aplikasi yang dipilih di bawah yang dapat dibuka saat School Time."
                                        },
                                        fontSize = 12.sp,
                                        lineHeight = 18.sp,
                                        color = c.textMuted,
                                    )
                                }

                                if (activeNow) {
                                    PgGhostButton(
                                        text = "Akhiri School Time sekarang",
                                        danger = true,
                                        enabled = !saving,
                                        onClick = {
                                            saving = true
                                            scope.launch {
                                                try {
                                                    val res = ApiClient.create(prefs).endSchoolTimeNow(deviceId)
                                                    val msg = if (res.isSuccessful && res.body()?.sent == true) {
                                                        "Perintah akhiri School Time dikirim."
                                                    } else {
                                                        "Gagal mengirim perintah akhiri School Time."
                                                    }
                                                    snackbarHostState.showSnackbar(msg)
                                                    loadAll()
                                                } finally {
                                                    saving = false
                                                }
                                            }
                                        },
                                    )
                                }

                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.Top,
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Shield,
                                        contentDescription = null,
                                        tint = c.textMuted,
                                        modifier = Modifier
                                            .padding(top = 1.dp)
                                            .size(18.dp),
                                    )
                                    Text(
                                        text = "Jadwal tersimpan di HP dan berakhir otomatis walau server mati. Anak punya tombol Orang tua + PIN untuk mengakhiri sesi.",
                                        fontSize = 12.sp,
                                        lineHeight = 18.sp,
                                        color = c.textMuted,
                                    )
                                }
                            }
                        }
                    }

                    item {
                        PgListGroup {
                            if (schedules.isEmpty()) {
                                Text(
                                    text = "Belum ada jadwal jam sekolah. Tambahkan minimal satu jadwal.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = c.textMuted,
                                    modifier = Modifier.padding(16.dp),
                                )
                            } else {
                                schedules.forEachIndexed { idx, s ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 14.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = s.name,
                                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                                color = c.text,
                                            )
                                            Spacer(Modifier.height(2.dp))
                                            Text(
                                                text = "${s.startTime} - ${s.endTime} · ${formatDaysShort(s.daysOfWeek)}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = c.textMuted,
                                            )
                                        }
                                        Box(
                                            modifier = Modifier
                                                .defaultMinSize(minHeight = 36.dp)
                                                .clip(PgRadius.pillShape)
                                                .background(c.dangerBg)
                                                .clickable(role = Role.Button) {
                                                    schedules = schedules.filterIndexed { i, _ -> i != idx }
                                                }
                                                .padding(horizontal = 12.dp, vertical = 6.dp),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Text(
                                                text = "Hapus",
                                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                                color = c.dangerText,
                                            )
                                        }
                                    }
                                    HorizontalDivider(thickness = 1.dp, color = c.line)
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 52.dp)
                                    .clickable(role = Role.Button, onClick = { showAddSchedule = true })
                                    .padding(vertical = 14.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = "+ Tambah jadwal",
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                    color = c.onAccentSoft,
                                )
                            }
                        }
                    }

                    if (mode == "whitelist") {
                        item {
                            PgListGroup {
                                Column(modifier = Modifier.padding(16.dp)) {
                                    Text(
                                        text = "Aplikasi Diizinkan (${whitelist.size})",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = c.text,
                                    )
                                    Spacer(Modifier.height(8.dp))
                                    if (availableApps.isEmpty()) {
                                        Text(
                                            text = "Belum ada daftar aplikasi terpasang dari HP anak.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = c.textMuted,
                                        )
                                    } else {
                                        availableApps.take(40).forEach { app ->
                                            val checked = whitelist.contains(app.packageName)
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .heightIn(min = 48.dp)
                                                    .clickable {
                                                        whitelist = if (checked) whitelist - app.packageName else whitelist + app.packageName
                                                    },
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Checkbox(
                                                    checked = checked,
                                                    onCheckedChange = { isChecked ->
                                                        whitelist = if (isChecked) whitelist + app.packageName else whitelist - app.packageName
                                                    },
                                                    colors = CheckboxDefaults.colors(
                                                        checkedColor = c.accent,
                                                        checkmarkColor = c.onAccent,
                                                    ),
                                                )
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(app.name, style = MaterialTheme.typography.bodyMedium, color = c.text)
                                                    Text(
                                                        app.packageName,
                                                        style = MaterialTheme.typography.bodySmall,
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

                    if (downtimes.isNotEmpty()) {
                        item {
                            PgCard {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(20.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Text(
                                        text = "Waktu istirahat dan belajar",
                                        fontSize = 17.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = c.text,
                                    )
                                    downtimes.forEach { dt ->
                                        Surface(
                                            modifier = Modifier.fillMaxWidth(),
                                            shape = PgRadius.buttonShape,
                                            color = c.bg,
                                            border = BorderStroke(1.dp, c.line),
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
                                                        .size(40.dp)
                                                        .clip(RoundedCornerShape(12.dp))
                                                        .background(c.accentSoft),
                                                    contentAlignment = Alignment.Center,
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Outlined.Bedtime,
                                                        contentDescription = null,
                                                        tint = c.accent,
                                                        modifier = Modifier.size(20.dp),
                                                    )
                                                }
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = dt.name,
                                                        fontSize = 14.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = c.text,
                                                    )
                                                    Text(
                                                        text = "${dt.startTime} sampai ${dt.endTime}",
                                                        fontSize = 12.sp,
                                                        color = c.textMuted,
                                                    )
                                                }
                                                StatusBadge(
                                                    label = if (dt.isActive) "Aktif" else "Mati",
                                                    tone = if (dt.isActive) BadgeTone.SUCCESS else BadgeTone.NEUTRAL,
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

    if (showAddSchedule) {
        AddScheduleSheet(
            title = "Tambah Jadwal Sekolah",
            defaultName = "Jadwal ${schedules.size + 1}",
            defaultStart = "07:00",
            defaultEnd = "12:00",
            defaultDays = listOf(1, 2, 3, 4, 5),
            busy = saving,
            onDismiss = { showAddSchedule = false },
            onSave = { name, start, end, days ->
                schedules = schedules + SchoolTimeScheduleDto(
                    id = "st_${System.currentTimeMillis()}",
                    name = name,
                    startTime = start,
                    endTime = end,
                    daysOfWeek = days,
                )
                showAddSchedule = false
            },
        )
    }
}
