package ro.cartierrp.optimizer.updater

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import org.json.JSONObject
import ro.cartierrp.optimizer.BuildConfig
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.nio.charset.StandardCharsets
import java.security.MessageDigest

data class UpdateInfo(
    val latestVersion: String,
    val releaseUrl: String,
    val apkDownloadUrl: String,
    val sha256DownloadUrl: String,
    val notes: String,
)

sealed class UpdateCheckResult {
    data class UpToDate(val currentVersion: String) : UpdateCheckResult()
    data class UpdateAvailable(val info: UpdateInfo) : UpdateCheckResult()
    data class Error(val message: String) : UpdateCheckResult()
}

sealed class UpdateDownloadResult {
    data class Ready(
        val apkFile: File,
        val version: String,
        val sha256Hex: String,
    ) : UpdateDownloadResult()

    data class Error(val message: String) : UpdateDownloadResult()
}

object AppUpdater {
    const val RELEASES_LATEST_URL =
        "https://api.github.com/repos/VgamerV3/crp-optimizer-android/releases/latest"
    const val RELEASES_FALLBACK_URL =
        "https://github.com/VgamerV3/crp-optimizer-android/releases/latest"
    const val EXPECTED_APK_ASSET = "CRP-Optimizer-android.apk"
    const val EXPECTED_SHA256_ASSET = "CRP-Optimizer-android.apk.sha256"

    val ALLOWED_HOSTS: Set<String> = setOf(
        "api.github.com",
        "github.com",
        "objects.githubusercontent.com",
        "release-assets.githubusercontent.com",
        "github-releases.githubusercontent.com",
    )

    private const val MAX_REDIRECTS = 5
    private const val MAX_TEXT_BYTES = 2L * 1024L * 1024L
    private const val MAX_APK_BYTES = 64L * 1024L * 1024L
    private const val UPDATES_SUBDIR = "updates"

    fun isAllowedHttpsUrl(rawUrl: String): Boolean {
        val uri = runCatching { URI(rawUrl.trim()) }.getOrNull() ?: return false
        if (!"https".equals(uri.scheme, ignoreCase = true)) return false
        if (uri.userInfo != null || uri.port != -1) return false
        val host = uri.host?.lowercase() ?: return false
        return host in ALLOWED_HOSTS
    }

    fun parseSemVer(raw: String): Triple<Int, Int, Int>? {
        val cleaned = raw.trim().removePrefix("v").removePrefix("V")
            .substringBefore('-')
            .substringBefore('+')
        val parts = cleaned.split('.')
        if (parts.size < 2 || parts.size > 3) return null
        val major = parts[0].toIntOrNull() ?: return null
        val minor = parts[1].toIntOrNull() ?: return null
        val patch = if (parts.size == 3) parts[2].toIntOrNull() ?: return null else 0
        if (major < 0 || minor < 0 || patch < 0) return null
        return Triple(major, minor, patch)
    }

    fun isNewerVersion(current: String, candidateTag: String): Boolean {
        val cur = parseSemVer(current) ?: return false
        val cand = parseSemVer(candidateTag) ?: return false
        if (cand.first != cur.first) return cand.first > cur.first
        if (cand.second != cur.second) return cand.second > cur.second
        return cand.third > cur.third
    }

