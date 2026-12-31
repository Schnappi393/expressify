package com.spotify.expressive.data.update

import com.spotify.expressive.ui.i18n.deviceTexts
import com.spotify.expressive.ui.i18n.currentAppStrings
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.runtime.Immutable
import androidx.core.content.FileProvider
import com.spotify.expressive.diagnostics.DiagnosticsLogger
import com.spotify.expressive.diagnostics.LogCategory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

@Immutable
sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data class Available(
        val release: GitHubRelease,
        val asset: GitHubAsset,
        val newVersion: String,
        val currentVersion: String,
    ) : UpdateState
    data class Downloading(
        val progress: Float,
        val bytesDownloaded: Long,
        val totalBytes: Long,
    ) : UpdateState
    data class ReadyToInstall(val apkFile: File) : UpdateState
    data class Error(val message: String) : UpdateState
}

class UpdateManager(
    private val context: Context,
    private val okHttpClient: OkHttpClient,
    private val json: Json,
    private val scope: CoroutineScope,
) {
    private val _updateState = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val updateState: StateFlow<UpdateState> = _updateState.asStateFlow()

    private val _hasAvailableUpdate = MutableStateFlow(false)
    val hasAvailableUpdate: StateFlow<Boolean> = _hasAvailableUpdate.asStateFlow()

    @Volatile
    private var cachedAvailableState: UpdateState.Available? = null

    private val releasesUrl = "https://api.github.com/repos/Schnappi393/expressify/releases/latest"

    val installedVersionName: String
        get() = getInstalledVersionName(context)

    val installedVersionCode: Long
        get() = getInstalledVersionCode(context)

    private var pendingApkFile: File? = null

    fun checkForUpdates(silent: Boolean = false) {
        scope.launch {
            if (!silent) {
                _updateState.value = UpdateState.Checking
            }
            withContext(Dispatchers.IO) {
                try {
                    val request = Request.Builder()
                        .url(releasesUrl)
                        .header("Accept", "application/vnd.github+json")
                        .header("User-Agent", "Expressify-Android")
                        .build()

                    val response = okHttpClient.newCall(request).execute()
                    val code = response.code

                    if (code == 404) {
                        DiagnosticsLogger.logInfo(
                            LogCategory.SYSTEM,
                            "Update-Check: Keine Releases auf GitHub gefunden (HTTP 404). App ist aktuell."
                        )
                        _updateState.value = if (silent) UpdateState.Idle else UpdateState.UpToDate
                        return@withContext
                    }

                    if (!response.isSuccessful) {
                        DiagnosticsLogger.logWarn(LogCategory.SYSTEM, "Update-Prüfung fehlgeschlagen: HTTP $code")
                        _updateState.value = if (silent) {
                            UpdateState.Idle
                        } else {
                            UpdateState.Error(currentAppStrings.deviceTexts.updateHttpError(code))
                        }
                        return@withContext
                    }

                    val body = response.body?.string().orEmpty()
                    if (body.isBlank()) {
                        _updateState.value = if (silent) UpdateState.Idle else UpdateState.UpToDate
                        return@withContext
                    }

                    val release = json.decodeFromString<GitHubRelease>(body)
                    val rawTag = release.tagName.trim()
                    val cleanLatest = rawTag.removePrefix("v").removePrefix("V").trim()
                    // Dynamische Versionsabfrage direkt aus PackageInfo
                    val currentVersion = getInstalledVersionName(context).trim().removePrefix("v").removePrefix("V")

                    val apkAsset = release.assets.firstOrNull { asset ->
                        asset.name.endsWith(".apk", ignoreCase = true) ||
                            asset.contentType?.equals("application/vnd.android.package-archive", ignoreCase = true) == true
                    }

                    val isNewer = isNewerVersion(current = currentVersion, latest = cleanLatest)

                    DiagnosticsLogger.logInfo(
                        LogCategory.SYSTEM,
                        "Update-Check abgeschlossen: Installiert: v$currentVersion, GitHub: v$cleanLatest (isNewer=$isNewer, asset=${apkAsset?.name})"
                    )

                    if (isNewer && apkAsset != null) {
                        val available = UpdateState.Available(
                            release = release,
                            asset = apkAsset,
                            newVersion = cleanLatest,
                            currentVersion = currentVersion,
                        )
                        cachedAvailableState = available
                        _hasAvailableUpdate.value = true
                        _updateState.value = available
                    } else {
                        cachedAvailableState = null
                        _hasAvailableUpdate.value = false
                        _updateState.value = if (silent) UpdateState.Idle else UpdateState.UpToDate
                    }
                } catch (e: Exception) {
                    DiagnosticsLogger.logWarn(LogCategory.SYSTEM, "Update-Check Exception: ${e.message}", throwable = e)
                    _updateState.value = if (silent) UpdateState.Idle else UpdateState.Error(currentAppStrings.deviceTexts.updateConnectionFailed)
                }
            }
        }
    }

    fun downloadAndInstall(release: GitHubRelease, asset: GitHubAsset) {
        downloadAndInstallApk(apkUrl = asset.browserDownloadUrl, versionTag = release.tagName)
    }

    fun downloadAndInstallApk(apkUrl: String, versionTag: String = "latest") {
        scope.launch {
            _updateState.value = UpdateState.Downloading(
                progress = 0f,
                bytesDownloaded = 0L,
                totalBytes = 0L,
            )

            withContext(Dispatchers.IO) {
                try {
                    val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
                    val cleanVersion = versionTag.removePrefix("v").removePrefix("V").ifBlank { "latest" }
                    val targetApk = File(updatesDir, "expressify-$cleanVersion.apk")

                    val request = Request.Builder()
                        .url(apkUrl)
                        .header("User-Agent", "Expressify-Android")
                        .build()

                    val response = okHttpClient.newCall(request).execute()
                    if (!response.isSuccessful) {
                        throw IOException("Download fehlgeschlagen mit HTTP ${response.code}")
                    }

                    val body = response.body ?: throw IOException("Leerer Download-Body")
                    val totalBytes = body.contentLength()
                    var downloadedBytes = 0L

                    body.byteStream().use { input ->
                        FileOutputStream(targetApk).use { output ->
                            val buffer = ByteArray(16384)
                            var read: Int
                            var lastPercent = -1

                            while (input.read(buffer).also { read = it } != -1) {
                                output.write(buffer, 0, read)
                                downloadedBytes += read
                                val progress = if (totalBytes > 0) downloadedBytes.toFloat() / totalBytes else 0f
                                val percent = (progress * 100).toInt()
                                if (percent != lastPercent) {
                                    lastPercent = percent
                                    _updateState.value = UpdateState.Downloading(
                                        progress = progress.coerceIn(0f, 1f),
                                        bytesDownloaded = downloadedBytes,
                                        totalBytes = totalBytes,
                                    )
                                }
                            }
                            output.flush()
                        }
                    }

                    DiagnosticsLogger.logInfo(
                        LogCategory.SYSTEM,
                        "APK erfolgreich heruntergeladen: ${targetApk.absolutePath} (${targetApk.length()} Bytes)"
                    )

                    _updateState.value = UpdateState.ReadyToInstall(targetApk)

                    // Berechtigungs-Check vor Installation & Installer starten
                    withContext(Dispatchers.Main) {
                        installApk(targetApk)
                    }
                } catch (e: Exception) {
                    DiagnosticsLogger.logError(
                        LogCategory.SYSTEM,
                        "APK-Download fehlgeschlagen: ${e.message}",
                        throwable = e
                    )
                    _updateState.value = UpdateState.Error(currentAppStrings.deviceTexts.updateDownloadFailed)
                }
            }
        }
    }

    fun installApk(apkFile: File) {
        if (!apkFile.exists()) {
            _updateState.value = UpdateState.Error(currentAppStrings.deviceTexts.updateFileMissing)
            return
        }

        pendingApkFile = apkFile

        // Berechtigungs-Check für unbekannte Quellen (Android 8.0+)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
            DiagnosticsLogger.logInfo(
                LogCategory.SYSTEM,
                "Berechtigung für unbekannte Apps (REQUEST_INSTALL_PACKAGES) noch nicht erteilt. Öffne Systemeinstellung."
            )
            _updateState.value = UpdateState.ReadyToInstall(apkFile)
            val manageIntent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}")).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            context.startActivity(manageIntent)
            return
        }

        // Berechtigung vorhanden -> Sofort Paketinstaller starten
        runCatching {
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                apkFile,
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK
            }
            DiagnosticsLogger.logInfo(
                LogCategory.SYSTEM,
                "Starte Android-Paketinstaller mit FileProvider-URI: $uri"
            )
            context.startActivity(intent)
            pendingApkFile = null
        }.onFailure { error ->
            DiagnosticsLogger.logError(
                LogCategory.SYSTEM,
                "Konnte Paketinstaller nicht starten: ${error.message}",
                throwable = error
            )
            _updateState.value = UpdateState.Error(currentAppStrings.deviceTexts.updateInstallerFailed)
        }
    }

    fun checkAndResumeInstall() {
        val fileToInstall = pendingApkFile ?: (_updateState.value as? UpdateState.ReadyToInstall)?.apkFile ?: return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || context.packageManager.canRequestPackageInstalls()) {
            DiagnosticsLogger.logInfo(
                LogCategory.SYSTEM,
                "Berechtigung nun erteilt – setze Installation von ${fileToInstall.name} fort"
            )
            installApk(fileToInstall)
        }
    }

    fun cleanupOldUpdates() {
        scope.launch(Dispatchers.IO) {
            runCatching {
                val updatesDir = File(context.cacheDir, "updates")
                if (updatesDir.exists() && updatesDir.isDirectory) {
                    updatesDir.listFiles()?.forEach { file ->
                        if (file.isFile && (file.name.endsWith(".apk", ignoreCase = true) || file.name.endsWith(".tmp", ignoreCase = true))) {
                            file.delete()
                        }
                    }
                }
            }
        }
    }

    fun openAvailableUpdateOrCheck() {
        val cached = cachedAvailableState
        if (cached != null) {
            _updateState.value = cached
        } else {
            checkForUpdates(silent = false)
        }
    }

    fun dismissUpdate() {
        _updateState.value = UpdateState.Idle
    }

    fun resetState() {
        _updateState.value = UpdateState.Idle
    }

    companion object {
        fun getInstalledVersionName(context: Context): String =
            runCatching {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(context.packageName, 0).versionName
            }.getOrNull()?.takeIf { it.isNotBlank() } ?: "1.0.0"

        fun getInstalledVersionCode(context: Context): Long =
            runCatching {
                @Suppress("DEPRECATION")
                val info = context.packageManager.getPackageInfo(context.packageName, 0)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    info.longVersionCode
                } else {
                    info.versionCode.toLong()
                }
            }.getOrDefault(1L)

        fun isNewerVersion(current: String, latest: String): Boolean {
            if (current == latest) return false

            val currentParts = current.split('.', '-').mapNotNull { it.toIntOrNull() }
            val latestParts = latest.split('.', '-').mapNotNull { it.toIntOrNull() }

            val maxLen = maxOf(currentParts.size, latestParts.size)
            for (i in 0 until maxLen) {
                val c = currentParts.getOrElse(i) { 0 }
                val l = latestParts.getOrElse(i) { 0 }
                if (l > c) return true
                if (l < c) return false
            }
            return false
        }
    }
}
