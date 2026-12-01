package id.parentguard

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest

data class ReleaseInfo(
    val versionCode: Long,
    val versionName: String,
    val sha256: String,
    val downloadUrl: String,
    val mandatory: Boolean = false,
    val notes: String? = null
)

sealed class OtaValidationResult {
    object Ok : OtaValidationResult()
    data class Rejected(val reason: String) : OtaValidationResult()
}

/**
 * Utilitas murni + installer OTA untuk ParentGuard sebagai Device Owner.
 */
object OtaUpdater {
    private const val TAG = "OtaUpdater"
    const val ACTION_INSTALL_STATUS = "id.parentguard.action.OTA_INSTALL_STATUS"

    fun isNewerVersion(installedCode: Long, candidateCode: Long): Boolean =
        candidateCode > installedCode

    fun parseLatestResponse(rawJson: String): ReleaseInfo? {
        return try {
            val json = JSONObject(rawJson)
            if (!json.optBoolean("available", false)) return null
            val code = json.optLong("version_code", -1L)
            val name = json.optString("version_name", "").trim()
            val sha = json.optString("sha256", "").trim().lowercase()
            val url = json.optString("download_url", "").trim()
            if (code <= 0 || name.isEmpty() || sha.length != 64 || url.isEmpty()) return null
            ReleaseInfo(
                versionCode = code,
                versionName = name,
                sha256 = sha,
                downloadUrl = url,
                mandatory = json.optBoolean("mandatory", false),
                notes = json.optString("notes", "").takeIf { it.isNotBlank() }
            )
        } catch (e: Exception) {
            Log.w(TAG, "Gagal parse respons OTA: ${e.message}")
            null
        }
    }

    fun computeSha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buf = ByteArray(8192)
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                digest.update(buf, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun verifyApkMetadata(
        installedPackageName: String,
        installedVersionCode: Long,
        installedCertDigests: Set<String>,
        candidatePackageName: String?,
        candidateVersionCode: Long,
        candidateCertDigests: Set<String>,
        expectedSha256: String,
        actualSha256: String
    ): OtaValidationResult {
        if (!actualSha256.equals(expectedSha256.trim(), ignoreCase = true)) {
            return OtaValidationResult.Rejected("SHA-256 APK tidak cocok")
        }
        if (candidatePackageName.isNullOrBlank() || candidatePackageName != installedPackageName) {
            return OtaValidationResult.Rejected("Package name APK tidak cocok ($candidatePackageName)")
        }
        if (!isNewerVersion(installedVersionCode, candidateVersionCode)) {
            return OtaValidationResult.Rejected("Downgrade ditolak ($candidateVersionCode <= $installedVersionCode)")
        }
        if (installedCertDigests.isEmpty() || candidateCertDigests.isEmpty() ||
            installedCertDigests != candidateCertDigests
        ) {
            return OtaValidationResult.Rejected("Sertifikat penanda tangan APK berbeda")
        }
        return OtaValidationResult.Ok
    }

    fun verifyDownloadedApk(
        ctx: Context,
        apkFile: File,
        expectedVersionCode: Long,
        expectedSha256: String
    ): OtaValidationResult {
        if (!apkFile.exists() || apkFile.length() <= 0L) {
            return OtaValidationResult.Rejected("File APK kosong atau tidak ditemukan")
        }

        val actualSha = computeSha256(apkFile)
        if (!actualSha.equals(expectedSha256.trim(), ignoreCase = true)) {
            return OtaValidationResult.Rejected("SHA-256 APK tidak cocok")
        }

        val pm = ctx.packageManager
        val installedInfo = getPackageInfoWithSignatures(pm, ctx.packageName)
            ?: return OtaValidationResult.Rejected("Gagal membaca info paket terpasang")
        val installedCode = getVersionCodeCompat(installedInfo)
        val installedCerts = extractCertDigests(installedInfo)

        val archiveInfo = getArchiveInfoWithSignatures(pm, apkFile.absolutePath)
            ?: return OtaValidationResult.Rejected("File APK tidak valid atau korup")
        val archiveCode = getVersionCodeCompat(archiveInfo)
        val archiveCerts = extractCertDigests(archiveInfo)

        if (archiveCode != expectedVersionCode) {
            return OtaValidationResult.Rejected("versionCode APK ($archiveCode) tidak sesuai rilis ($expectedVersionCode)")
        }

        return verifyApkMetadata(
            installedPackageName = ctx.packageName,
            installedVersionCode = installedCode,
            installedCertDigests = installedCerts,
            candidatePackageName = archiveInfo.packageName,
            candidateVersionCode = archiveCode,
            candidateCertDigests = archiveCerts,
            expectedSha256 = expectedSha256,
            actualSha256 = actualSha
        )
    }

    @Suppress("DEPRECATION")
    private fun getPackageInfoWithSignatures(pm: PackageManager, packageName: String): PackageInfo? {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pm.getPackageInfo(packageName, PackageManager.GET_SIGNING_CERTIFICATES)
            } else {
                pm.getPackageInfo(packageName, PackageManager.GET_SIGNATURES)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Gagal membaca PackageInfo $packageName: ${e.message}")
            null
        }
    }

