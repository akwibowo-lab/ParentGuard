package id.parentguard.admin

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.fragment.app.FragmentActivity
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import id.parentguard.admin.data.api.ApiClient
import id.parentguard.admin.data.local.SecurePrefs
import id.parentguard.admin.data.local.ThemeMode
import id.parentguard.admin.data.model.AdminAppReleaseResponse
import id.parentguard.admin.data.model.LogoutRequest
import id.parentguard.admin.fcm.PushTokenRegistrar
import id.parentguard.admin.ui.components.PgBottomNav
import id.parentguard.admin.ui.components.PgBottomSheet
import id.parentguard.admin.ui.components.PgBrandBar
import id.parentguard.admin.ui.components.PgDrawerContent
import id.parentguard.admin.ui.components.PgGhostButton
import id.parentguard.admin.ui.components.PgPrimaryButton
import id.parentguard.admin.util.AdminAppUpdater
import id.parentguard.admin.util.AdminUpdateCheckResult
import id.parentguard.admin.ui.screens.alerts.DeviceAlertsScreen
import id.parentguard.admin.ui.screens.alerts.RequestsScreen
import id.parentguard.admin.ui.screens.apps.AppControlScreen
import id.parentguard.admin.ui.screens.auth.AppLockScreen
import id.parentguard.admin.ui.screens.auth.LoginScreen
import id.parentguard.admin.ui.screens.auth.Pending2faState
import id.parentguard.admin.ui.screens.auth.Verify2faScreen
import id.parentguard.admin.ui.screens.chat.ChatScreen
import id.parentguard.admin.ui.screens.devices.DeviceDetailScreen
import id.parentguard.admin.ui.screens.devices.DeviceListScreen
import id.parentguard.admin.ui.screens.filters.WebFilterScreen
import id.parentguard.admin.ui.screens.map.RouteGeofenceMapScreen
import id.parentguard.admin.ui.screens.schedules.DowntimeScreen
import id.parentguard.admin.ui.screens.schedules.SchoolTimeScreen
import id.parentguard.admin.ui.screens.settings.AccountSettingsScreen
import id.parentguard.admin.ui.screens.settings.AdvancedSettingsScreen
import id.parentguard.admin.ui.screens.settings.OtaStatusScreen
import id.parentguard.admin.ui.screens.settings.PairQrScreen
import id.parentguard.admin.ui.theme.ParentGuardAdminTheme
import id.parentguard.admin.ui.theme.PgTheme
import kotlinx.coroutines.launch

class MainActivity : FragmentActivity() {

    private lateinit var prefs: SecurePrefs
    private var deepLinkDeviceId = mutableLongStateOf(-1L)
    private var deepLinkOpenChat = mutableStateOf(false)
    private var deepLinkOpenAdminUpdate = mutableStateOf(false)
    private var appLocked = mutableStateOf(false)

