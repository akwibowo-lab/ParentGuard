package id.parentguard.admin.ui.screens.schedules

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import id.parentguard.admin.data.api.ApiClient
import id.parentguard.admin.data.local.SecurePrefs
import id.parentguard.admin.data.model.DowntimeDto
import id.parentguard.admin.data.model.StoreDowntimeRequest
import id.parentguard.admin.data.model.UpdateDowntimeRequest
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
import id.parentguard.admin.ui.components.PgSwitch
import id.parentguard.admin.ui.theme.PgTheme
import kotlinx.coroutines.launch

@Composable
fun DowntimeScreen(
    prefs: SecurePrefs,
    deviceId: Long,
    onBack: () -> Unit,
    onSessionExpired: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val c = PgTheme.colors

    var items by remember { mutableStateOf<List<DowntimeDto>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var showAddSheet by remember { mutableStateOf(false) }
    var deleteCandidate by remember { mutableStateOf<DowntimeDto?>(null) }

    fun loadDowntimes() {
        loading = true
        errorMsg = null
        scope.launch {
            try {
                val res = ApiClient.create(prefs).getDowntimes(deviceId)
                if (res.code() == 401) {
                    onSessionExpired()
                    return@launch
                }
                if (res.isSuccessful) {
                    items = res.body().orEmpty()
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

    LaunchedEffect(deviceId) { loadDowntimes() }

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
                title = "Jadwal Istirahat",
                subtitle = "Tidur & belajar",
                onBack = onBack,
                actions = {
                    PgHeaderIconButton(
                        icon = Icons.Rounded.Add,
                        contentDescription = "Tambah jadwal istirahat",
                        onClick = { showAddSheet = true },
                    )
                    PgHeaderIconButton(
                        icon = Icons.Rounded.Refresh,
                        contentDescription = "Muat ulang jadwal",
                        enabled = !loading,
                        onClick = { loadDowntimes() },
                    )
                },
            )

            when {
                loading && items.isEmpty() -> PgLoadingState("Memuat jadwal istirahat...")
                errorMsg != null && items.isEmpty() -> PgErrorState(errorMsg!!, onRetry = { loadDowntimes() })
                items.isEmpty() -> PgEmptyState(
                    icon = Icons.Rounded.Bedtime,
                    title = "Belum ada jadwal istirahat",
                    description = "Tambahkan jadwal tidur malam atau jam belajar agar HP anak terkunci otomatis pada jam tersebut.",
                    actionLabel = "Tambah jadwal",
                    onAction = { showAddSheet = true },
                )
                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                ) {
                    item {
                        PgListGroup {
                            items.forEachIndexed { idx, dt ->
                                var menuExpanded by remember { mutableStateOf(false) }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = dt.name,
                                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                            color = c.text,
                                        )
                                        Spacer(Modifier.height(2.dp))
                                        Text(
                                            text = "${dt.startTime} - ${dt.endTime} · ${formatDaysShort(dt.daysOfWeek)}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = c.textMuted,
                                        )
                                    }
                                    PgSwitch(
                                        checked = dt.isActive,
                                        enabled = !busy,
                                        contentDescription = "Aktifkan jadwal ${dt.name}",
                                        onCheckedChange = { active ->
                                            busy = true
                                            scope.launch {
                                                try {
                                                    val res = ApiClient.create(prefs).updateDowntime(
                                                        deviceId,
                                                        dt.id,
                                                        UpdateDowntimeRequest(isActive = active),
                                                    )
                                                    if (res.isSuccessful) loadDowntimes()
                                                } finally {
                                                    busy = false
                                                }
                                            }
                                        },
                                    )
                                    Box {
                                        IconButton(
                                            onClick = { menuExpanded = true },
                                            enabled = !busy,
                                            modifier = Modifier.defaultMinSize(minWidth = 44.dp, minHeight = 44.dp),
                                        ) {
                                            Icon(
                                                Icons.Rounded.MoreVert,
                                                contentDescription = "Opsi jadwal ${dt.name}",
                                                tint = c.textMuted,
                                            )
                                        }
                                        DropdownMenu(
                                            expanded = menuExpanded,
                                            onDismissRequest = { menuExpanded = false },
                                            containerColor = c.sheet,
                                        ) {
                                            DropdownMenuItem(
                                                text = {
                                                    Text(
                                                        "Hapus jadwal",
                                                        color = c.dangerText,
                                                        style = MaterialTheme.typography.bodyMedium,
                                                    )
                                                },
                                                onClick = {
                                                    menuExpanded = false
                                                    deleteCandidate = dt
                                                },
                                            )
                                        }
                                    }
                                }
                                if (idx < items.lastIndex) {
                                    HorizontalDivider(thickness = 1.dp, color = c.line)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddSheet) {
        AddScheduleSheet(
            title = "Tambah Jadwal",
            defaultName = "",
            defaultStart = "21:00",
            defaultEnd = "06:00",
            defaultDays = listOf(1, 2, 3, 4, 5, 6, 7),
            busy = busy,
            onDismiss = { showAddSheet = false },
            onSave = { name, start, end, days ->
                busy = true
                scope.launch {
                    try {
                        val res = ApiClient.create(prefs).storeDowntime(
                            deviceId,
                            StoreDowntimeRequest(
                                name = name,
                                startTime = start,
                                endTime = end,
                                daysOfWeek = days,
                                isActive = true,
                            ),
                        )
                        if (res.isSuccessful) {
                            showAddSheet = false
                            snackbarHostState.showSnackbar("Jadwal '$name' disimpan & disinkronkan.")
                            loadDowntimes()
                        } else {
                            snackbarHostState.showSnackbar("Gagal menyimpan jadwal (HTTP ${res.code()}).")
                        }
                    } finally {
                        busy = false
                    }
                }
            },
        )
    }

    deleteCandidate?.let { target ->
        PgBottomSheet(
            onDismissRequest = { deleteCandidate = null },
            title = "Hapus Jadwal?",
            subtitle = "Jadwal '${target.name}' (${target.startTime} - ${target.endTime}) akan dihapus permanen.",
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                PgGhostButton(
                    text = "Batal",
                    onClick = { deleteCandidate = null },
                    modifier = Modifier.weight(1f),
                )
                PgPrimaryButton(
                    text = "Hapus",
                    onClick = {
                        val id = target.id
                        deleteCandidate = null
                        busy = true
                        scope.launch {
                            try {
                                val res = ApiClient.create(prefs).deleteDowntime(deviceId, id)
                                if (res.isSuccessful) {
                                    snackbarHostState.showSnackbar("Jadwal dihapus.")
                                    loadDowntimes()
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

@Composable
fun AddScheduleSheet(
    title: String,
    defaultName: String,
    defaultStart: String,
    defaultEnd: String,
    defaultDays: List<Int>,
    busy: Boolean,
    onDismiss: () -> Unit,
    onSave: (name: String, start: String, end: String, days: List<Int>) -> Unit,
) {
    val c = PgTheme.colors
    var name by remember { mutableStateOf(defaultName) }
    var start by remember { mutableStateOf(defaultStart) }
    var end by remember { mutableStateOf(defaultEnd) }
    var days by remember { mutableStateOf(defaultDays) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val timeRegex = remember { Regex("^([01]\\d|2[0-3]):[0-5]\\d$") }
    val dayNames = listOf(1 to "Sen", 2 to "Sel", 3 to "Rab", 4 to "Kam", 5 to "Jum", 6 to "Sab", 7 to "Min")

    PgBottomSheet(
        onDismissRequest = onDismiss,
        title = title,
    ) {
        PgInputField(
            value = name,
            onValueChange = { name = it; errorMsg = null },
            placeholder = "Nama jadwal (mis. Tidur / Les)",
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PgInputField(
                value = start,
                onValueChange = { start = it; errorMsg = null },
                label = "Mulai",
                placeholder = "21:00",
                modifier = Modifier.weight(1f),
            )
            PgInputField(
                value = end,
                onValueChange = { end = it; errorMsg = null },
                label = "Selesai",
                placeholder = "06:00",
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            PgFilterChip(
                label = "Setiap hari",
                selected = days.sorted() == listOf(1, 2, 3, 4, 5, 6, 7),
                onClick = { days = listOf(1, 2, 3, 4, 5, 6, 7) },
            )
            PgFilterChip(
                label = "Sen-Jum",
                selected = days.sorted() == listOf(1, 2, 3, 4, 5),
                onClick = { days = listOf(1, 2, 3, 4, 5) },
            )
            PgFilterChip(
                label = "Sab-Min",
                selected = days.sorted() == listOf(6, 7),
                onClick = { days = listOf(6, 7) },
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            dayNames.forEach { (num, label) ->
                val selected = days.contains(num)
                PgFilterChip(
                    label = label,
                    selected = selected,
                    onClick = {
                        days = if (selected) days - num else (days + num).sorted()
                        errorMsg = null
                    },
                )
            }
        }
        if (!errorMsg.isNullOrBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(errorMsg!!, style = MaterialTheme.typography.bodySmall, color = c.dangerText)
        }
        Spacer(Modifier.height(18.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            PgGhostButton(
                text = "Batal",
                onClick = onDismiss,
                enabled = !busy,
                modifier = Modifier.weight(1f),
            )
            PgPrimaryButton(
                text = "Simpan",
                loading = busy,
                onClick = {
                    val cleanName = name.trim().ifBlank { "Jadwal" }
                    when {
                        !timeRegex.matches(start.trim()) || !timeRegex.matches(end.trim()) ->
                            errorMsg = "Format jam harus HH:mm (contoh 21:00)."
                        days.isEmpty() -> errorMsg = "Pilih minimal satu hari."
                        else -> onSave(cleanName, start.trim(), end.trim(), days.sorted())
                    }
                },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

fun formatDaysShort(days: List<Int>): String {
    val sorted = days.distinct().sorted()
    if (sorted.isEmpty() || sorted == listOf(1, 2, 3, 4, 5, 6, 7)) return "Setiap hari"
    if (sorted == listOf(1, 2, 3, 4, 5)) return "Sen-Jum"
    if (sorted == listOf(6, 7)) return "Sab-Min"
    val map = mapOf(1 to "Sen", 2 to "Sel", 3 to "Rab", 4 to "Kam", 5 to "Jum", 6 to "Sab", 7 to "Min")
    return sorted.mapNotNull { map[it] }.joinToString(", ")
}
