package id.parentguard.admin.util

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import id.parentguard.admin.BuildConfig
import id.parentguard.admin.data.api.ApiClient
import id.parentguard.admin.data.local.SecurePrefs
import id.parentguard.admin.data.model.AdminAppReleaseResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

sealed class AdminUpdateCheckResult {
    data class UpdateAvailable(val release: AdminAppReleaseResponse) : AdminUpdateCheckResult()
    data object UpToDate : AdminUpdateCheckResult()
    data class Error(val message: String) : AdminUpdateCheckResult()
}

object AdminAppUpdater {

    suspend fun checkForUpdate(prefs: SecurePrefs): AdminUpdateCheckResult = withContext(Dispatchers.IO) {
        try {
            val res = ApiClient.create(prefs).getLatestAdminRelease()
            if (!res.isSuccessful) {
                return@withContext AdminUpdateCheckResult.Error("Gagal memeriksa pembaruan (HTTP ${res.code()}).")
            }
            val body = res.body()
            if (body == null || !body.available || body.versionCode <= BuildConfig.VERSION_CODE) {
                AdminUpdateCheckResult.UpToDate
            } else {
                AdminUpdateCheckResult.UpdateAvailable(body)
            }
        } catch (e: Exception) {
            AdminUpdateCheckResult.Error(e.message ?: "Gagal memeriksa pembaruan.")
        }
    }

    suspend fun downloadAndPromptInstall(
        context: Context,
        prefs: SecurePrefs,
        release: AdminAppReleaseResponse,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val url = release.downloadUrl?.takeIf { it.isNotBlank() }
                ?: error("URL unduhan tidak tersedia.")
            val token = prefs.authToken?.takeIf { it.isNotBlank() }
                ?: error("Sesi login tidak ditemukan.")

            val client = OkHttpClient.Builder()
                .connectTimeout(20, TimeUnit.SECONDS)
                .readTimeout(120, TimeUnit.SECONDS)
                .build()

            val request = Request.Builder()
                .url(url)
                .header("Authorization", "Bearer $token")
                .header("Accept", "application/vnd.android.package-archive")
                .build()

            val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
            updatesDir.listFiles()?.forEach { it.delete() }
            val apkFile = File(updatesDir, "parentguard-admin-${release.versionName ?: release.versionCode}.apk")

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    error("Gagal mengunduh APK (HTTP ${response.code}).")
                }
                val body = response.body ?: error("Respons unduhan kosong.")
                apkFile.outputStream().use { out ->
                    body.byteStream().copyTo(out)
                }
            }

            val expectedSha = release.sha256?.trim()?.lowercase()
            if (!expectedSha.isNullOrBlank()) {
                val actualSha = computeSha256(apkFile)
                if (actualSha != expectedSha) {
                    apkFile.delete()
                    error("SHA-256 APK tidak cocok.")
                }
            }

            withContext(Dispatchers.Main) {
                val uri = FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    apkFile,
                )
                val installIntent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, "application/vnd.android.package-archive")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(installIntent)
            }
        }
    }

    private fun computeSha256(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(8192)
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                md.update(buf, 0, read)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}
