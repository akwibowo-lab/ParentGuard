package id.parentguard.admin.ui.screens.settings

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import id.parentguard.admin.BuildConfig
import id.parentguard.admin.data.api.ApiClient
import id.parentguard.admin.data.local.SecurePrefs
import id.parentguard.admin.data.local.ThemeMode
import id.parentguard.admin.data.model.AdminAppReleaseResponse
import id.parentguard.admin.data.model.LogoutRequest
import id.parentguard.admin.util.AdminAppUpdater
import id.parentguard.admin.util.AdminUpdateCheckResult
import id.parentguard.admin.ui.components.BadgeTone
import id.parentguard.admin.ui.components.PgBottomSheet
import id.parentguard.admin.ui.components.PgCard
import id.parentguard.admin.ui.components.PgGhostButton
import id.parentguard.admin.ui.components.PgInfoBanner
import id.parentguard.admin.ui.components.PgInputField
import id.parentguard.admin.ui.components.PgListGroup
import id.parentguard.admin.ui.components.PgPageHeader
import id.parentguard.admin.ui.components.PgPrimaryButton
import id.parentguard.admin.ui.components.PgRowItem
import id.parentguard.admin.ui.components.PgSectionLabel
import id.parentguard.admin.ui.components.PgSegmentedControl
import id.parentguard.admin.ui.components.PgSwitch
import id.parentguard.admin.ui.theme.PgTheme
import kotlinx.coroutines.launch

