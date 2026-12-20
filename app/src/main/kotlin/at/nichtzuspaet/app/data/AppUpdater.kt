package at.nichtzuspaet.app.data

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.net.URI
import java.util.concurrent.TimeUnit

data class UpdateInfo(
    val latestVersion: String,
    val currentVersion: String,
    val isUpdateAvailable: Boolean,
    val changelog: String,
    val htmlUrl: String,
    val apkDownloadUrl: String?,
    val apkFileName: String?,
    val apkSizeBytes: Long,
)

/**
 * Clean, UntisPlus-style GitHub Release updater:
 * - Checks official GitHub Releases API for DerRealeHier/WeckPlan
 * - Strictly pins APK downloads to github.com / *.githubusercontent.com HTTPS hosts
 * - Downloads into private cacheDir/updates/ and hands off via Android FileProvider
 *   to the official Android system package installer.
 */
object AppUpdater {
    private const val LATEST_RELEASE_URL = "https://api.github.com/repos/DerRealeHier/WeckPlan/releases/latest"

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    fun getCurrentVersionName(context: Context): String {
        return runCatching {
            val pInfo = context.packageManager.getPackageInfo(context.packageName, 0)
            pInfo.versionName ?: "1.0.0"
        }.getOrDefault("1.0.0")
    }

    suspend fun checkForUpdate(currentVersion: String): Result<UpdateInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url(LATEST_RELEASE_URL)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "WeckPlanAndroid/$currentVersion")
                .build()

            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) error("GitHub HTTP ${res.code}")
                val root = json.parseToJsonElement(res.body?.string().orEmpty()).jsonObject
                val tag = root["tag_name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val body = root["body"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val htmlUrl = root["html_url"]?.jsonPrimitive?.contentOrNull
                    ?: "https://github.com/DerRealeHier/WeckPlan/releases"

                val assets = root["assets"]?.jsonArray.orEmpty()
                val apkAsset = assets.map { it.jsonObject }.firstOrNull { obj ->
                    obj["name"]?.jsonPrimitive?.contentOrNull?.endsWith(".apk", ignoreCase = true) == true
                }
                val dlUrl = apkAsset?.get("browser_download_url")?.jsonPrimitive?.contentOrNull
                val fileName = apkAsset?.get("name")?.jsonPrimitive?.contentOrNull
                val sizeBytes = apkAsset?.get("size")?.jsonPrimitive?.longOrNull ?: 0L

                val hasUpdate = tag.isNotBlank() && isNewerVersion(tag, currentVersion)
                AppLogger.log("Updater", "Checked GitHub: latest=$tag, current=$currentVersion, update=$hasUpdate")

                UpdateInfo(
                    latestVersion = tag.ifBlank { currentVersion },
                    currentVersion = currentVersion,
                    isUpdateAvailable = hasUpdate,
                    changelog = body,
                    htmlUrl = htmlUrl,
                    apkDownloadUrl = dlUrl,
                    apkFileName = fileName,
                    apkSizeBytes = sizeBytes,
                )
            }
        }
    }

    suspend fun downloadAndInstallApk(
        context: Context,
        apkUrl: String,
        fileName: String,
        onProgress: (Float) -> Unit,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            require(isTrustedGitHubDownloadUrl(apkUrl)) {
                "Unsichere Download-URL blockiert"
            }
            val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
            // Clean up older cached APKs
            updatesDir.listFiles()?.forEach { it.delete() }

            val safeName = fileName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
                .let { if (it.endsWith(".apk", ignoreCase = true)) it else "$it.apk" }
            val outFile = File(updatesDir, safeName)

            val req = Request.Builder()
                .url(apkUrl)
                .header("User-Agent", "WeckPlanAndroid")
                .build()

            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) error("Download HTTP ${res.code}")
                val body = res.body ?: error("Leere Antwort")
                val total = body.contentLength()
                body.byteStream().use { input ->
                    outFile.outputStream().use { output ->
                        val buffer = ByteArray(16 * 1024)
                        var downloaded = 0L
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            output.write(buffer, 0, read)
                            downloaded += read
                            if (total > 0L) {
                                onProgress((downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f))
                            }
                        }
                    }
                }
            }
            onProgress(1f)
            AppLogger.log("Updater", "APK heruntergeladen: ${outFile.name} (${outFile.length()} Bytes)")

            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.update_provider",
                outFile,
            )
            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(installIntent)
        }
    }

    fun isTrustedGitHubDownloadUrl(rawUrl: String): Boolean {
        return runCatching {
            val uri = URI(rawUrl.trim())
            val scheme = uri.scheme?.lowercase()
            val host = uri.host?.lowercase().orEmpty()
            scheme == "https" && (
                host == "github.com" ||
                    host == "objects.githubusercontent.com" ||
                    host.endsWith(".githubusercontent.com")
                )
        }.getOrDefault(false)
    }

    /**
     * Compares semver strings like "v1.2.0" vs "1.1.0".
     */
    fun isNewerVersion(remoteTag: String, currentVersion: String): Boolean {
        val r = parseSemVer(remoteTag)
        val c = parseSemVer(currentVersion)
        for (i in 0 until maxOf(r.size, c.size)) {
            val rv = r.getOrElse(i) { 0 }
            val cv = c.getOrElse(i) { 0 }
            if (rv != cv) return rv > cv
        }
        return false
    }

    private fun parseSemVer(raw: String): List<Int> {
        return raw.trim()
            .removePrefix("v")
            .removePrefix("V")
            .substringBefore("-")
            .split(".")
            .map { it.toIntOrNull() ?: 0 }
    }
}
