package id.parentguard.admin.ui.screens.map

import android.graphics.Color as AndroidColor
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import id.parentguard.admin.data.api.ApiClient
import id.parentguard.admin.data.local.SecurePrefs
import id.parentguard.admin.data.model.CommandRequest
import id.parentguard.admin.data.model.GeofenceDto
import id.parentguard.admin.data.model.LocationPointDto
import id.parentguard.admin.data.model.StoreGeofenceRequest
import id.parentguard.admin.data.model.UpdateGeofenceRequest
import id.parentguard.admin.ui.components.PgBottomSheet
import id.parentguard.admin.ui.components.PgCard
import id.parentguard.admin.ui.components.PgErrorState
import id.parentguard.admin.ui.components.PgFilterChip
import id.parentguard.admin.ui.components.PgGhostButton
import id.parentguard.admin.ui.components.PgHeaderIconButton
import id.parentguard.admin.ui.components.PgInputField
import id.parentguard.admin.ui.components.PgLoadingState
import id.parentguard.admin.ui.components.PgPageHeader
import id.parentguard.admin.ui.components.PgPrimaryButton
import id.parentguard.admin.ui.components.PgSwitch
import id.parentguard.admin.ui.theme.PgRadius
import id.parentguard.admin.ui.theme.PgTheme
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.FillLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.sources.GeoJsonSource
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

private const val OSM_STYLE_JSON = """
{
  "version": 8,
  "sources": {
    "osm": {
      "type": "raster",
      "tiles": ["https://tile.openstreetmap.org/{z}/{x}/{y}.png"],
      "tileSize": 256,
      "attribution": "OpenStreetMap"
    }
  },
  "layers": [
    { "id": "osm-tiles", "type": "raster", "source": "osm", "minzoom": 0, "maxzoom": 19 }
  ]
}
"""

private const val SRC_ROUTE = "pg-route-src"
private const val SRC_POINTS = "pg-points-src"
private const val SRC_LATEST = "pg-latest-src"
private const val SRC_GEOFENCES = "pg-geofences-src"
private const val SRC_PICKED = "pg-picked-src"