@Composable
fun AccountSettingsScreen(
    prefs: SecurePrefs,
    currentTheme: ThemeMode,
    onThemeChanged: (ThemeMode) -> Unit,
    onOpenOta: () -> Unit,
    onLoggedOut: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var biometricEnabled by remember { mutableStateOf(prefs.biometricLockEnabled) }
    var hasLocalPin by remember { mutableStateOf(prefs.hasAppLockPin()) }
    var showPinSheet by remember { mutableStateOf(false) }
    var pendingEnableBiometric by remember { mutableStateOf(false) }
    var newPin by remember { mutableStateOf("") }
    var pinError by remember { mutableStateOf<String?>(null) }
    var loggingOut by remember { mutableStateOf(false) }
    var checkingAdminUpdate by remember { mutableStateOf(false) }
    var downloadingAdminUpdate by remember { mutableStateOf(false) }
    var adminUpdateStatus by remember { mutableStateOf<String?>(null) }
    var availableAdminRelease by remember { mutableStateOf<AdminAppReleaseResponse?>(null) }

    val c = PgTheme.colors
    val displayName = prefs.userName.ifBlank { "Akun Orang Tua" }
    val initials = displayName
        .split(" ")
        .filter { it.isNotBlank() }
        .take(2)
        .joinToString("") { it.first().uppercase() }
        .ifBlank { "PG" }

    Column(modifier = Modifier.fillMaxSize()) {
        PgPageHeader(title = "Akun")

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item {
                PgCard {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(56.dp)
                                .clip(CircleShape)
                                .background(c.accentSoft),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = initials,
                                style = MaterialTheme.typography.titleMedium,
                                color = c.accent,
                            )
                        }
                        Spacer(Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = displayName,
                                style = MaterialTheme.typography.titleMedium,
                                color = c.text,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = prefs.userEmail.ifBlank { "Terhubung ke ${prefs.baseUrl}" },
                                style = MaterialTheme.typography.bodySmall,
                                color = c.textMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            item {
                PgCard {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "Tampilan",
                            style = MaterialTheme.typography.titleMedium,
                            color = c.text,
                        )
                        PgSegmentedControl(
                            options = ThemeMode.entries.map { it to it.label },
                            selected = currentTheme,
                            onSelect = onThemeChanged,
                        )
                    }
                }
            }

            item {
                PgListGroup {
                    PgRowItem(
                        title = "Kunci Biometrik + PIN",
                        subtitle = "Sidik jari atau wajah, cadangan PIN 6 digit",
                        trailingContent = {
                            PgSwitch(
                                checked = biometricEnabled,
                                contentDescription = "Aktifkan Kunci Biometrik dan PIN",
                                onCheckedChange = { enable ->
                                    if (enable && !hasLocalPin) {
                                        pendingEnableBiometric = true
                                        newPin = ""
                                        pinError = null
                                        showPinSheet = true
                                    } else {
                                        biometricEnabled = enable
                                        prefs.biometricLockEnabled = enable
                                    }
                                },
                            )
                        },
                    )
                    PgRowItem(
                        title = if (hasLocalPin) "Ubah / Hapus PIN Lokal" else "Atur PIN Lokal (6 digit)",
                        subtitle = if (hasLocalPin) "PIN lokal aktif sebagai cadangan biometrik" else "Wajib diatur untuk mengaktifkan kunci biometrik",
                        onClick = {
                            pendingEnableBiometric = false
                            newPin = ""
                            pinError = null
                            showPinSheet = true
                        },
                    )
                    PgRowItem(
                        title = "Pembaruan Aplikasi Anak (OTA)",
                        subtitle = "Pantau versi & cek update ke HP anak",
                        onClick = onOpenOta,
                    )
                    PgRowItem(
                        title = "Server API",
                        subtitle = prefs.baseUrl.removePrefix("https://").removePrefix("http://"),
                    )
                    PgRowItem(
                        title = "Pembaruan Aplikasi Admin",
                        subtitle = when {
                            downloadingAdminUpdate -> "Mengunduh pembaruan..."
                            checkingAdminUpdate -> "Memeriksa pembaruan..."
                            !adminUpdateStatus.isNullOrBlank() -> adminUpdateStatus
                            else -> "Ketuk untuk cek pembaruan aplikasi ini"
                        },
                        trailingText = "v${BuildConfig.VERSION_NAME}",
                        showDivider = false,
                        onClick = if (checkingAdminUpdate || downloadingAdminUpdate) null else {
                            {
                                checkingAdminUpdate = true
                                adminUpdateStatus = null
                                scope.launch {
                                    when (val res = AdminAppUpdater.checkForUpdate(prefs)) {
                                        is AdminUpdateCheckResult.UpdateAvailable -> {
                                            availableAdminRelease = res.release
                                            adminUpdateStatus = "Versi v${res.release.versionName ?: res.release.versionCode} tersedia"
                                        }
                                        AdminUpdateCheckResult.UpToDate -> {
                                            adminUpdateStatus = "Aplikasi sudah versi terbaru"
                                        }
                                        is AdminUpdateCheckResult.Error -> {
                                            adminUpdateStatus = res.message
                                        }
                                    }
                                    checkingAdminUpdate = false
                                }
                            }
                        },
                    )
                }
            }

            item {
                PgInfoBanner(
                    text = "Ubah password, PIN Web, TOTP 2FA, kode pemulihan, sesi aktif, dan notifikasi Email/push tersedia di panel web ParentGuard.",
                    tone = BadgeTone.NEUTRAL,
                )
            }

            item {
                PgGhostButton(
                    text = if (loggingOut) "Keluar..." else "Keluar",
                    danger = true,
                    enabled = !loggingOut,
                    onClick = {
                        loggingOut = true
                        scope.launch {
                            runCatching {
                                ApiClient.create(prefs).logout(LogoutRequest(prefs.fcmToken))
                            }
                            prefs.clearSession()
                            loggingOut = false
                            onLoggedOut()
                        }
                    },
                )
            }
        }
    }

    if (showPinSheet) {
        PgBottomSheet(
            onDismissRequest = {
                showPinSheet = false
                pendingEnableBiometric = false
            },
            title = when {
                pendingEnableBiometric -> "Buat PIN Cadangan (6 Digit)"
                hasLocalPin -> "Atur Ulang PIN Lokal"
                else -> "Buat PIN Lokal"
            },
            subtitle = if (pendingEnableBiometric) {
                "Atur PIN lokal 6 digit sebagai cadangan apabila biometrik gagal atau tidak tersedia."
            } else {
                null
            },
        ) {
            PgInputField(
                value = newPin,
                onValueChange = { if (it.length <= 6 && it.all(Char::isDigit)) { newPin = it; pinError = null } },
                label = "PIN 6 digit",
                placeholder = "Masukkan 6 digit angka",
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
            )
            if (!pinError.isNullOrBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(pinError!!, style = MaterialTheme.typography.bodySmall, color = c.dangerText)
            }
            Spacer(Modifier.height(18.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                PgGhostButton(
                    text = "Batal",
                    onClick = {
                        showPinSheet = false
                        pendingEnableBiometric = false
                    },
                    modifier = Modifier.weight(1f),
                )
                PgPrimaryButton(
                    text = if (pendingEnableBiometric) "Simpan & Aktifkan" else "Simpan PIN",
                    onClick = {
                        if (newPin.length != 6) {
                            pinError = "PIN harus tepat 6 digit angka."
                            return@PgPrimaryButton
                        }
                        prefs.setAppLockPin(newPin)
                        hasLocalPin = true
                        if (pendingEnableBiometric) {
                            biometricEnabled = true
                            prefs.biometricLockEnabled = true
                            pendingEnableBiometric = false
                        }
                        showPinSheet = false
                    },
                    modifier = Modifier.weight(1f),
                )
            }
            if (hasLocalPin && !pendingEnableBiometric) {
                Spacer(Modifier.height(10.dp))
                PgGhostButton(
                    text = "Hapus PIN Lokal",
                    danger = true,
                    onClick = {
                        prefs.clearAppLockPin()
                        hasLocalPin = false
                        if (biometricEnabled) {
                            biometricEnabled = false
                            prefs.biometricLockEnabled = false
                        }
                        showPinSheet = false
                    },
                )
            }
        }
    }

    val pendingRelease = availableAdminRelease
    if (pendingRelease != null) {
        PgBottomSheet(
            onDismissRequest = { if (!downloadingAdminUpdate) availableAdminRelease = null },
            title = "Pembaruan Aplikasi Admin",
            subtitle = "Versi v${pendingRelease.versionName ?: pendingRelease.versionCode} tersedia untuk dipasang.",
        ) {
            if (!pendingRelease.notes.isNullOrBlank()) {
                Text(
                    text = pendingRelease.notes,
                    style = MaterialTheme.typography.bodySmall,
                    color = c.textMuted,
                )
                Spacer(Modifier.height(14.dp))
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                PgGhostButton(
                    text = "Nanti",
                    enabled = !downloadingAdminUpdate,
                    onClick = { availableAdminRelease = null },
                    modifier = Modifier.weight(1f),
                )
                PgPrimaryButton(
                    text = if (downloadingAdminUpdate) "Mengunduh..." else "Unduh & Pasang",
                    enabled = !downloadingAdminUpdate,
                    onClick = {
                        downloadingAdminUpdate = true
                        scope.launch {
                            val result = AdminAppUpdater.downloadAndPromptInstall(context, prefs, pendingRelease)
                            downloadingAdminUpdate = false
                            if (result.isSuccess) {
                                availableAdminRelease = null
                            } else {
                                adminUpdateStatus = result.exceptionOrNull()?.message ?: "Gagal memasang pembaruan."
                                availableAdminRelease = null
                            }
                        }
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}
