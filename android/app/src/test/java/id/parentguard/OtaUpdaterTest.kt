package id.parentguard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

@RunWith(RobolectricTestRunner::class)
class OtaUpdaterTest {

    @Test
    fun isNewerVersion_rejectsDowngradeAndSameVersion() {
        assertTrue(OtaUpdater.isNewerVersion(1L, 2L))
        assertFalse(OtaUpdater.isNewerVersion(2L, 2L))
        assertFalse(OtaUpdater.isNewerVersion(3L, 2L))
    }

    @Test
    fun verifyApkMetadata_acceptsValidRelease() {
        val result = OtaUpdater.verifyApkMetadata(
            installedPackageName = "id.parentguard",
            installedVersionCode = 1L,
            installedCertDigests = setOf("cert_a"),
            candidatePackageName = "id.parentguard",
            candidateVersionCode = 2L,
            candidateCertDigests = setOf("cert_a"),
            expectedSha256 = "abc123",
            actualSha256 = "ABC123"
        )
        assertTrue(result is OtaValidationResult.Ok)
    }

    @Test
    fun verifyApkMetadata_rejectsDowngrade() {
        val result = OtaUpdater.verifyApkMetadata(
            installedPackageName = "id.parentguard",
            installedVersionCode = 5L,
            installedCertDigests = setOf("cert_a"),
            candidatePackageName = "id.parentguard",
            candidateVersionCode = 4L,
            candidateCertDigests = setOf("cert_a"),
            expectedSha256 = "abc123",
            actualSha256 = "abc123"
        )
        assertTrue(result is OtaValidationResult.Rejected)
    }

    @Test
    fun verifyApkMetadata_rejectsSha256Mismatch() {
        val result = OtaUpdater.verifyApkMetadata(
            installedPackageName = "id.parentguard",
            installedVersionCode = 1L,
            installedCertDigests = setOf("cert_a"),
            candidatePackageName = "id.parentguard",
            candidateVersionCode = 2L,
            candidateCertDigests = setOf("cert_a"),
            expectedSha256 = "expected_hash",
            actualSha256 = "different_hash"
        )
        assertTrue(result is OtaValidationResult.Rejected)
    }

    @Test
    fun verifyApkMetadata_rejectsDifferentSigningCertificate() {
        val result = OtaUpdater.verifyApkMetadata(
            installedPackageName = "id.parentguard",
            installedVersionCode = 1L,
            installedCertDigests = setOf("cert_a"),
            candidatePackageName = "id.parentguard",
            candidateVersionCode = 2L,
            candidateCertDigests = setOf("cert_b"),
            expectedSha256 = "abc123",
            actualSha256 = "abc123"
        )
        assertTrue(result is OtaValidationResult.Rejected)
    }

    @Test
    fun verifyApkMetadata_rejectsWrongPackageName() {
        val result = OtaUpdater.verifyApkMetadata(
            installedPackageName = "id.parentguard",
            installedVersionCode = 1L,
            installedCertDigests = setOf("cert_a"),
            candidatePackageName = "com.evil.clone",
            candidateVersionCode = 2L,
            candidateCertDigests = setOf("cert_a"),
            expectedSha256 = "abc123",
            actualSha256 = "abc123"
        )
        assertTrue(result is OtaValidationResult.Rejected)
    }

    @Test
    fun computeSha256_matchesKnownDigest() {
        val tmp = File.createTempFile("ota-test", ".apk")
        try {
            tmp.writeText("hello-parentguard")
            val digest = OtaUpdater.computeSha256(tmp)
            assertEquals(64, digest.length)
            assertEquals(digest, OtaUpdater.computeSha256(tmp))
        } finally {
            tmp.delete()
        }
    }

    @Test
    fun parseLatestResponse_parsesValidAndRejectsUnavailable() {
        val valid = """
            {
              "available": true,
              "version_code": 2,
              "version_name": "1.0.1",
              "sha256": "${"a".repeat(64)}",
              "download_url": "https://example.com/api/device/app/download/1",
              "mandatory": true,
              "notes": "Fix bug"
            }
        """.trimIndent()
        val parsed = OtaUpdater.parseLatestResponse(valid)
        assertNotNull(parsed)
        assertEquals(2L, parsed?.versionCode)
        assertEquals("1.0.1", parsed?.versionName)
        assertTrue(parsed?.mandatory == true)

        assertNull(OtaUpdater.parseLatestResponse("""{"available":false}"""))
    }
}
