package id.parentguard

import org.json.JSONObject
import java.net.URI

/**
 * Parser dan validator payload QR pairing:
 * {"v":1,"s":"https://<host-server>","c":"<kode acak 10+ karakter>"}
 */
object QrPayloadParser {

    sealed class Result {
        data class Valid(val serverUrl: String, val code: String) : Result()
        data class Invalid(val reason: String) : Result()
    }

    private val hostPattern = Regex("^[a-zA-Z0-9.-]+$")
    private val codeCleanPattern = Regex("[^A-Za-z0-9]")

    fun parse(raw: String?): Result {
        if (raw.isNullOrBlank()) {
            return Result.Invalid("Kode QR kosong")
        }

        val json = try {
            JSONObject(raw.trim())
        } catch (_: Exception) {
            return Result.Invalid("Format QR bukan JSON yang valid")
        }

        val version = json.optInt("v", -1)
        if (version != 1) {
            return Result.Invalid("Versi payload QR tidak didukung")
        }

        val rawServer = json.optString("s", "").trim()
        if (rawServer.isEmpty()) {
            return Result.Invalid("Alamat server tidak ditemukan di QR")
        }

        val uri = try {
            URI(rawServer)
        } catch (_: Exception) {
            return Result.Invalid("Alamat server di QR tidak valid")
        }

        if (!"https".equals(uri.scheme, ignoreCase = true)) {
            return Result.Invalid("Alamat server wajib menggunakan HTTPS")
        }

        if (!uri.userInfo.isNullOrEmpty()) {
            return Result.Invalid("Alamat server tidak boleh memuat kredensial")
        }

        val host = uri.host?.trim().orEmpty()
        if (host.isEmpty() || !hostPattern.matches(host) || host.startsWith(".") || host.endsWith(".")) {
            return Result.Invalid("Host server di QR tidak valid")
        }

        val rawCode = json.optString("c", "").trim()
        val normalizedCode = rawCode.replace(codeCleanPattern, "").uppercase()
        if (normalizedCode.length < 10 || normalizedCode.length > 32) {
            return Result.Invalid("Kode pairing di QR tidak valid")
        }

        val portPart = if (uri.port > 0) ":${uri.port}" else ""
        val cleanServer = "https://$host$portPart"

        return Result.Valid(serverUrl = cleanServer, code = normalizedCode)
    }
}