    private val notifPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { /* izin diproses sistem */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        WindowCompat.setDecorFitsSystemWindows(window, false)
        prefs = SecurePrefs(applicationContext)

        handleIntent(intent)
        if (!prefs.authToken.isNullOrBlank() && prefs.isAppLockActive()) {
            appLocked.value = true
        }
        requestNotificationPermissionIfNeeded()

        setContent {
            var themeMode by remember { mutableStateOf(prefs.themeMode) }
            var loggedIn by remember { mutableStateOf(!prefs.authToken.isNullOrBlank()) }
            var pending2fa by remember { mutableStateOf<Pending2faState?>(null) }

            ParentGuardAdminTheme(themeMode = themeMode) {
                when {
                    !loggedIn && pending2fa != null -> Verify2faScreen(
                        prefs = prefs,
                        initialState = pending2fa!!,
                        onAuthenticated = {
                            pending2fa = null
                            loggedIn = true
                            appLocked.value = false
                        },
                        onCancel = { pending2fa = null },
                    )
                    !loggedIn -> LoginScreen(
                        prefs = prefs,
                        onAuthenticated = {
                            loggedIn = true
                            appLocked.value = false
                        },
                        onRequire2fa = { pending2fa = it },
                    )
                    appLocked.value -> AppLockScreen(
                        prefs = prefs,
                        activity = this,
                        onUnlocked = { appLocked.value = false },
                    )
                    else -> MainAppShell(
                        prefs = prefs,
                        themeMode = themeMode,
                        deepLinkDeviceId = deepLinkDeviceId.longValue,
                        deepLinkOpenChat = deepLinkOpenChat.value,
                        deepLinkOpenAdminUpdate = deepLinkOpenAdminUpdate.value,
                        onDeepLinkConsumed = {
                            deepLinkDeviceId.longValue = -1L
                            deepLinkOpenChat.value = false
                            deepLinkOpenAdminUpdate.value = false
                        },
                        onThemeChanged = {
                            themeMode = it
                            prefs.themeMode = it
                        },
                        onLoggedOut = {
                            prefs.clearSession()
                            loggedIn = false
                            appLocked.value = false
                        },
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    override fun onStop() {
        super.onStop()
        if (!prefs.authToken.isNullOrBlank()) {
            prefs.lastBackgroundAt = System.currentTimeMillis()
        }
    }

    override fun onStart() {
        super.onStart()
        if (!prefs.authToken.isNullOrBlank() && prefs.isAppLockActive()) {
            val elapsed = System.currentTimeMillis() - prefs.lastBackgroundAt
            if (prefs.lastBackgroundAt > 0L && elapsed > APP_LOCK_GRACE_MS) {
                appLocked.value = true
            }
        }
        if (!prefs.authToken.isNullOrBlank()) {
            PushTokenRegistrar.requestAndSync(applicationContext)
        }
    }

    private fun handleIntent(intent: Intent?) {
        val id = intent?.getLongExtra(EXTRA_DEVICE_ID, -1L) ?: -1L
        if (id > 0L) {
            deepLinkDeviceId.longValue = id
            deepLinkOpenChat.value = intent?.getBooleanExtra(EXTRA_OPEN_CHAT, false) == true
        }
        if (intent?.getBooleanExtra(EXTRA_OPEN_ADMIN_UPDATE, false) == true) {
            deepLinkOpenAdminUpdate.value = true
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    companion object {
        const val EXTRA_DEVICE_ID = "extra_device_id"
        const val EXTRA_OPEN_CHAT = "extra_open_chat"
        const val EXTRA_OPEN_ADMIN_UPDATE = "extra_open_admin_update"
        private const val APP_LOCK_GRACE_MS = 60_000L
    }
}

@Composable
private fun MainAppShell(
    prefs: SecurePrefs,
    themeMode: ThemeMode,
    deepLinkDeviceId: Long,
    deepLinkOpenChat: Boolean,
    deepLinkOpenAdminUpdate: Boolean,
    onDeepLinkConsumed: () -> Unit,
    onThemeChanged: (ThemeMode) -> Unit,
    onLoggedOut: () -> Unit,
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    var showAboutSheet by remember { mutableStateOf(false) }
    var openAddDeviceTrigger by remember { mutableStateOf(0) }
    var activeDeviceId by remember { mutableStateOf<Long?>(null) }
    var alertBadgeCount by remember { mutableStateOf(0) }
    var badgeRefreshTrigger by remember { mutableStateOf(0) }

    LaunchedEffect(badgeRefreshTrigger) {
        runCatching {
            val res = ApiClient.create(prefs).listDevices()
            if (res.isSuccessful) {
                val list = res.body().orEmpty()
                if (activeDeviceId == null && list.isNotEmpty()) {
                    activeDeviceId = list.firstOrNull { it.recentAlertsCount > 0 || it.pendingExtensionsCount > 0 }?.id
                        ?: list.first().id
                }
                alertBadgeCount = list.sumOf { it.recentAlertsCount + it.pendingExtensionsCount }
            }
        }
    }

    LaunchedEffect(deepLinkDeviceId, deepLinkOpenChat) {
        if (deepLinkDeviceId > 0L) {
            activeDeviceId = deepLinkDeviceId
            if (deepLinkOpenChat) {
                navController.navigate("device/$deepLinkDeviceId/chat")
            } else {
                navController.navigate("device/$deepLinkDeviceId")
            }
            onDeepLinkConsumed()
        }
    }

    val currentTab = when (currentRoute) {
        "devices", "device/{deviceId}" -> "home"
        "device/{deviceId}/apps" -> "apps"
        "device/{deviceId}/school-time", "device/{deviceId}/downtimes" -> "schedule"
        "device/{deviceId}/alerts", "requests" -> "alerts"
        "settings" -> "account"
        else -> null
    }
    val showBottomBar = currentTab != null

    fun navigateTopTab(route: String) {
        if (route == "devices") {
            navController.navigate("devices") {
                popUpTo("devices") { inclusive = true }
                launchSingleTop = true
            }
        } else {
            navController.navigate(route) {
                popUpTo("devices") { saveState = true }
                launchSingleTop = true
                restoreState = true
            }
        }
    }

    fun navigateBottomTab(tabId: String) {
        val devId = activeDeviceId
        val target = when (tabId) {
            "home" -> if (devId != null) "device/$devId" else "devices"
            "apps" -> if (devId != null) "device/$devId/apps" else "devices"
            "schedule" -> if (devId != null) "device/$devId/school-time" else "devices"
            "alerts" -> if (devId != null) "device/$devId/alerts" else "requests"
            "account" -> "settings"
            else -> "devices"
        }
        navigateTopTab(target)
    }

    val c = PgTheme.colors

    ModalNavigationDrawer(
        drawerState = drawerState,
        scrimColor = c.scrim,
        drawerContent = {
            ModalDrawerSheet(
                drawerContainerColor = c.surfaceAlt,
                drawerContentColor = c.text,
                drawerTonalElevation = 0.dp,
            ) {
                PgDrawerContent(
                    userName = prefs.userName,
                    currentRoute = currentRoute,
                    onSelectTab = { route ->
                        scope.launch { drawerState.close() }
                        navigateTopTab(route)
                    },
                    onOpenThemeSettings = {
                        scope.launch { drawerState.close() }
                        navigateTopTab("settings")
                    },
                    onOpenOta = {
                        scope.launch { drawerState.close() }
                        navController.navigate("ota") { launchSingleTop = true }
                    },
                    onOpenPairNew = {
                        scope.launch { drawerState.close() }
                        navigateTopTab("devices")
                        openAddDeviceTrigger++
                    },
                    onOpenAbout = {
                        scope.launch { drawerState.close() }
                        showAboutSheet = true
                    },
                    onLogout = {
                        scope.launch {
                            drawerState.close()
                            runCatching {
                                ApiClient.create(prefs).logout(LogoutRequest(prefs.fcmToken))
                            }
                            onLoggedOut()
                        }
                    },
                )
            }
        },
    ) {
        Scaffold(
            containerColor = c.bg,
            topBar = {
                PgBrandBar(
                    onOpenDrawer = { scope.launch { drawerState.open() } },
                )
            },
            bottomBar = {
                if (showBottomBar) {
                    PgBottomNav(
                        currentTab = currentTab ?: "home",
                        alertBadgeCount = alertBadgeCount,
                        onNavigate = { tabId -> navigateBottomTab(tabId) },
                    )
                }
            },
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                NavHost(
                    navController = navController,
                    startDestination = "devices",
                ) {
                    composable("devices") {
                        DeviceListScreen(
                            prefs = prefs,
                            openAddTrigger = openAddDeviceTrigger,
                            onSelectDevice = { id ->
                                activeDeviceId = id
                                navController.navigate("device/$id")
                            },
                            onOpenPairNewDevice = { id ->
                                activeDeviceId = id
                                navController.navigate("device/$id/pair")
                            },
                            onSessionExpired = onLoggedOut,
                        )
                    }
                    composable(
                        route = "device/{deviceId}",
                        arguments = listOf(navArgument("deviceId") { type = NavType.LongType }),
                    ) { entry ->
                        val id = entry.arguments?.getLong("deviceId") ?: return@composable
                        LaunchedEffect(id) { activeDeviceId = id }
                        DeviceDetailScreen(
                            prefs = prefs,
                            deviceId = id,
                            onBack = { navController.popBackStack() },
                            onOpenMap = { navController.navigate("device/$id/map") },
                            onOpenApps = { navController.navigate("device/$id/apps") },
                            onOpenAlerts = { navController.navigate("device/$id/alerts") },
                            onOpenDowntimes = { navController.navigate("device/$id/downtimes") },
                            onOpenSchoolTime = { navController.navigate("device/$id/school-time") },
                            onOpenWebFilter = { navController.navigate("device/$id/web-filter") },
                            onOpenAdvanced = { navController.navigate("device/$id/advanced") },
                            onOpenChat = { navController.navigate("device/$id/chat") },
                            onSessionExpired = onLoggedOut,
                        )
                    }
                    composable(
                        route = "device/{deviceId}/chat",
                        arguments = listOf(navArgument("deviceId") { type = NavType.LongType }),
                    ) { entry ->
                        val id = entry.arguments?.getLong("deviceId") ?: return@composable
                        ChatScreen(
                            prefs = prefs,
                            deviceId = id,
                            onBack = { navController.popBackStack() },
                            onSessionExpired = onLoggedOut,
                        )
                    }
                    composable(
                        route = "device/{deviceId}/map",
                        arguments = listOf(navArgument("deviceId") { type = NavType.LongType }),
                    ) { entry ->
                        val id = entry.arguments?.getLong("deviceId") ?: return@composable
                        RouteGeofenceMapScreen(
                            prefs = prefs,
                            deviceId = id,
                            onBack = { navController.popBackStack() },
                            onSessionExpired = onLoggedOut,
                        )
                    }
                    composable(
                        route = "device/{deviceId}/apps",
                        arguments = listOf(navArgument("deviceId") { type = NavType.LongType }),
                    ) { entry ->
                        val id = entry.arguments?.getLong("deviceId") ?: return@composable
                        AppControlScreen(
                            prefs = prefs,
                            deviceId = id,
                            onBack = { navController.popBackStack() },
                            onSessionExpired = onLoggedOut,
                        )
                    }
                    composable(
                        route = "device/{deviceId}/alerts",
                        arguments = listOf(navArgument("deviceId") { type = NavType.LongType }),
                    ) { entry ->
                        val id = entry.arguments?.getLong("deviceId") ?: return@composable
                        DeviceAlertsScreen(
                            prefs = prefs,
                            deviceId = id,
                            onBack = { navController.popBackStack() },
                            onAlertsRead = { badgeRefreshTrigger++ },
                            onSessionExpired = onLoggedOut,
                        )
                    }
                    composable(
                        route = "device/{deviceId}/downtimes",
                        arguments = listOf(navArgument("deviceId") { type = NavType.LongType }),
                    ) { entry ->
                        val id = entry.arguments?.getLong("deviceId") ?: return@composable
                        DowntimeScreen(
                            prefs = prefs,
                            deviceId = id,
                            onBack = { navController.popBackStack() },
                            onSessionExpired = onLoggedOut,
                        )
                    }
                    composable(
                        route = "device/{deviceId}/school-time",
                        arguments = listOf(navArgument("deviceId") { type = NavType.LongType }),
                    ) { entry ->
                        val id = entry.arguments?.getLong("deviceId") ?: return@composable
                        SchoolTimeScreen(
                            prefs = prefs,
                            deviceId = id,
                            onBack = { navController.popBackStack() },
                            onSessionExpired = onLoggedOut,
                        )
                    }
                    composable(
                        route = "device/{deviceId}/web-filter",
                        arguments = listOf(navArgument("deviceId") { type = NavType.LongType }),
                    ) { entry ->
                        val id = entry.arguments?.getLong("deviceId") ?: return@composable
                        WebFilterScreen(
                            prefs = prefs,
                            deviceId = id,
                            onBack = { navController.popBackStack() },
                            onSessionExpired = onLoggedOut,
                        )
                    }
                    composable(
                        route = "device/{deviceId}/advanced",
                        arguments = listOf(navArgument("deviceId") { type = NavType.LongType }),
                    ) { entry ->
                        val id = entry.arguments?.getLong("deviceId") ?: return@composable
                        AdvancedSettingsScreen(
                            prefs = prefs,
                            deviceId = id,
                            onBack = { navController.popBackStack() },
                            onOpenPairQr = { navController.navigate("device/$id/pair") },
                            onDeviceDeleted = {
                                navController.navigate("devices") {
                                    popUpTo("devices") { inclusive = true }
                                }
                            },
                            onSessionExpired = onLoggedOut,
                        )
                    }
                    composable(
                        route = "device/{deviceId}/pair",
                        arguments = listOf(navArgument("deviceId") { type = NavType.LongType }),
                    ) { entry ->
                        val id = entry.arguments?.getLong("deviceId") ?: return@composable
                        PairQrScreen(
                            prefs = prefs,
                            deviceId = id,
                            onBack = { navController.popBackStack() },
                            onSessionExpired = onLoggedOut,
                        )
                    }
                    composable("requests") {
                        RequestsScreen(
                            prefs = prefs,
                            onSessionExpired = onLoggedOut,
                        )
                    }
                    composable("settings") {
                        AccountSettingsScreen(
                            prefs = prefs,
                            currentTheme = themeMode,
                            onThemeChanged = onThemeChanged,
                            onOpenOta = { navController.navigate("ota") },
                            onLoggedOut = onLoggedOut,
                        )
                    }
                    composable("ota") {
                        OtaStatusScreen(
                            prefs = prefs,
                            onBack = { navController.popBackStack() },
                            onSessionExpired = onLoggedOut,
                        )
                    }
                }
            }
        }
    }

    if (showAboutSheet) {
        PgBottomSheet(
            onDismissRequest = { showAboutSheet = false },
            title = "ParentGuard Admin",
            subtitle = "Versi ${BuildConfig.VERSION_NAME}",
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "Aplikasi kendali orang tua untuk memantau perangkat anak, mengatur batas aplikasi, jadwal istirahat, School Time, serta menerima permintaan waktu secara instan.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = c.textMuted,
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    text = "Server aktif: ${prefs.baseUrl}",
                    style = MaterialTheme.typography.bodySmall,
                    color = c.textMuted,
                )
                Spacer(Modifier.height(20.dp))
                PgPrimaryButton(
                    text = "Tutup",
                    onClick = { showAboutSheet = false },
                )
            }
        }
    }

    val context = androidx.compose.ui.platform.LocalContext.current
    var availableAdminUpdate by remember { mutableStateOf<AdminAppReleaseResponse?>(null) }
    var downloadingAdminUpdate by remember { mutableStateOf(false) }

    LaunchedEffect(Unit, deepLinkOpenAdminUpdate) {
        if (deepLinkOpenAdminUpdate) {
            onDeepLinkConsumed()
        }
        val res = AdminAppUpdater.checkForUpdate(prefs)
        if (res is AdminUpdateCheckResult.UpdateAvailable) {
            availableAdminUpdate = res.release
        }
    }

    val pendingUpdate = availableAdminUpdate
    if (pendingUpdate != null) {
        PgBottomSheet(
            onDismissRequest = { if (!downloadingAdminUpdate) availableAdminUpdate = null },
            title = "Update ParentGuard Admin",
            subtitle = "Versi v${pendingUpdate.versionName ?: pendingUpdate.versionCode} tersedia.",
        ) {
            if (!pendingUpdate.notes.isNullOrBlank()) {
                Text(
                    text = pendingUpdate.notes,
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
                    onClick = { availableAdminUpdate = null },
                    modifier = Modifier.weight(1f),
                )
                PgPrimaryButton(
                    text = if (downloadingAdminUpdate) "Mengunduh..." else "Unduh & Pasang",
                    enabled = !downloadingAdminUpdate,
                    onClick = {
                        downloadingAdminUpdate = true
                        scope.launch {
                            AdminAppUpdater.downloadAndPromptInstall(context, prefs, pendingUpdate)
                            downloadingAdminUpdate = false
                            availableAdminUpdate = null
                        }
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}
