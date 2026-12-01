package id.parentguard

import android.content.Context
import android.util.Log
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

data class TimeLimitRule(
    val packageName: String,
    val dailyLimitMinutes: Int,
    val weekendLimitMinutes: Int? = null
)

data class DnsConfig(
    val dnsMode: String,
    val dnsHost: String?
)

data class DowntimeSchedule(
    val id: Long,
    val name: String,
    val startTime: String,
    val endTime: String,
    val daysOfWeek: List<Int>,
    val blockedPackages: List<String>
)

data class GeofenceZone(
    val id: Long,
    val name: String,
    val latitude: Double,
    val longitude: Double,
    val radiusMeters: Int
)

data class ConnectionTestResult(
    val ok: Boolean,
    val statusCode: Int,
    val latencyMs: Long,
    val reason: String
)

data class PairExchangeResult(
    val ok: Boolean,
    val message: String,
    val deviceName: String? = null
)

/**
 * Klien HTTP ke backend Laravel.
 * Komunikasi wajib HTTPS dan token diambil dari EncryptedSharedPreferences (SecureStorage).
 */
object ApiClient {
    private const val TAG = "ApiClient"
    val DEFAULT_BASE_URL: String = BuildConfig.DEFAULT_BASE_URL

    @Volatile
    var baseUrl: String = DEFAULT_BASE_URL

    @Volatile
    var httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()

    private val backgroundExecutor = Executors.newCachedThreadPool()
    private val json = "application/json; charset=utf-8".toMediaType()

    private fun token(ctx: Context): String = SecureStorage.getDeviceToken(ctx).trim()

    fun normalizeBaseUrl(rawUrl: String): String {
        var cleaned = rawUrl.trim().trimEnd('/')
        if (cleaned.isEmpty()) return DEFAULT_BASE_URL.trimEnd('/')
        if (!cleaned.endsWith("/api", ignoreCase = true)) {
            cleaned = "$cleaned/api"
        }
        return cleaned
    }

    fun resolveBaseUrl(ctx: Context): String {
        if (baseUrl != DEFAULT_BASE_URL && baseUrl.isNotBlank()) {
            return baseUrl.trimEnd('/')
        }
        val savedUrl = SecureStorage.getServerUrl(ctx)
        if (savedUrl.isNotBlank()) {
            val normalized = normalizeBaseUrl(savedUrl)
            baseUrl = normalized
            return normalized
        }
        return normalizeBaseUrl(DEFAULT_BASE_URL)
    }

    fun post(ctx: Context, path: String, body: JSONObject): Boolean =
        postForResponse(ctx, path, body) != null

