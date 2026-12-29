package cat.temps.app.data.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.runtime.Immutable
import androidx.core.content.FileProvider
import cat.temps.app.BuildConfig
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.ClientRequestException
import io.ktor.client.plugins.timeout
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentLength
import io.ktor.utils.io.jvm.javaio.toInputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.io.File
import java.io.FileOutputStream
import java.net.URI

@Serializable
data class GitHubReleaseDto(
    @SerialName("tag_name")
    val tagName: String = "",
    val name: String? = null,
    val body: String? = null,
    val draft: Boolean = false,
    val prerelease: Boolean = false,
    @SerialName("html_url")
    val htmlUrl: String = "",
    val assets: List<GitHubReleaseAssetDto> = emptyList(),
)

@Serializable
data class GitHubReleaseAssetDto(
    val name: String = "",
    @SerialName("browser_download_url")
    val browserDownloadUrl: String = "",
    val size: Long = 0L,
    @SerialName("content_type")
    val contentType: String? = null,
)

@Immutable
data class AppReleaseInfo(
    val versionName: String,
    val tagName: String,
    val title: String,
    val releaseNotes: String,
    val apkDownloadUrl: String,
    val apkFileName: String,
    val apkSizeBytes: Long,
    val releasePageUrl: String,
)

sealed interface AppUpdateCheckResult {
    data class UpdateAvailable(val release: AppReleaseInfo) : AppUpdateCheckResult
    data class UpToDate(val currentVersion: String, val latestVersion: String?) : AppUpdateCheckResult
    data class Error(val message: String) : AppUpdateCheckResult
}

object AppVersionComparator {
    private val ALLOWED_HOSTS = setOf(
        "github.com",
        "objects.githubusercontent.com",
        "release-assets.githubusercontent.com",
        "uploads.github.com",
        "truitaderiu.github.io",
    )

    fun normalizeVersion(raw: String): String =
        raw.trim().removePrefix("v").removePrefix("V")

    fun parseParts(raw: String): List<Int> {
        val core = normalizeVersion(raw)
            .substringBefore('-')
            .substringBefore('+')
            .trim()
        if (core.isEmpty()) return emptyList()
        return core.split('.')
            .mapNotNull { segment ->
                segment.trim().toIntOrNull()
            }
    }

    fun isNewer(remoteVersion: String, currentVersion: String): Boolean {
        val remote = parseParts(remoteVersion)
        val current = parseParts(currentVersion)
        if (remote.isEmpty() || current.isEmpty()) return false
        val maxLen = maxOf(remote.size, current.size)
        for (i in 0 until maxLen) {
            val r = remote.getOrElse(i) { 0 }
            val c = current.getOrElse(i) { 0 }
            if (r != c) return r > c
        }
        return false
    }

    fun isAllowedDownloadUrl(url: String): Boolean {
        val trimmed = url.trim()
        if (!trimmed.startsWith("https://", ignoreCase = true)) return false
        val host = runCatching { URI(trimmed).host?.lowercase() }.getOrNull() ?: return false
        return host in ALLOWED_HOSTS
    }

    fun selectApkAsset(assets: List<GitHubReleaseAssetDto>): GitHubReleaseAssetDto? {
        val candidates = assets.filter { asset ->
            asset.name.trim().endsWith(".apk", ignoreCase = true) &&
                isAllowedDownloadUrl(asset.browserDownloadUrl)
        }
        if (candidates.isEmpty()) return null
        return candidates.firstOrNull { asset ->
            val lower = asset.name.lowercase()
            lower.contains("release") || lower.contains("temps")
        } ?: candidates.first()
    }
}

