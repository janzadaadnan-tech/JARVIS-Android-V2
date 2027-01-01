package com.jarvis.assistant

import android.app.Application
import android.content.pm.PackageInfo
import android.content.pm.Signature
import androidx.test.core.app.ApplicationProvider
import com.jarvis.assistant.config.JarvisConfig
import com.jarvis.assistant.update.ApkVerificationResult
import com.jarvis.assistant.update.AppUpdateManager
import com.jarvis.assistant.update.ReleaseInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AppUpdateManagerTest {

    @Test
    fun `allows only HTTPS GitHub release URLs and blocks unsafe targets`() {
        assertTrue(AppUpdateManager.isAllowedGitHubUrl("https://api.github.com/repos/janzadaadnan-tech/JARVIS-Android-V2/releases/latest"))
        assertTrue(AppUpdateManager.isAllowedGitHubUrl("https://github.com/janzadaadnan-tech/JARVIS-Android-V2/releases/download/v2.2-b4/app.apk"))
        assertTrue(AppUpdateManager.isAllowedGitHubUrl("https://objects.githubusercontent.com/github-production-release-asset/12345"))
        assertTrue(AppUpdateManager.isAllowedGitHubUrl("https://release-assets.githubusercontent.com/foo"))

        assertFalse(AppUpdateManager.isAllowedGitHubUrl("http://api.github.com/repos/janzadaadnan-tech/JARVIS-Android-V2/releases/latest"))
        assertFalse(AppUpdateManager.isAllowedGitHubUrl("https://evil.example.com/jarvis.apk"))
        assertFalse(AppUpdateManager.isAllowedGitHubUrl("https://user:pass@github.com/foo/bar.apk"))
        assertFalse(AppUpdateManager.isAllowedGitHubUrl("file:///data/local/tmp/update.apk"))
        assertFalse(AppUpdateManager.isAllowedGitHubUrl("javascript:alert(1)"))
    }

    @Test
    fun `parses GitHub release JSON preferring release APK and extracting versionCode and sha256`() {
        val digest = "a".repeat(64)
        val json = """
            {
              "tag_name": "v2.2-b4",
              "draft": false,
              "html_url": "https://github.com/janzadaadnan-tech/JARVIS-Android-V2/releases/tag/v2.2-b4",
              "published_at": "2026-12-23T10:00:00Z",
              "body": "Bug fixes\n- **versionCode**: 4\n- Keyboard polish",
              "assets": [
                {
                  "name": "app-debug.apk",
                  "browser_download_url": "https://github.com/janzadaadnan-tech/JARVIS-Android-V2/releases/download/v2.2-b4/app-debug.apk",
                  "size": 1000000
                },
                {
                  "name": "JARVIS-Android-V2-v2.2-b4.apk",
                  "browser_download_url": "https://github.com/janzadaadnan-tech/JARVIS-Android-V2/releases/download/v2.2-b4/JARVIS-Android-V2-v2.2-b4.apk",
                  "size": 17500000,
                  "digest": "sha256:$digest"
                },
                {
                  "name": "JARVIS-Android-V2-v2.2-b4.apk.sha256",
                  "browser_download_url": "https://github.com/janzadaadnan-tech/JARVIS-Android-V2/releases/download/v2.2-b4/JARVIS-Android-V2-v2.2-b4.apk.sha256",
                  "size": 96
                }
              ]
            }
        """.trimIndent()

        val release = AppUpdateManager.parseReleaseJson(json)
        assertNotNull(release)
        release!!
        assertEquals("v2.2-b4", release.tagName)
        assertEquals("2.2", release.versionName)
        assertEquals(4, release.versionCode)
        assertEquals("JARVIS-Android-V2-v2.2-b4.apk", release.apkName)
        assertEquals(17500000L, release.apkSizeBytes)
        assertEquals(digest, release.apkSha256)
    }

    @Test
    fun `rejects draft release and non-APK assets`() {
        val draftJson = """
            {
              "tag_name": "v2.5-b9",
              "draft": true,
              "assets": [
                {"name": "jarvis.apk", "browser_download_url": "https://github.com/a/b/releases/download/v2.5/jarvis.apk", "size": 5000}
              ]
            }
        """.trimIndent()
        assertNull(AppUpdateManager.parseReleaseJson(draftJson))

        val noApkJson = """
            {
              "tag_name": "v2.5-b9",
              "draft": false,
              "assets": [
                {"name": "notes.txt", "browser_download_url": "https://github.com/a/b/releases/download/v2.5/notes.txt", "size": 500}
              ]
            }
        """.trimIndent()
        assertNull(AppUpdateManager.parseReleaseJson(noApkJson))
    }

    @Test
    fun `compares versionCode first and falls back to semantic version comparison`() {
        assertTrue(AppUpdateManager.compareSemanticVersions("2.1", "2.10") > 0)
        assertTrue(AppUpdateManager.compareSemanticVersions("2.0", "2.0.1") > 0)
        assertEquals(0, AppUpdateManager.compareSemanticVersions("v2.1", "2.1.0"))
        assertTrue(AppUpdateManager.compareSemanticVersions("2.2", "2.1") < 0)

        val higherCode = ReleaseInfo("v2.1-b4", "2.1", 4, "", "a.apk", "https://github.com/a.apk", 10L, null, "https://github.com", "")
        val equalCode = higherCode.copy(versionCode = 3, versionName = "9.9")
        val noCodeNewerName = higherCode.copy(versionCode = null, versionName = "2.2")
        val noCodeSameName = higherCode.copy(versionCode = null, versionName = "2.1")

        assertTrue(AppUpdateManager.isUpdateAvailable("2.1", 3, higherCode))
        assertFalse(AppUpdateManager.isUpdateAvailable("2.1", 3, equalCode))
        assertTrue(AppUpdateManager.isUpdateAvailable("2.1", 3, noCodeNewerName))
        assertFalse(AppUpdateManager.isUpdateAvailable("2.1", 3, noCodeSameName))
    }

    @Test
    fun `sanitizes APK filenames against path traversal`() {
        assertEquals("evil.apk", AppUpdateManager.sanitizeApkFileName("../../etc/evil.apk"))
        assertEquals("jarvis_update.apk", AppUpdateManager.sanitizeApkFileName("jarvis update"))
        assertEquals("JARVIS-v2.2-b4.apk", AppUpdateManager.sanitizeApkFileName("JARVIS-v2.2-b4.apk"))
    }

    @Test
    fun `extracts cert SHA-256 and blocks path escape in installer`() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val manager = AppUpdateManager(context)
        val outsideFile = File(context.filesDir, "outside.apk").apply { writeText("fake") }
        val res = manager.launchApkInstaller(outsideFile.absolutePath)
        assertTrue(res is com.jarvis.assistant.data.model.PhoneActionResult.Failed)
        outsideFile.delete()

        @Suppress("DEPRECATION")
        val pkgInfo = PackageInfo().apply {
            signatures = arrayOf(Signature("test-cert-bytes".toByteArray()))
        }
        val sha = AppUpdateManager.extractFirstCertSha256(pkgInfo)
        assertNotNull(sha)
        assertEquals(64, sha!!.length)
        assertTrue(AppUpdateManager.formatCertFingerprintShort(sha).contains("..."))

        // Preserve existing Worker URL and repo identity
        assertEquals("https://jarvis-ai-backend.jarvisbackend.workers.dev", JarvisConfig.DEFAULT_WORKER_URL)
        assertEquals(
            "https://api.github.com/repos/janzadaadnan-tech/JARVIS-Android-V2/releases/latest",
            JarvisConfig.GITHUB_LATEST_RELEASE_URL
        )
    }

    @Test
    fun `verifyDownloadedApk rejects missing or unreadable files cleanly`() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val manager = AppUpdateManager(context)
        val badFile = File(context.cacheDir, "updates/corrupt.apk").apply {
            parentFile?.mkdirs()
            writeBytes(ByteArray(2048) { 1 })
        }
        val result = manager.verifyDownloadedApk(badFile, currentVersionCode = 3)
        assertTrue(result is ApkVerificationResult.Invalid)
        badFile.delete()
    }
}