@Composable
fun RouteGeofenceMapScreen(
    prefs: SecurePrefs,
    deviceId: Long,
    onBack: () -> Unit,
    onSessionExpired: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val c = PgTheme.colors

    remember { MapLibre.getInstance(context) }

    var locations by remember { mutableStateOf<List<LocationPointDto>>(emptyList()) }
    var geofences by remember { mutableStateOf<List<GeofenceDto>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    var pickedLatLng by remember { mutableStateOf<LatLng?>(null) }
    var showAddSheet by remember { mutableStateOf(false) }
    var deleteCandidate by remember { mutableStateOf<GeofenceDto?>(null) }

    var mapRef by remember { mutableStateOf<MapLibreMap?>(null) }
    var mapStyleRef by remember { mutableStateOf<Style?>(null) }

    fun syncMapOverlays() {
        val style = mapStyleRef ?: return
        style.getSourceAs<GeoJsonSource>(SRC_ROUTE)?.setGeoJson(buildRouteLineGeoJson(locations))
        style.getSourceAs<GeoJsonSource>(SRC_POINTS)?.setGeoJson(buildPointsGeoJson(locations.dropLast(1)))
        style.getSourceAs<GeoJsonSource>(SRC_LATEST)?.setGeoJson(
            locations.lastOrNull()?.let { buildPointsGeoJson(listOf(it)) } ?: emptyFeatureCollection(),
        )
        style.getSourceAs<GeoJsonSource>(SRC_GEOFENCES)?.setGeoJson(
            buildGeofencesGeoJson(geofences.filter { it.isActive }),
        )
        style.getSourceAs<GeoJsonSource>(SRC_PICKED)?.setGeoJson(
            pickedLatLng?.let {
                buildPointsGeoJson(listOf(LocationPointDto(latitude = it.latitude, longitude = it.longitude)))
            } ?: emptyFeatureCollection(),
        )
    }

    fun fitCameraToData(map: MapLibreMap) {
        val allPoints = buildList {
            locations.forEach { add(LatLng(it.latitude, it.longitude)) }
            geofences.filter { it.isActive }.forEach { add(LatLng(it.latitude, it.longitude)) }
        }
        when {
            allPoints.size >= 2 -> {
                val boundsBuilder = LatLngBounds.Builder()
                allPoints.forEach { boundsBuilder.include(it) }
                map.animateCamera(CameraUpdateFactory.newLatLngBounds(boundsBuilder.build(), 72))
            }
            allPoints.size == 1 -> {
                map.animateCamera(
                    CameraUpdateFactory.newCameraPosition(
                        CameraPosition.Builder().target(allPoints.first()).zoom(15.5).build(),
                    ),
                )
            }
            else -> {
                map.animateCamera(
                    CameraUpdateFactory.newCameraPosition(
                        CameraPosition.Builder().target(LatLng(-6.2000, 106.8166)).zoom(11.0).build(),
                    ),
                )
            }
        }
    }

    fun loadMapData() {
        loading = true
        errorMsg = null
        scope.launch {
            try {
                val api = ApiClient.create(prefs)
                val locRes = api.getLocations(deviceId, hours = 24, limit = 100)
                if (locRes.code() == 401) {
                    onSessionExpired()
                    return@launch
                }
                val gfRes = api.getGeofences(deviceId)
                if (gfRes.code() == 401) {
                    onSessionExpired()
                    return@launch
                }
                if (locRes.isSuccessful && gfRes.isSuccessful) {
                    locations = locRes.body().orEmpty()
                    geofences = gfRes.body().orEmpty()
                    syncMapOverlays()
                    mapRef?.let { fitCameraToData(it) }
                } else {
                    errorMsg = "Gagal memuat lokasi atau zona aman."
                }
            } catch (e: Exception) {
                errorMsg = e.localizedMessage ?: "Periksa koneksi internet Anda."
            } finally {
                loading = false
            }
        }
    }

    LaunchedEffect(deviceId) { loadMapData() }
    LaunchedEffect(locations, geofences, pickedLatLng, mapStyleRef) { syncMapOverlays() }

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
                title = "Lokasi dan zona aman",
                subtitle = "${geofences.size} zona aman",
                onBack = onBack,
                actions = {
                    PgHeaderIconButton(
                        icon = Icons.Outlined.MyLocation,
                        contentDescription = "Lacak lokasi sekarang",
                        enabled = !busy,
                        onClick = {
                            busy = true
                            scope.launch {
                                try {
                                    val res = ApiClient.create(prefs)
                                        .sendCommand(deviceId, CommandRequest(cmd = "locate_now"))
                                    val msg = if (res.isSuccessful && res.body()?.sent == true) {
                                        "Permintaan lacak lokasi dikirim ke HP anak."
                                    } else {
                                        "Gagal mengirim perintah lacak."
                                    }
                                    snackbarHostState.showSnackbar(msg)
                                } finally {
                                    busy = false
                                }
                            }
                        },
                    )
                    PgHeaderIconButton(
                        icon = Icons.Outlined.Add,
                        contentDescription = "Tambah zona aman",
                        onClick = {
                            if (pickedLatLng == null) {
                                pickedLatLng = locations.lastOrNull()?.let {
                                    LatLng(it.latitude, it.longitude)
                                }
                            }
                            showAddSheet = true
                        },
                    )
                    PgHeaderIconButton(
                        icon = Icons.Outlined.Refresh,
                        contentDescription = "Muat ulang peta",
                        enabled = !loading,
                        onClick = { loadMapData() },
                    )
                },
            )

            if (errorMsg != null && locations.isEmpty() && geofences.isEmpty()) {
                PgErrorState(message = errorMsg!!, onRetry = { loadMapData() })
                return@Column
            }

            Column(modifier = Modifier.fillMaxSize()) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 12.dp)
                        .weight(0.50f),
                    shape = PgRadius.cardShape,
                    border = BorderStroke(1.dp, c.line),
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                    val mapView = remember { MapView(context) }

                    DisposableEffect(lifecycleOwner, mapView) {
                        val observer = LifecycleEventObserver { _, event ->
                            when (event) {
                                Lifecycle.Event.ON_START -> mapView.onStart()
                                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                                Lifecycle.Event.ON_STOP -> mapView.onStop()
                                Lifecycle.Event.ON_DESTROY -> mapView.onDestroy()
                                else -> Unit
                            }
                        }
                        lifecycleOwner.lifecycle.addObserver(observer)
                        onDispose {
                            lifecycleOwner.lifecycle.removeObserver(observer)
                            mapView.onStop()
                            mapView.onDestroy()
                        }
                    }

                    AndroidView(
                        factory = {
                            mapView.apply {
                                getMapAsync { map ->
                                    mapRef = map
                                    map.setStyle(Style.Builder().fromJson(OSM_STYLE_JSON)) { style ->
                                        installMapLayers(style)
                                        mapStyleRef = style
                                        syncMapOverlays()
                                        fitCameraToData(map)
                                    }
                                    map.addOnMapClickListener { point ->
                                        pickedLatLng = point
                                        showAddSheet = true
                                        true
                                    }
                                }
                            }
                        },
                        modifier = Modifier.fillMaxSize(),
                    )

                    if (loading) {
                        PgLoadingState("Memuat rute 24 jam...")
                    }
                    }
                }

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(0.50f),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item {
                        Text(
                            text = if (locations.isNotEmpty()) {
                                "Rute 24 jam: ${locations.size} titik. Ketuk peta untuk tambah zona."
                            } else {
                                "Belum ada titik lokasi 24 jam terakhir. Ketuk peta untuk tambah zona."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = c.textMuted,
                        )
                    }

                    if (geofences.isEmpty()) {
                        item {
                            PgCard {
                                Column(modifier = Modifier.padding(16.dp)) {
                                    Text(
                                        text = "Belum ada zona aman",
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                        color = c.text,
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = "Ketuk lokasi rumah atau sekolah di peta di atas untuk membuat zona aman dan menerima notifikasi jika anak keluar area.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = c.textMuted,
                                    )
                                }
                            }
                        }
                    } else {
                        items(geofences, key = { it.id }) { gf ->
                            PgCard {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = gf.name,
                                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                            color = c.text,
                                        )
                                        Text(
                                            text = "Radius ${gf.radiusMeters}m · ${"%.4f".format(gf.latitude)}, ${"%.4f".format(gf.longitude)}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = c.textMuted,
                                        )
                                    }
                                    PgSwitch(
                                        checked = gf.isActive,
                                        enabled = !busy,
                                        contentDescription = "Aktifkan zona ${gf.name}",
                                        onCheckedChange = { active ->
                                            busy = true
                                            scope.launch {
                                                try {
                                                    val res = ApiClient.create(prefs).updateGeofence(
                                                        deviceId,
                                                        gf.id,
                                                        UpdateGeofenceRequest(isActive = active),
                                                    )
                                                    if (res.isSuccessful) loadMapData()
                                                } finally {
                                                    busy = false
                                                }
                                            }
                                        },
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Box(
                                        modifier = Modifier
                                            .defaultMinSize(minHeight = 36.dp)
                                            .clip(PgRadius.pillShape)
                                            .background(c.dangerBg)
                                            .clickable(enabled = !busy, role = Role.Button) { deleteCandidate = gf }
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
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddSheet) {
        AddGeofenceSheet(
            initialLatLng = pickedLatLng,
            latestChildLocation = locations.lastOrNull(),
            busy = busy,
            onDismiss = {
                showAddSheet = false
                pickedLatLng = null
            },
            onSave = { name, lat, lng, radius ->
                busy = true
                scope.launch {
                    try {
                        val res = ApiClient.create(prefs).storeGeofence(
                            deviceId,
                            StoreGeofenceRequest(
                                name = name,
                                latitude = lat,
                                longitude = lng,
                                radiusMeters = radius,
                                isActive = true,
                            ),
                        )
                        if (res.isSuccessful) {
                            showAddSheet = false
                            pickedLatLng = null
                            snackbarHostState.showSnackbar("Zona aman '$name' disimpan.")
                            loadMapData()
                        } else {
                            snackbarHostState.showSnackbar("Gagal menyimpan zona aman (HTTP ${res.code()}).")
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
            title = "Hapus Zona Aman?",
            subtitle = "Zona '${target.name}' akan dihapus dan tidak lagi memicu peringatan geofence.",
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
                        val idToDelete = target.id
                        deleteCandidate = null
                        busy = true
                        scope.launch {
                            try {
                                val res = ApiClient.create(prefs).deleteGeofence(deviceId, idToDelete)
                                if (res.isSuccessful) {
                                    snackbarHostState.showSnackbar("Zona aman dihapus.")
                                    loadMapData()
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
private fun AddGeofenceSheet(
    initialLatLng: LatLng?,
    latestChildLocation: LocationPointDto?,
    busy: Boolean,
    onDismiss: () -> Unit,
    onSave: (name: String, lat: Double, lng: Double, radius: Int) -> Unit,
) {
    val c = PgTheme.colors
    var name by remember { mutableStateOf("") }
    var latText by remember { mutableStateOf(initialLatLng?.latitude?.let { "%.6f".format(it) } ?: "") }
    var lngText by remember { mutableStateOf(initialLatLng?.longitude?.let { "%.6f".format(it) } ?: "") }
    var radius by remember { mutableStateOf(200) }
    var customRadiusText by remember { mutableStateOf("") }
    var validationError by remember { mutableStateOf<String?>(null) }

    val presets = listOf(100, 200, 500, 1000)

    PgBottomSheet(
        onDismissRequest = onDismiss,
        title = "Tambah Zona Aman",
    ) {
        PgInputField(
            value = name,
            onValueChange = { name = it; validationError = null },
            label = "Nama lokasi",
            placeholder = "Rumah / Sekolah",
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PgInputField(
                value = latText,
                onValueChange = { latText = it; validationError = null },
                label = "Latitude",
                placeholder = "-6.200000",
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.weight(1f),
            )
            PgInputField(
                value = lngText,
                onValueChange = { lngText = it; validationError = null },
                label = "Longitude",
                placeholder = "106.816600",
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.weight(1f),
            )
        }
        if (latestChildLocation != null) {
            Spacer(Modifier.height(10.dp))
            PgGhostButton(
                text = "Gunakan Lokasi Terakhir Anak",
                onClick = {
                    latText = "%.6f".format(latestChildLocation.latitude)
                    lngText = "%.6f".format(latestChildLocation.longitude)
                    validationError = null
                },
            )
        }
        Spacer(Modifier.height(12.dp))
        Text("Radius (meter)", style = MaterialTheme.typography.labelMedium, color = c.textMuted)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            presets.forEach { preset ->
                PgFilterChip(
                    label = "${preset}m",
                    selected = customRadiusText.isBlank() && radius == preset,
                    onClick = {
                        radius = preset
                        customRadiusText = ""
                    },
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        PgInputField(
            value = customRadiusText,
            onValueChange = { if (it.all(Char::isDigit)) customRadiusText = it },
            label = "Radius kustom (opsional, 50-10000m)",
            placeholder = "200",
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        )
        if (!validationError.isNullOrBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(validationError!!, style = MaterialTheme.typography.bodySmall, color = c.dangerText)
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
                    val cleanName = name.trim()
                    val lat = latText.trim().toDoubleOrNull()
                    val lng = lngText.trim().toDoubleOrNull()
                    val finalRadius = customRadiusText.toIntOrNull() ?: radius
                    when {
                        cleanName.isBlank() -> validationError = "Nama lokasi wajib diisi."
                        lat == null || lng == null -> validationError = "Koordinat tidak valid. Ketuk peta atau isi angka."
                        finalRadius !in 50..10000 -> validationError = "Radius harus antara 50 sampai 10.000 meter."
                        else -> onSave(cleanName, lat, lng, finalRadius)
                    }
                },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

private fun installMapLayers(style: Style) {
    style.addSource(GeoJsonSource(SRC_GEOFENCES, emptyFeatureCollection()))
    style.addSource(GeoJsonSource(SRC_ROUTE, emptyFeatureCollection()))
    style.addSource(GeoJsonSource(SRC_POINTS, emptyFeatureCollection()))
    style.addSource(GeoJsonSource(SRC_LATEST, emptyFeatureCollection()))
    style.addSource(GeoJsonSource(SRC_PICKED, emptyFeatureCollection()))

    style.addLayer(
        FillLayer("pg-geofences-fill", SRC_GEOFENCES).withProperties(
            PropertyFactory.fillColor(AndroidColor.parseColor("#0D7A54")),
            PropertyFactory.fillOpacity(0.18f),
        ),
    )
    style.addLayer(
        LineLayer("pg-geofences-line", SRC_GEOFENCES).withProperties(
            PropertyFactory.lineColor(AndroidColor.parseColor("#3DDC97")),
            PropertyFactory.lineWidth(2f),
        ),
    )
    style.addLayer(
        LineLayer("pg-route-line", SRC_ROUTE).withProperties(
            PropertyFactory.lineColor(AndroidColor.parseColor("#2563EB")),
            PropertyFactory.lineWidth(3.5f),
            PropertyFactory.lineOpacity(0.85f),
        ),
    )
    style.addLayer(
        CircleLayer("pg-points-circle", SRC_POINTS).withProperties(
            PropertyFactory.circleRadius(4.5f),
            PropertyFactory.circleColor(AndroidColor.WHITE),
            PropertyFactory.circleStrokeColor(AndroidColor.parseColor("#2563EB")),
            PropertyFactory.circleStrokeWidth(2f),
        ),
    )
    style.addLayer(
        CircleLayer("pg-latest-circle", SRC_LATEST).withProperties(
            PropertyFactory.circleRadius(8f),
            PropertyFactory.circleColor(AndroidColor.parseColor("#3DDC97")),
            PropertyFactory.circleStrokeColor(AndroidColor.WHITE),
            PropertyFactory.circleStrokeWidth(3f),
        ),
    )
    style.addLayer(
        CircleLayer("pg-picked-circle", SRC_PICKED).withProperties(
            PropertyFactory.circleRadius(7f),
            PropertyFactory.circleColor(AndroidColor.parseColor("#B42318")),
            PropertyFactory.circleStrokeColor(AndroidColor.WHITE),
            PropertyFactory.circleStrokeWidth(2.5f),
        ),
    )
}

private fun emptyFeatureCollection(): String = """{"type":"FeatureCollection","features":[]}"""

private fun buildRouteLineGeoJson(points: List<LocationPointDto>): String {
    if (points.size < 2) return emptyFeatureCollection()
    val coords = JSONArray()
    points.forEach { p -> coords.put(JSONArray().put(p.longitude).put(p.latitude)) }
    val feature = JSONObject()
        .put("type", "Feature")
        .put("geometry", JSONObject().put("type", "LineString").put("coordinates", coords))
        .put("properties", JSONObject())
    return JSONObject()
        .put("type", "FeatureCollection")
        .put("features", JSONArray().put(feature))
        .toString()
}

private fun buildPointsGeoJson(points: List<LocationPointDto>): String {
    val features = JSONArray()
    points.forEach { p ->
        val feature = JSONObject()
            .put("type", "Feature")
            .put(
                "geometry",
                JSONObject()
                    .put("type", "Point")
                    .put("coordinates", JSONArray().put(p.longitude).put(p.latitude)),
            )
            .put("properties", JSONObject())
        features.put(feature)
    }
    return JSONObject()
        .put("type", "FeatureCollection")
        .put("features", features)
        .toString()
}

private fun buildGeofencesGeoJson(geofences: List<GeofenceDto>): String {
    val features = JSONArray()
    geofences.forEach { gf ->
        val ring = JSONArray()
        val steps = 48
        val earthRadius = 6371000.0
        val latRad = Math.toRadians(gf.latitude)
        val lngRad = Math.toRadians(gf.longitude)
        val angularDist = gf.radiusMeters / earthRadius

        for (i in 0..steps) {
            val bearing = 2.0 * Math.PI * i / steps
            val pLat = asin(
                sin(latRad) * cos(angularDist) +
                    cos(latRad) * sin(angularDist) * cos(bearing),
            )
            val pLng = lngRad + atan2(
                sin(bearing) * sin(angularDist) * cos(latRad),
                cos(angularDist) - sin(latRad) * sin(pLat),
            )
            ring.put(JSONArray().put(Math.toDegrees(pLng)).put(Math.toDegrees(pLat)))
        }

        val feature = JSONObject()
            .put("type", "Feature")
            .put(
                "geometry",
                JSONObject()
                    .put("type", "Polygon")
                    .put("coordinates", JSONArray().put(ring)),
            )
            .put("properties", JSONObject().put("name", gf.name))
        features.put(feature)
    }

    return JSONObject()
        .put("type", "FeatureCollection")
        .put("features", features)
        .toString()
}