class AppUpdateApi(
    private val httpClient: HttpClient,
    private val latestReleaseUrl: String = GITHUB_LATEST_RELEASE_URL,
    private val fallbackManifestUrl: String? = GITHUB_PAGES_MANIFEST_URL,
) {
    suspend fun checkLatestRelease(currentVersion: String): AppUpdateCheckResult {
        val primary = fetchReleaseEndpoint(
            url = latestReleaseUrl,
            currentVersion = currentVersion,
            sendGitHubApiHeaders = true,
        )
        val fallbackUrl = fallbackManifestUrl?.takeIf { it.isNotBlank() }
            ?: return primary

        val fallback = fetchReleaseEndpoint(
            url = fallbackUrl,
            currentVersion = currentVersion,
            sendGitHubApiHeaders = false,
        )

        return combineResults(primary, fallback)
    }

    private fun combineResults(
        primary: AppUpdateCheckResult,
        fallback: AppUpdateCheckResult,
    ): AppUpdateCheckResult {
        if (primary is AppUpdateCheckResult.UpdateAvailable && fallback is AppUpdateCheckResult.UpdateAvailable) {
            return if (AppVersionComparator.isNewer(fallback.release.versionName, primary.release.versionName)) {
                fallback
            } else {
                primary
            }
        }
        if (primary is AppUpdateCheckResult.UpdateAvailable) return primary
        if (fallback is AppUpdateCheckResult.UpdateAvailable) return fallback
        if (primary is AppUpdateCheckResult.UpToDate && fallback is AppUpdateCheckResult.UpToDate) {
            return if (primary.latestVersion != null) primary else fallback
        }
        if (primary is AppUpdateCheckResult.UpToDate) return primary
        if (fallback is AppUpdateCheckResult.UpToDate) return fallback
        return primary
    }

    private suspend fun fetchReleaseEndpoint(
        url: String,
        currentVersion: String,
        sendGitHubApiHeaders: Boolean,
    ): AppUpdateCheckResult {
        return try {
            val dto: GitHubReleaseDto = httpClient.get(url) {
                if (sendGitHubApiHeaders) {
                    header(HttpHeaders.Accept, "application/vnd.github+json")
                    header("X-GitHub-Api-Version", "2022-11-28")
                } else {
                    header(HttpHeaders.Accept, "application/json")
                }
            }.body()

            if (dto.draft || dto.prerelease) {
                return AppUpdateCheckResult.UpToDate(
                    currentVersion = AppVersionComparator.normalizeVersion(currentVersion),
                    latestVersion = null,
                )
            }

            val normalizedTag = AppVersionComparator.normalizeVersion(dto.tagName)
            if (!AppVersionComparator.isNewer(dto.tagName, currentVersion)) {
                return AppUpdateCheckResult.UpToDate(
                    currentVersion = AppVersionComparator.normalizeVersion(currentVersion),
                    latestVersion = normalizedTag.takeIf { it.isNotEmpty() },
                )
            }

            val apkAsset = AppVersionComparator.selectApkAsset(dto.assets)
                ?: return AppUpdateCheckResult.Error(
                    "S'ha trobat la versió ${dto.tagName}, però encara no té cap fitxer APK adjunt."
                )

            AppUpdateCheckResult.UpdateAvailable(
                AppReleaseInfo(
                    versionName = normalizedTag,
                    tagName = dto.tagName.trim(),
                    title = dto.name?.trim()?.takeIf { it.isNotEmpty() } ?: "Temps ${dto.tagName.trim()}",
                    releaseNotes = dto.body?.trim().orEmpty(),
                    apkDownloadUrl = apkAsset.browserDownloadUrl.trim(),
                    apkFileName = apkAsset.name.trim(),
                    apkSizeBytes = apkAsset.size,
                    releasePageUrl = dto.htmlUrl.trim(),
                )
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (cre: ClientRequestException) {
            when (cre.response.status) {
                HttpStatusCode.NotFound -> AppUpdateCheckResult.UpToDate(
                    currentVersion = AppVersionComparator.normalizeVersion(currentVersion),
                    latestVersion = null,
                )
                HttpStatusCode.Forbidden, HttpStatusCode.TooManyRequests -> AppUpdateCheckResult.Error(
                    "S'ha superat el límit de consultes a GitHub. Torna-ho a provar en uns minuts."
                )
                else -> AppUpdateCheckResult.Error(
                    "No s'ha pogut comprovar si hi ha actualitzacions. Comprova la connexió a internet."
                )
            }
        } catch (_: Throwable) {
            AppUpdateCheckResult.Error(
                "No s'ha pogut comprovar si hi ha actualitzacions. Comprova la connexió a internet."
            )
        }
    }

    suspend fun downloadApkToDirectory(
        release: AppReleaseInfo,
        targetDir: File,
        onProgress: (bytesRead: Long, totalBytes: Long) -> Unit,
    ): Result<File> = withContext(Dispatchers.IO) {
        if (!AppVersionComparator.isAllowedDownloadUrl(release.apkDownloadUrl)) {
            return@withContext Result.failure(IllegalArgumentException("URL de descàrrega no vàlida."))
        }

        val partFile = File(targetDir, "temps-update.apk.part")
        val finalFile = File(targetDir, "temps-update.apk")

        try {
            if (!targetDir.exists()) {
                targetDir.mkdirs()
            }
            targetDir.listFiles()?.forEach { existing ->
                if (existing.isFile && (existing.name.endsWith(".apk") || existing.name.endsWith(".part"))) {
                    existing.delete()
                }
            }

            httpClient.prepareGet(release.apkDownloadUrl) {
                timeout {
                    requestTimeoutMillis = 180_000L
                    socketTimeoutMillis = 30_000L
                }
            }.execute { response ->
                val expectedTotal = response.contentLength()?.takeIf { it > 0L } ?: release.apkSizeBytes
                val inputStream = response.bodyAsChannel().toInputStream()
                var bytesRead = 0L
                var lastReportedBytes = 0L
                val buffer = ByteArray(16 * 1024)

                inputStream.use { input ->
                    FileOutputStream(partFile).use { output ->
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val count = input.read(buffer)
                            if (count == -1) break
                            output.write(buffer, 0, count)
                            bytesRead += count
                            if (bytesRead - lastReportedBytes >= PROGRESS_REPORT_STEP_BYTES) {
                                lastReportedBytes = bytesRead
                                onProgress(bytesRead, expectedTotal)
                            }
                        }
                        output.flush()
                    }
                }
                onProgress(bytesRead, if (expectedTotal > 0L) expectedTotal else bytesRead)
            }

            if (!hasZipApkMagicBytes(partFile)) {
                partFile.delete()
                return@withContext Result.failure(
                    IllegalStateException("El fitxer descarregat no és un APK vàlid.")
                )
            }

            if (finalFile.exists()) {
                finalFile.delete()
            }
            if (!partFile.renameTo(finalFile)) {
                partFile.copyTo(finalFile, overwrite = true)
                partFile.delete()
            }

            Result.success(finalFile)
        } catch (ce: CancellationException) {
            partFile.delete()
            throw ce
        } catch (t: Throwable) {
            partFile.delete()
            Result.failure(t)
        }
    }

    private fun hasZipApkMagicBytes(file: File): Boolean {
        if (!file.exists() || file.length() < 4L) return false
        return runCatching {
            file.inputStream().use { input ->
                val header = ByteArray(2)
                input.read(header) == 2 && header[0] == 0x50.toByte() && header[1] == 0x4B.toByte()
            }
        }.getOrDefault(false)
    }

    companion object {
        const val GITHUB_LATEST_RELEASE_URL =
            "https://api.github.com/repos/truitaderiu/Temps/releases/latest"
        const val GITHUB_PAGES_MANIFEST_URL =
            "https://truitaderiu.github.io/Temps/updates/latest.json"
        private const val PROGRESS_REPORT_STEP_BYTES = 64L * 1024L
    }
}

class AppUpdateManager(
    private val context: Context,
    httpClient: HttpClient,
) {
    val api = AppUpdateApi(httpClient)

    suspend fun checkLatestRelease(
        currentVersion: String = BuildConfig.VERSION_NAME,
    ): AppUpdateCheckResult = api.checkLatestRelease(currentVersion)

    suspend fun downloadApk(
        release: AppReleaseInfo,
        onProgress: (bytesRead: Long, totalBytes: Long) -> Unit,
    ): Result<File> = api.downloadApkToDirectory(
        release = release,
        targetDir = File(context.cacheDir, "updates"),
        onProgress = onProgress,
    )

    fun canInstallPackages(): Boolean = context.packageManager.canRequestPackageInstalls()

    fun buildInstallPermissionIntent(): Intent = Intent(
        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
        Uri.parse("package:${context.packageName}"),
    )

    fun buildInstallApkIntent(apkFile: File): Intent {
        val contentUri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile,
        )
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(contentUri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }
}