    fun postForResponse(ctx: Context, path: String, body: JSONObject): String? {
        val authToken = token(ctx)
        val targetBase = resolveBaseUrl(ctx)
        val reqBuilder = Request.Builder()
            .url("$targetBase$path")
            .post(body.toString().toRequestBody(json))

        if (authToken.isNotBlank()) {
            reqBuilder.header("Authorization", "Bearer $authToken")
            reqBuilder.header("X-Device-Token", authToken)
        }

        val req = reqBuilder.build()
        return try {
            httpClient.newCall(req).execute().use { response ->
                if (response.isSuccessful) {
                    SecureStorage.setLastSyncAt(ctx, System.currentTimeMillis())
                    response.body?.string() ?: ""
                } else {
                    Log.w(TAG, "Request ke $path gagal dengan kode ${response.code}")
                    null
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Kesalahan jaringan saat POST ke $path: ${e.message}")
            null
        }
    }

    fun init(context: Context) {
        resolveBaseUrl(context)
    }

    fun downloadAuthenticatedFile(ctx: Context, fullUrl: String, destFile: java.io.File): Boolean {
        val authToken = token(ctx)
        val reqBuilder = Request.Builder().url(fullUrl).get()
        if (authToken.isNotBlank()) {
            reqBuilder.header("Authorization", "Bearer $authToken")
            reqBuilder.header("X-Device-Token", authToken)
        }
        return try {
            httpClient.newCall(reqBuilder.build()).execute().use { response ->
                if (!response.isSuccessful) {
                    Log.w(TAG, "Gagal unduh file OTA ($fullUrl): HTTP ${response.code}")
                    return false
                }
                val body = response.body ?: return false
                body.byteStream().use { input ->
                    destFile.outputStream().use { output ->
                        input.copyTo(output)
                    }
                }
                true
            }
        } catch (e: Exception) {
            Log.e(TAG, "Kesalahan unduh file OTA: ${e.message}")
            false
        }
    }

    fun pairDevice(
        ctx: Context,
        token: String,
        customBaseUrl: String? = null,
        deviceModel: String? = null,
        osVersion: String? = null
    ): Boolean {
        val cleanToken = token.trim()
        val prevUrl = SecureStorage.getServerUrl(ctx)
        if (!customBaseUrl.isNullOrBlank()) {
            baseUrl = normalizeBaseUrl(customBaseUrl)
            SecureStorage.setServerUrl(ctx, baseUrl)
        }
        val prevToken = SecureStorage.getDeviceToken(ctx)
        SecureStorage.setDeviceToken(ctx, cleanToken)

        val payload = JSONObject().apply {
            put("device_model", deviceModel ?: android.os.Build.MODEL)
            put("os_version", osVersion ?: "Android ${android.os.Build.VERSION.RELEASE}")
        }

        val success = post(ctx, "/device/pair", payload)
        if (success) {
            syncFcmToken(ctx)
        } else {
            SecureStorage.setDeviceToken(ctx, prevToken)
            if (!customBaseUrl.isNullOrBlank() && prevUrl.isNotBlank()) {
                baseUrl = normalizeBaseUrl(prevUrl)
                SecureStorage.setServerUrl(ctx, baseUrl)
            }
        }
        return success
    }

    /**
     * Tukar kode pairing sekali pakai (dari QR atau input manual pendek) dengan token permanen.
     * Token permanen langsung disimpan ke SecureStorage dan tidak pernah ditampilkan di UI.
     */
    fun exchangePairingCode(
        ctx: Context,
        rawCode: String,
        customBaseUrl: String? = null
    ): PairExchangeResult {
        val cleanCode = rawCode.trim()
        if (cleanCode.isEmpty()) {
            return PairExchangeResult(false, "Kode pairing tidak boleh kosong")
        }

        val targetBase = if (!customBaseUrl.isNullOrBlank()) {
            normalizeBaseUrl(customBaseUrl)
        } else {
            resolveBaseUrl(ctx)
        }

        val body = JSONObject().apply {
            put("code", cleanCode)
            put("device_model", "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}".trim())
            put("os_version", android.os.Build.VERSION.RELEASE ?: "")
        }

        val req = Request.Builder()
            .url("$targetBase/device/pair")
            .post(body.toString().toRequestBody(json))
            .build()

        return try {
            httpClient.newCall(req).execute().use { res ->
                val rawBody = res.body?.string().orEmpty()
                if (res.isSuccessful) {
                    val jsonRes = JSONObject(rawBody)
                    val newToken = jsonRes.optString("device_token", "").trim()
                    if (newToken.isEmpty()) {
                        return PairExchangeResult(false, "Server tidak mengembalikan token perangkat")
                    }
                    baseUrl = targetBase
                    SecureStorage.setServerUrl(ctx, targetBase)
                    SecureStorage.setDeviceToken(ctx, newToken)
                    SecureStorage.setLastSyncAt(ctx, System.currentTimeMillis())
                    syncFcmToken(ctx)
                    PairExchangeResult(
                        ok = true,
                        message = "HP anak berhasil terhubung ke server",
                        deviceName = jsonRes.optString("device_name", "").ifBlank { null }
                    )
                } else {
                    val serverMsg = try {
                        JSONObject(rawBody).optString("message", "").ifBlank { null }
                    } catch (_: Exception) {
                        null
                    }
                    val reason = serverMsg ?: when (res.code) {
                        422 -> "Kode pairing tidak valid atau sudah kadaluarsa"
                        429 -> "Terlalu banyak percobaan. Tunggu 1 menit lalu coba lagi."
                        else -> "Gagal menghubungkan (HTTP ${res.code})"
                    }
                    PairExchangeResult(false, reason)
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Kesalahan jaringan saat tukar kode pairing: ${e.message}")
            PairExchangeResult(false, e.message ?: "Gagal menghubungi server")
        }
    }

    fun testConnection(
        ctx: Context,
        customUrl: String? = null,
        customToken: String? = null
    ): ConnectionTestResult {
        val targetBase = if (!customUrl.isNullOrBlank()) normalizeBaseUrl(customUrl) else resolveBaseUrl(ctx)
        val authToken = (customToken?.takeIf { it.isNotBlank() } ?: token(ctx)).trim()
        if (authToken.isBlank()) {
            return ConnectionTestResult(false, 0, 0L, "Token perangkat belum diisi")
        }

        val reqBuilder = Request.Builder()
            .url("$targetBase/device/ping")
            .header("Authorization", "Bearer $authToken")
            .header("X-Device-Token", authToken)
            .get()

        val startNs = System.nanoTime()
        return try {
            httpClient.newCall(reqBuilder.build()).execute().use { res ->
                val latencyMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
                if (res.isSuccessful) {
                    SecureStorage.setLastSyncAt(ctx, System.currentTimeMillis())
                    ConnectionTestResult(true, res.code, latencyMs, "Terhubung ke server")
                } else {
                    val reason = when (res.code) {
                        401 -> "Token tidak valid atau header Authorization ditolak (401)"
                        403 -> "Akses ditolak (403)"
                        404 -> "Endpoint tidak ditemukan, periksa URL Server (404)"
                        in 500..599 -> "Kesalahan internal server (${res.code})"
                        else -> "Status HTTP ${res.code}"
                    }
                    ConnectionTestResult(false, res.code, latencyMs, reason)
                }
            }
        } catch (e: Exception) {
            val latencyMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
            ConnectionTestResult(false, 0, latencyMs, e.message ?: "Gagal menghubungi server")
        }
    }

    fun registerFcm(ctx: Context, fcmToken: String): Boolean =
        post(ctx, "/device/fcm", JSONObject().put("fcm_token", fcmToken))

    /** Ambil token FCM aktif (jika GMS tersedia) dan kirim ke backend setelah pairing. */
    fun syncFcmToken(ctx: Context) {
        if (token(ctx).isBlank()) return
        try {
            com.google.firebase.messaging.FirebaseMessaging.getInstance().token
                .addOnSuccessListener { fcmToken ->
                    if (!fcmToken.isNullOrBlank()) {
                        backgroundExecutor.execute { registerFcm(ctx, fcmToken) }
                    }
                }
        } catch (e: Exception) {
            Log.w(TAG, "FCM tidak tersedia di perangkat ini: ${e.message}")
        }
    }

    fun get(ctx: Context, path: String): String? {
        val authToken = token(ctx)
        val targetBase = resolveBaseUrl(ctx)
        val reqBuilder = Request.Builder()
            .url("$targetBase$path")
            .get()

        if (authToken.isNotBlank()) {
            reqBuilder.header("Authorization", "Bearer $authToken")
            reqBuilder.header("X-Device-Token", authToken)
        }

        val req = reqBuilder.build()
        return try {
            httpClient.newCall(req).execute().use { response ->
                if (response.isSuccessful) {
                    SecureStorage.setLastSyncAt(ctx, System.currentTimeMillis())
                    response.body?.string()
                } else {
                    Log.w(TAG, "Request GET ke $path gagal dengan kode ${response.code}")
                    null
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Kesalahan jaringan saat GET ke $path: ${e.message}")
            null
        }
    }

    data class TimeLimitsPayload(
        val rules: List<TimeLimitRule>,
        val bonusMinutesToday: Int = 0,
        val bonusDate: String? = null
    )

    fun getTimeLimitsPayload(ctx: Context): TimeLimitsPayload? {
        val body = get(ctx, "/device/time-limits") ?: return null
        return try {
            val root = JSONObject(body)
            val arr = root.optJSONArray("rules") ?: return TimeLimitsPayload(emptyList())
            val list = mutableListOf<TimeLimitRule>()
            for (i in 0 until arr.length()) {
                val item = arr.getJSONObject(i)
                val pkg = item.optString("package_name")
                val limit = item.optInt("daily_limit_minutes", 0)
                val weekend = if (item.has("weekend_limit_minutes") && !item.isNull("weekend_limit_minutes")) {
                    item.optInt("weekend_limit_minutes", 0).takeIf { it > 0 }
                } else {
                    null
                }
                if (pkg.isNotEmpty() && limit > 0) {
                    list.add(TimeLimitRule(pkg, limit, weekend))
                }
            }
            val bonusMinutes = root.optInt("bonus_minutes_today", 0).coerceAtLeast(0)
            val bonusDate = root.optString("bonus_date").ifBlank { null }
            TimeLimitsPayload(list, bonusMinutes, bonusDate)
        } catch (e: Exception) {
            Log.e(TAG, "Gagal parse time limits: ${e.message}")
            null
        }
    }

    fun getTimeLimits(ctx: Context): List<TimeLimitRule>? = getTimeLimitsPayload(ctx)?.rules

    fun postTimeLimitUsage(ctx: Context, rules: List<TimeLimitRule>, usageSeconds: Map<String, Long>): Boolean {
        if (token(ctx).isBlank() || rules.isEmpty()) return false
        val arr = org.json.JSONArray()
        for (rule in rules) {
            val sec = usageSeconds[rule.packageName] ?: 0L
            arr.put(
                JSONObject()
                    .put("package_name", rule.packageName)
                    .put("used_seconds", sec)
            )
        }
        return post(ctx, "/device/time-limits/usage", JSONObject().put("usage", arr))
    }

    fun requestTimeExtension(ctx: Context, packageName: String, appName: String, minutes: Int = 15): Boolean {
        if (token(ctx).isBlank()) return false
        return post(
            ctx,
            "/device/time-extension-requests",
            JSONObject()
                .put("package_name", packageName)
                .put("app_name", appName)
                .put("requested_minutes", minutes)
        )
    }

    fun getDowntimes(ctx: Context): List<DowntimeSchedule>? {
        val body = get(ctx, "/device/downtimes") ?: return null
        return try {
            val root = JSONObject(body)
            val arr = root.optJSONArray("downtimes") ?: return emptyList()
            val list = mutableListOf<DowntimeSchedule>()
            for (i in 0 until arr.length()) {
                val item = arr.getJSONObject(i)
                val id = item.optLong("id")
                val name = item.optString("name")
                val start = item.optString("start_time")
                val end = item.optString("end_time")

                val daysArr = item.optJSONArray("days_of_week")
                val days = mutableListOf<Int>()
                if (daysArr != null) {
                    for (j in 0 until daysArr.length()) days.add(daysArr.getInt(j))
                }

                val pkgsArr = item.optJSONArray("blocked_packages")
                val pkgs = mutableListOf<String>()
                if (pkgsArr != null) {
                    for (j in 0 until pkgsArr.length()) pkgs.add(pkgsArr.getString(j))
                }

                if (name.isNotEmpty() && start.isNotEmpty() && end.isNotEmpty()) {
                    list.add(DowntimeSchedule(id, name, start, end, days, pkgs))
                }
            }
            list
        } catch (e: Exception) {
            Log.e(TAG, "Gagal parse downtimes: ${e.message}")
            null
        }
    }

    fun getGeofences(ctx: Context): List<GeofenceZone>? {
        val body = get(ctx, "/device/geofences") ?: return null
        return try {
            val root = JSONObject(body)
            val arr = root.optJSONArray("geofences") ?: return emptyList()
            val list = mutableListOf<GeofenceZone>()
            for (i in 0 until arr.length()) {
                val item = arr.getJSONObject(i)
                val id = item.optLong("id")
                val name = item.optString("name")
                val lat = item.optDouble("latitude")
                val lng = item.optDouble("longitude")
                val radius = item.optInt("radius_meters", 200)

                if (name.isNotEmpty()) {
                    list.add(GeofenceZone(id, name, lat, lng, radius))
                }
            }
            list
        } catch (e: Exception) {
            Log.e(TAG, "Gagal parse geofences: ${e.message}")
            null
        }
    }

    fun sendAlert(
        ctx: Context,
        type: String,
        message: String,
        details: JSONObject? = null
    ): Boolean {
        val payload = JSONObject().apply {
            put("type", type)
            put("message", message)
            if (details != null) {
                put("details", details)
            }
        }
        return post(ctx, "/device/alert", payload)
    }

    fun sendAlertAsync(
        ctx: Context,
        type: String,
        message: String,
        details: JSONObject? = null,
        onResult: ((Boolean) -> Unit)? = null
    ) {
        backgroundExecutor.execute {
            val ok = sendAlert(ctx, type, message, details)
            onResult?.invoke(ok)
        }
    }

    fun sendBatteryStatus(
        ctx: Context,
        level: Int,
        isCharging: Boolean,
        networkType: String? = null,
        networkDetail: String? = null,
        permissionHealth: JSONObject? = null
    ): Boolean {
        val payload = JSONObject().apply {
            put("battery_level", level)
            put("is_charging", isCharging)
            if (!networkType.isNullOrBlank()) {
                put("network_type", networkType)
            }
            if (!networkDetail.isNullOrBlank()) {
                put("network_detail", networkDetail.take(100))
            }
            if (permissionHealth != null) {
                put("permission_health", permissionHealth)
            }
        }
        return post(ctx, "/device/battery", payload)
    }

    fun sendBatteryStatusAsync(
        ctx: Context,
        level: Int,
        isCharging: Boolean,
        onResult: ((Boolean) -> Unit)? = null
    ) {
        backgroundExecutor.execute {
            val ok = sendBatteryStatus(ctx, level, isCharging)
            onResult?.invoke(ok)
        }
    }

    fun sendLocation(
        ctx: Context,
        latitude: Double,
        longitude: Double,
        accuracy: Float? = null,
        provider: String? = null,
        recordedAt: Long? = null
    ): Boolean {
        val payload = JSONObject().apply {
            put("latitude", latitude)
            put("longitude", longitude)
            if (accuracy != null) {
                put("accuracy", accuracy.toDouble())
            }
            if (!provider.isNullOrEmpty()) {
                put("provider", provider)
            }
            if (recordedAt != null) {
                put("recorded_at", recordedAt)
            }
        }
        return post(ctx, "/device/location", payload)
    }

    fun sendLocationAsync(
        ctx: Context,
        latitude: Double,
        longitude: Double,
        accuracy: Float? = null,
        provider: String? = null,
        recordedAt: Long? = null,
        onResult: ((Boolean) -> Unit)? = null
    ) {
        backgroundExecutor.execute {
            val ok = sendLocation(ctx, latitude, longitude, accuracy, provider, recordedAt)
            onResult?.invoke(ok)
        }
    }

    fun fetchDnsConfig(ctx: Context): DnsConfig? {
        val authToken = token(ctx)
        val targetBase = resolveBaseUrl(ctx)
        val reqBuilder = Request.Builder()
            .url("$targetBase/device/dns")
            .get()

        if (authToken.isNotBlank()) {
            reqBuilder.header("Authorization", "Bearer $authToken")
            reqBuilder.header("X-Device-Token", authToken)
        }

        return try {
            httpClient.newCall(reqBuilder.build()).execute().use { res ->
                if (!res.isSuccessful) return null
                SecureStorage.setLastSyncAt(ctx, System.currentTimeMillis())
                val raw = res.body?.string() ?: return null
                val obj = JSONObject(raw)
                val mode = obj.optString("dns_mode", "opportunistic")
                val host = if (obj.isNull("dns_host") || obj.optString("dns_host").isBlank()) null else obj.optString("dns_host")
                DnsConfig(mode, host)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Gagal fetch DNS config: ${e.message}")
            null
        }
    }

    /** Kembalikan daftar aplikasi terpasang (package -> label) selain ParentGuard. */
    fun getLauncherApps(ctx: Context): List<Pair<String, String>> {
        val pm = ctx.packageManager
        val intent = android.content.Intent(android.content.Intent.ACTION_MAIN)
            .addCategory(android.content.Intent.CATEGORY_LAUNCHER)
        val seen = HashSet<String>()
        val result = mutableListOf<Pair<String, String>>()
        for (ri in pm.queryIntentActivities(intent, 0)) {
            val pkg = ri.activityInfo?.packageName ?: continue
            if (pkg == ctx.packageName || !seen.add(pkg)) continue
            val label = ri.loadLabel(pm).toString().trim().ifEmpty { pkg }
            result.add(pkg to label)
        }
        return result.sortedBy { it.second.lowercase() }
    }

    fun postInstalledApps(ctx: Context): Boolean {
        if (token(ctx).isBlank()) return false
        val appsArray = org.json.JSONArray()
        for ((pkg, name) in getLauncherApps(ctx)) {
            appsArray.put(JSONObject().put("package", pkg).put("name", name))
        }
        return post(ctx, "/device/installed-apps", JSONObject().put("apps", appsArray))
    }

    fun ackCommand(ctx: Context, commandId: Long, status: String = "executed", errorMessage: String? = null): Boolean {
        if (commandId <= 0L) return false
        val body = JSONObject().put("status", status)
        if (!errorMessage.isNullOrBlank()) {
            body.put("error_message", errorMessage.take(255))
        }
        return post(ctx, "/device/commands/$commandId/ack", body)
    }

    fun ackCommandAsync(ctx: Context, commandId: Long, status: String = "executed", errorMessage: String? = null) {
        backgroundExecutor.execute {
            ackCommand(ctx, commandId, status, errorMessage)
        }
    }

    fun pollAndExecuteCommands(ctx: Context) {
        val authToken = token(ctx)
        if (authToken.isBlank()) return
        val targetBase = resolveBaseUrl(ctx)

        val req = Request.Builder()
            .url("$targetBase/device/commands")
            .header("Authorization", "Bearer $authToken")
            .header("X-Device-Token", authToken)
            .get()
            .build()

        try {
            httpClient.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return
                SecureStorage.setLastSyncAt(ctx, System.currentTimeMillis())
                val raw = res.body?.string() ?: return
                val list = JSONObject(raw).optJSONArray("commands") ?: return
                for (i in 0 until list.length()) {
                    val obj = list.optJSONObject(i) ?: continue
                    val id = obj.optLong("id", -1L)
                    val map = mutableMapOf<String, String>()
                    val keys = obj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        if (k != "id") {
                            map[k] = obj.optString(k, "")
                        }
                    }
                    try {
                        CommandExecutor.execute(ctx, map)
                        ackCommand(ctx, id, "executed")
                    } catch (e: Exception) {
                        Log.e(TAG, "Gagal eksekusi perintah $id: ${e.message}")
                        ackCommand(ctx, id, "failed", e.message ?: "Gagal eksekusi")
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Gagal polling perintah: ${e.message}")
        }
    }

    fun getChatMessages(ctx: Context, sinceId: Long = 0L, limit: Int = 50): ChatFetchResult? {
        val authToken = token(ctx)
        if (authToken.isBlank()) return null
        val targetBase = resolveBaseUrl(ctx)
        val req = Request.Builder()
            .url("$targetBase/device/messages?since_id=$sinceId&limit=$limit")
            .header("Authorization", "Bearer $authToken")
            .header("X-Device-Token", authToken)
            .get()
            .build()

        return try {
            httpClient.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return null
                val raw = res.body?.string() ?: return null
                val root = JSONObject(raw)
                val arr = root.optJSONArray("messages") ?: org.json.JSONArray()
                val list = mutableListOf<ChatMessage>()
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    list.add(ChatCacheStore.parseMessageJson(o))
                }
                ChatFetchResult(list, root.optInt("unread_count", 0))
            }
        } catch (e: Exception) {
            Log.w(TAG, "Gagal ambil pesan chat: ${e.message}")
            null
        }
    }

    fun sendChatMessage(
        ctx: Context,
        type: String,
        body: String,
        clientUuid: String,
        packageName: String? = null,
    ): ChatSendResult {
        val authToken = token(ctx)
        if (authToken.isBlank()) return ChatSendResult.ValidationError("Perangkat belum dipasangkan.")
        val targetBase = resolveBaseUrl(ctx)
        val payload = JSONObject()
            .put("type", type)
            .put("body", body)
            .put("client_uuid", clientUuid)
        if (!packageName.isNullOrBlank()) {
            payload.put("package_name", packageName)
        }

        val req = Request.Builder()
            .url("$targetBase/device/messages")
            .header("Authorization", "Bearer $authToken")
            .header("X-Device-Token", authToken)
            .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()

        return try {
            httpClient.newCall(req).execute().use { res ->
                val raw = res.body?.string().orEmpty()
                val json = try { JSONObject(raw) } catch (_: Exception) { JSONObject() }
                when {
                    res.isSuccessful -> {
                        val msgObj = json.optJSONObject("message")
                            ?: return ChatSendResult.NetworkError
                        ChatSendResult.Success(ChatCacheStore.parseMessageJson(msgObj))
                    }
                    res.code == 429 -> {
                        val retryHeader = res.header("Retry-After")?.toLongOrNull()
                        val retryBody = json.optLong("retry_after", 10L)
                        val waitSec = (retryHeader ?: retryBody).coerceAtLeast(1L)
                        val errMsg = json.optString("message", "Tunggu $waitSec detik sebelum kirim lagi.")
                        ChatSendResult.RateLimited(waitSec, errMsg)
                    }
                    res.code in 400..499 -> {
                        ChatSendResult.ValidationError(json.optString("message", "Pesan tidak valid."))
                    }
                    else -> ChatSendResult.NetworkError
                }
            }
        } catch (_: Exception) {
            ChatSendResult.NetworkError
        }
    }

    fun markChatRead(ctx: Context, upToId: Long? = null): Boolean {
        val body = JSONObject()
        if (upToId != null && upToId > 0L) {
            body.put("up_to_id", upToId)
        }
        return post(ctx, "/device/messages/read", body)
    }
}