    fun parseExpectedSha256(
        contents: String,
        assetName: String = EXPECTED_APK_ASSET,
    ): String? {
        for (rawLine in contents.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("#")) continue
            val parts = line.split(Regex("\\s+"))
            val hash = parts[0]
            if (hash.length != 64 || !hash.all { it.isHexDigit() }) continue
            if (parts.size == 1) {
                return hash.lowercase()
            }
            val fileName = parts[1].trimStart('*')
            if (fileName.equals(assetName, ignoreCase = true)) {
                return hash.lowercase()
            }
        }
        return null
    }

    private fun Char.isHexDigit(): Boolean =
        this in '0'..'9' || this in 'a'..'f' || this in 'A'..'F'

    fun hasApkMagic(bytes: ByteArray): Boolean =
        bytes.size >= 4 &&
            bytes[0] == 0x50.toByte() &&
            bytes[1] == 0x4B.toByte() &&
            bytes[2] == 0x03.toByte() &&
            bytes[3] == 0x04.toByte()

    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        val chars = CharArray(digest.size * 2)
        val hexChars = "0123456789abcdef"
        for (i in digest.indices) {
            val v = digest[i].toInt() and 0xFF
            chars[i * 2] = hexChars[v ushr 4]
            chars[i * 2 + 1] = hexChars[v and 0x0F]
        }
        return String(chars)
    }

    fun verifyApkIntegrity(bytes: ByteArray, expectedSha256Hex: String): Boolean {
        val normalizedExpected = expectedSha256Hex.trim().lowercase()
        if (normalizedExpected.length != 64 || !normalizedExpected.all { it.isHexDigit() }) {
            return false
        }
        if (!hasApkMagic(bytes)) return false
        val actual = sha256Hex(bytes).toByteArray(StandardCharsets.US_ASCII)
        val expected = normalizedExpected.toByteArray(StandardCharsets.US_ASCII)
        return MessageDigest.isEqual(actual, expected)
    }

    fun parseReleaseJson(jsonText: String, currentVersion: String): UpdateCheckResult {
        val root = runCatching { JSONObject(jsonText) }.getOrNull()
            ?: return UpdateCheckResult.Error("Raspuns invalid de la GitHub Releases.")

        val tagName = root.optString("tag_name", "").trim()
        if (tagName.isEmpty() || parseSemVer(tagName) == null) {
            return UpdateCheckResult.Error("Versiunea publicata pe GitHub are format invalid.")
        }

        if (!isNewerVersion(currentVersion, tagName)) {
            return UpdateCheckResult.UpToDate(currentVersion.removePrefix("v"))
        }

        val assets = root.optJSONArray("assets")
            ?: return UpdateCheckResult.Error("Release-ul nou nu contine fisiere APK.")

        var apkUrl: String? = null
        var shaUrl: String? = null
        for (i in 0 until assets.length()) {
            val asset = assets.optJSONObject(i) ?: continue
            val name = asset.optString("name", "")
            val dlUrl = asset.optString("browser_download_url", "")
            when {
                name.equals(EXPECTED_APK_ASSET, ignoreCase = true) -> apkUrl = dlUrl
                name.equals(EXPECTED_SHA256_ASSET, ignoreCase = true) -> shaUrl = dlUrl
            }
        }

        if (apkUrl.isNullOrBlank() || shaUrl.isNullOrBlank()) {
            return UpdateCheckResult.Error(
                "Release-ul $tagName nu contine $EXPECTED_APK_ASSET si $EXPECTED_SHA256_ASSET.",
            )
        }

        if (!isAllowedHttpsUrl(apkUrl) || !isAllowedHttpsUrl(shaUrl)) {
            return UpdateCheckResult.Error(
                "URL-ul actualizarii a fost blocat (nu apartine domeniilor GitHub HTTPS).",
            )
        }

        val rawReleaseUrl = root.optString("html_url", "")
        val safeReleaseUrl = if (isAllowedHttpsUrl(rawReleaseUrl)) rawReleaseUrl else RELEASES_FALLBACK_URL
        val notes = root.optString("body", "")

        return UpdateCheckResult.UpdateAvailable(
            UpdateInfo(
                latestVersion = tagName,
                releaseUrl = safeReleaseUrl,
                apkDownloadUrl = apkUrl,
                sha256DownloadUrl = shaUrl,
                notes = notes,
            ),
        )
    }

    fun httpGetBytes(
        url: String,
        acceptHeader: String? = null,
        timeoutMs: Int = 20_000,
        maxBytes: Long = MAX_APK_BYTES,
        onProgress: ((Long, Long) -> Unit)? = null,
    ): ByteArray {
        var currentUrl = url
        var redirects = 0

        while (true) {
            if (!isAllowedHttpsUrl(currentUrl)) {
                throw SecurityException("URL neautorizat blocat: numai HTTPS GitHub este permis.")
            }
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = false
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                setRequestProperty("User-Agent", "CRP-Optimizer-Android/${BuildConfig.VERSION_NAME}")
                if (acceptHeader != null) {
                    setRequestProperty("Accept", acceptHeader)
                }
            }

            try {
                val code = conn.responseCode
                if (code in listOf(301, 302, 303, 307, 308)) {
                    if (redirects >= MAX_REDIRECTS) {
                        throw IllegalStateException("Prea multe redirectionari HTTPS.")
                    }
                    val location = conn.getHeaderField("Location")
                        ?: throw IllegalStateException("Redirectionare fara header Location.")
                    currentUrl = URI(currentUrl).resolve(location).toString()
                    redirects++
                    continue
                }

                if (code !in 200..299) {
                    throw IllegalStateException("Serverul GitHub a raspuns cu cod HTTP $code.")
                }

                val totalBytes = conn.contentLengthLong
                if (totalBytes > maxBytes) {
                    throw IllegalStateException("Fisierul depaseste limita maxima admisa.")
                }

                conn.inputStream.use { input ->
                    val out = ByteArrayOutputStream(
                        if (totalBytes > 0 && totalBytes <= 8L * 1024L * 1024L) {
                            totalBytes.toInt()
                        } else {
                            32 * 1024
                        },
                    )
                    val buffer = ByteArray(16 * 1024)
                    var readTotal = 0L
                    while (true) {
                        val n = input.read(buffer)
                        if (n == -1) break
                        readTotal += n
                        if (readTotal > maxBytes) {
                            throw IllegalStateException("Descarcarea depaseste limita maxima admisa.")
                        }
                        out.write(buffer, 0, n)
                        onProgress?.invoke(readTotal, totalBytes)
                    }
                    return out.toByteArray()
                }
            } finally {
                conn.disconnect()
            }
        }
    }

    fun checkForUpdates(
        currentVersion: String = BuildConfig.VERSION_NAME,
        apiUrl: String = RELEASES_LATEST_URL,
    ): UpdateCheckResult {
        return runCatching {
            val bytes = httpGetBytes(
                url = apiUrl,
                acceptHeader = "application/vnd.github+json",
                timeoutMs = 15_000,
                maxBytes = MAX_TEXT_BYTES,
            )
            val jsonText = String(bytes, StandardCharsets.UTF_8)
            parseReleaseJson(jsonText, currentVersion)
        }.getOrElse { ex ->
            UpdateCheckResult.Error(
                ex.message ?: "Nu s-a putut verifica ultima versiune pe GitHub.",
            )
        }
    }

    fun downloadAndVerifyUpdate(
        context: Context,
        info: UpdateInfo,
        onProgress: ((Int) -> Unit)? = null,
    ): UpdateDownloadResult {
        return runCatching {
            if (!isAllowedHttpsUrl(info.sha256DownloadUrl) || !isAllowedHttpsUrl(info.apkDownloadUrl)) {
                return UpdateDownloadResult.Error("URL-ul actualizarii nu este autorizat.")
            }

            onProgress?.invoke(0)
            val shaBytes = httpGetBytes(
                url = info.sha256DownloadUrl,
                timeoutMs = 20_000,
                maxBytes = MAX_TEXT_BYTES,
            )
            val expectedHash = parseExpectedSha256(
                contents = String(shaBytes, StandardCharsets.UTF_8),
                assetName = EXPECTED_APK_ASSET,
            ) ?: return UpdateDownloadResult.Error(
                "Fisierul SHA-256 al actualizarii este invalid sau lipseste.",
            )

            var lastPercent = -1
            val apkBytes = httpGetBytes(
                url = info.apkDownloadUrl,
                timeoutMs = 60_000,
                maxBytes = MAX_APK_BYTES,
                onProgress = { done, total ->
                    if (total > 0) {
                        val pct = ((done * 100L) / total).toInt().coerceIn(0, 100)
                        if (pct != lastPercent) {
                            lastPercent = pct
                            onProgress?.invoke(pct)
                        }
                    }
                },
            )

            if (!verifyApkIntegrity(apkBytes, expectedHash)) {
                return UpdateDownloadResult.Error(
                    "Verificarea SHA-256 sau semnatura ZIP/APK a esuat. Instalarea a fost anulata.",
                )
            }

            val updatesDir = File(context.cacheDir, UPDATES_SUBDIR).apply { mkdirs() }
            val finalFile = File(updatesDir, EXPECTED_APK_ASSET)
            val partFile = File(updatesDir, "$EXPECTED_APK_ASSET.part")

            try {
                partFile.writeBytes(apkBytes)
                if (finalFile.exists()) {
                    finalFile.delete()
                }
                if (!partFile.renameTo(finalFile)) {
                    partFile.copyTo(finalFile, overwrite = true)
                    partFile.delete()
                }
            } catch (ex: Exception) {
                partFile.delete()
                throw ex
            }

            onProgress?.invoke(100)
            UpdateDownloadResult.Ready(
                apkFile = finalFile,
                version = info.latestVersion,
                sha256Hex = expectedHash,
            )
        }.getOrElse { ex ->
            UpdateDownloadResult.Error(
                ex.message ?: "Descarcarea actualizarii a esuat.",
            )
        }
    }

    fun buildInstallIntent(context: Context, apkFile: File): Intent {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile,
        )
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }
}