    @Suppress("DEPRECATION")
    private fun getArchiveInfoWithSignatures(pm: PackageManager, apkPath: String): PackageInfo? {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pm.getPackageArchiveInfo(
                    apkPath,
                    PackageManager.GET_SIGNING_CERTIFICATES or PackageManager.GET_SIGNATURES
                )
            } else {
                pm.getPackageArchiveInfo(apkPath, PackageManager.GET_SIGNATURES)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Gagal membaca APK archive: ${e.message}")
            null
        }
    }

    @Suppress("DEPRECATION")
    fun getVersionCodeCompat(info: PackageInfo): Long {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.longVersionCode
        } else {
            info.versionCode.toLong()
        }
    }

    @Suppress("DEPRECATION")
    fun extractCertDigests(info: PackageInfo): Set<String> {
        val signatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val signingInfo = info.signingInfo
            val fromSigningInfo = if (signingInfo != null) {
                if (signingInfo.hasMultipleSigners()) signingInfo.apkContentsSigners
                else signingInfo.signingCertificateHistory
            } else {
                null
            }
            if (!fromSigningInfo.isNullOrEmpty()) fromSigningInfo else info.signatures
        } else {
            info.signatures
        } ?: return emptySet()

        val md = MessageDigest.getInstance("SHA-256")
        return signatures.map { sig ->
            md.reset()
            md.digest(sig.toByteArray()).joinToString("") { "%02x".format(it) }
        }.toSet()
    }

    fun installApkSilently(ctx: Context, apkFile: File): Pair<Boolean, String?> {
        return try {
            val installer = ctx.packageManager.packageInstaller
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
            params.setAppPackageName(ctx.packageName)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            }
            val sessionId = installer.createSession(params)
            val session = installer.openSession(sessionId)

            session.use { activeSession ->
                activeSession.openWrite("parentguard_ota.apk", 0, apkFile.length()).use { out ->
                    FileInputStream(apkFile).use { input ->
                        input.copyTo(out)
                    }
                    activeSession.fsync(out)
                }

                val intent = Intent(ctx, PackageReplacedReceiver::class.java).apply {
                    action = ACTION_INSTALL_STATUS
                }
                val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
                } else {
                    PendingIntent.FLAG_UPDATE_CURRENT
                }
                val pendingIntent = PendingIntent.getBroadcast(ctx, sessionId, intent, flags)
                activeSession.commit(pendingIntent.intentSender)
            }
            true to null
        } catch (e: Exception) {
            Log.e(TAG, "Gagal memulai sesi PackageInstaller: ${e.message}")
            false to (e.message ?: "Gagal memulai sesi PackageInstaller")
        }
    }
}
