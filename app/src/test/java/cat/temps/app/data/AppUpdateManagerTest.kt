package cat.temps.app.data

import cat.temps.app.data.remote.HttpClientFactory
import cat.temps.app.data.update.AppReleaseInfo
import cat.temps.app.data.update.AppUpdateApi
import cat.temps.app.data.update.AppUpdateCheckResult
import cat.temps.app.data.update.AppVersionComparator
import cat.temps.app.data.update.GitHubReleaseAssetDto
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

class AppUpdateManagerTest {

    private val jsonHeaders = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString())

    @Test
    fun versionComparator_comparesSemanticVersionsCorrectly() {
        assertTrue(AppVersionComparator.isNewer("1.2.0", "1.1.0"))
        assertTrue(AppVersionComparator.isNewer("v1.10.0", "1.2.0"))
        assertTrue(AppVersionComparator.isNewer("2.0.0", "1.9.9"))
        assertFalse(AppVersionComparator.isNewer("v1.1.0", "1.1.0"))
        assertFalse(AppVersionComparator.isNewer("1.0.9", "1.1.0"))
        assertTrue(AppVersionComparator.isNewer("v1.1.1-rc1", "1.1.0"))
    }

    @Test
    fun selectApkAsset_prefersReleaseApkAndRejectsUntrustedOrHttpUrls() {
        val assets = listOf(
            GitHubReleaseAssetDto(
                name = "checksums.txt",
                browserDownloadUrl = "https://github.com/truitaderiu/Temps/releases/download/v1.2.0/checksums.txt",
                size = 128L,
            ),
            GitHubReleaseAssetDto(
                name = "evil.apk",
                browserDownloadUrl = "https://example.com/evil.apk",
                size = 10_000L,
            ),
            GitHubReleaseAssetDto(
                name = "insecure.apk",
                browserDownloadUrl = "http://github.com/truitaderiu/Temps/releases/download/v1.2.0/insecure.apk",
                size = 10_000L,
            ),
            GitHubReleaseAssetDto(
                name = "debug-other.apk",
                browserDownloadUrl = "https://github.com/truitaderiu/Temps/releases/download/v1.2.0/debug-other.apk",
                size = 10_000L,
            ),
            GitHubReleaseAssetDto(
                name = "Temps-v1.2.0.apk",
                browserDownloadUrl = "https://github.com/truitaderiu/Temps/releases/download/v1.2.0/Temps-v1.2.0.apk",
                size = 12_345L,
            ),
        )

        val selected = AppVersionComparator.selectApkAsset(assets)
        assertNotNull(selected)
        assertEquals("Temps-v1.2.0.apk", selected!!.name)

        val onlyBad = assets.take(3)
        assertNull(AppVersionComparator.selectApkAsset(onlyBad))
    }

    @Test
    fun checkLatestRelease_returnsUpdateAvailableForNewerRelease() = runTest {
        val client = HttpClientFactory.create(
            MockEngine {
                respond(
                    content = """
                        {
                          "tag_name": "v1.2.0",
                          "name": "Temps 1.2.0",
                          "body": "- Millores generals",
                          "draft": false,
                          "prerelease": false,
                          "html_url": "https://github.com/truitaderiu/Temps/releases/tag/v1.2.0",
                          "assets": [
                            {
                              "name": "Temps-v1.2.0.apk",
                              "browser_download_url": "https://github.com/truitaderiu/Temps/releases/download/v1.2.0/Temps-v1.2.0.apk",
                              "size": 11400000
                            }
                          ]
                        }
                    """.trimIndent(),
                    status = HttpStatusCode.OK,
                    headers = jsonHeaders,
                )
            }
        )
        val api = AppUpdateApi(client, fallbackManifestUrl = null)

        val result = api.checkLatestRelease("1.1.0")
        assertTrue(result is AppUpdateCheckResult.UpdateAvailable)
        val release = (result as AppUpdateCheckResult.UpdateAvailable).release
        assertEquals("1.2.0", release.versionName)
        assertEquals("Temps-v1.2.0.apk", release.apkFileName)
        assertEquals(11_400_000L, release.apkSizeBytes)
    }

    @Test
    fun checkLatestRelease_handlesSameVersion404AndMissingApk() = runTest {
        val sameVersionApi = AppUpdateApi(
            HttpClientFactory.create(
                MockEngine {
                    respond(
                        content = """{"tag_name": "v1.1.0", "assets": []}""",
                        status = HttpStatusCode.OK,
                        headers = jsonHeaders,
                    )
                }
            ),
            fallbackManifestUrl = null,
        )
        val sameResult = sameVersionApi.checkLatestRelease("1.1.0")
        assertTrue(sameResult is AppUpdateCheckResult.UpToDate)
        assertEquals("1.1.0", (sameResult as AppUpdateCheckResult.UpToDate).latestVersion)

        val notFoundApi = AppUpdateApi(
            HttpClientFactory.create(
                MockEngine {
                    respond(
                        content = """{"message": "Not Found"}""",
                        status = HttpStatusCode.NotFound,
                        headers = jsonHeaders,
                    )
                }
            ),
            fallbackManifestUrl = null,
        )
        val notFoundResult = notFoundApi.checkLatestRelease("1.1.0")
        assertTrue(notFoundResult is AppUpdateCheckResult.UpToDate)
        assertNull((notFoundResult as AppUpdateCheckResult.UpToDate).latestVersion)

        val noApkApi = AppUpdateApi(
            HttpClientFactory.create(
                MockEngine {
                    respond(
                        content = """{"tag_name": "v1.3.0", "assets": []}""",
                        status = HttpStatusCode.OK,
                        headers = jsonHeaders,
                    )
                }
            ),
            fallbackManifestUrl = null,
        )
        val noApkResult = noApkApi.checkLatestRelease("1.1.0")
        assertTrue(noApkResult is AppUpdateCheckResult.Error)
    }

    @Test
    fun checkLatestRelease_usesPagesFallbackWhenReleases404AndPicksNewerVersion() = runTest {
        val fallbackClient = HttpClientFactory.create(
            MockEngine { request ->
                if (request.url.toString() == AppUpdateApi.GITHUB_LATEST_RELEASE_URL) {
                    respond(
                        content = """{"message": "Not Found"}""",
                        status = HttpStatusCode.NotFound,
                        headers = jsonHeaders,
                    )
                } else {
                    respond(
                        content = """
                            {
                              "tag_name": "v1.1.1",
                              "name": "Temps v1.1.1 (prova OTA)",
                              "body": "Prova d'actualització sense USB",
                              "draft": false,
                              "prerelease": false,
                              "html_url": "https://truitaderiu.github.io/Temps/",
                              "assets": [
                                {
                                  "name": "Temps-v1.1.1.apk",
                                  "browser_download_url": "https://truitaderiu.github.io/Temps/updates/Temps-v1.1.1.apk",
                                  "size": 6800000
                                }
                              ]
                            }
                        """.trimIndent(),
                        status = HttpStatusCode.OK,
                        headers = jsonHeaders,
                    )
                }
            }
        )
        val fallbackResult = AppUpdateApi(fallbackClient).checkLatestRelease("1.1.0")
        assertTrue(fallbackResult is AppUpdateCheckResult.UpdateAvailable)
        assertEquals("1.1.1", (fallbackResult as AppUpdateCheckResult.UpdateAvailable).release.versionName)

        val bothClient = HttpClientFactory.create(
            MockEngine { request ->
                if (request.url.toString() == AppUpdateApi.GITHUB_LATEST_RELEASE_URL) {
                    respond(
                        content = """
                            {
                              "tag_name": "v1.1.2",
                              "name": "Temps v1.1.2",
                              "assets": [
                                {
                                  "name": "Temps-v1.1.2.apk",
                                  "browser_download_url": "https://github.com/truitaderiu/Temps/releases/download/v1.1.2/Temps-v1.1.2.apk",
                                  "size": 6900000
                                }
                              ]
                            }
                        """.trimIndent(),
                        status = HttpStatusCode.OK,
                        headers = jsonHeaders,
                    )
                } else {
                    respond(
                        content = """
                            {
                              "tag_name": "v1.1.1",
                              "name": "Temps v1.1.1",
                              "assets": [
                                {
                                  "name": "Temps-v1.1.1.apk",
                                  "browser_download_url": "https://truitaderiu.github.io/Temps/updates/Temps-v1.1.1.apk",
                                  "size": 6800000
                                }
                              ]
                            }
                        """.trimIndent(),
                        status = HttpStatusCode.OK,
                        headers = jsonHeaders,
                    )
                }
            }
        )
        val bothResult = AppUpdateApi(bothClient).checkLatestRelease("1.1.0")
        assertTrue(bothResult is AppUpdateCheckResult.UpdateAvailable)
        assertEquals("1.1.2", (bothResult as AppUpdateCheckResult.UpdateAvailable).release.versionName)
    }

    @Test
    fun downloadApkToDirectory_verifiesZipMagicBytesAndReportsProgress() = runTest {
        val fakeApk = byteArrayOf(0x50, 0x4B, 0x03, 0x04) + ByteArray(2048) { 0x41 }
        val release = AppReleaseInfo(
            versionName = "1.2.0",
            tagName = "v1.2.0",
            title = "Temps 1.2.0",
            releaseNotes = "",
            apkDownloadUrl = "https://github.com/truitaderiu/Temps/releases/download/v1.2.0/Temps-v1.2.0.apk",
            apkFileName = "Temps-v1.2.0.apk",
            apkSizeBytes = fakeApk.size.toLong(),
            releasePageUrl = "https://github.com/truitaderiu/Temps/releases/tag/v1.2.0",
        )
        val tempDir = Files.createTempDirectory("temps-update-test").toFile()
        try {
            var lastBytes = 0L
            val okApi = AppUpdateApi(
                HttpClientFactory.create(
                    MockEngine {
                        respond(
                            content = fakeApk,
                            status = HttpStatusCode.OK,
                            headers = headersOf(
                                HttpHeaders.ContentType to listOf(ContentType.Application.OctetStream.toString()),
                                HttpHeaders.ContentLength to listOf(fakeApk.size.toString()),
                            ),
                        )
                    }
                )
            )

            val okResult = okApi.downloadApkToDirectory(release, tempDir) { read, _ ->
                lastBytes = read
            }
            assertTrue(okResult.isSuccess)
            val file = okResult.getOrThrow()
            assertTrue(file.exists())
            assertEquals(fakeApk.size.toLong(), file.length())
            assertEquals(fakeApk.size.toLong(), lastBytes)

            val badApi = AppUpdateApi(
                HttpClientFactory.create(
                    MockEngine {
                        respond(
                            content = "<html>Not an APK</html>".toByteArray(),
                            status = HttpStatusCode.OK,
                            headers = headersOf(HttpHeaders.ContentType, ContentType.Text.Html.toString()),
                        )
                    }
                )
            )
            val badResult = badApi.downloadApkToDirectory(release, tempDir) { _, _ -> }
            assertTrue(badResult.isFailure)
        } finally {
            tempDir.deleteRecursively()
        }
    }
}
