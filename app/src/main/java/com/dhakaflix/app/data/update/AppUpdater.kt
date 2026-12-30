package com.dhakaflix.app.data.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

@Serializable
private data class GitHubReleaseAssetDto(
    val name: String = "",
    @SerialName("browser_download_url") val browserDownloadUrl: String = "",
    val size: Long = 0L
)

@Serializable
private data class GitHubReleaseDto(
    @SerialName("tag_name") val tagName: String = "",
    val name: String = "",
    @SerialName("html_url") val htmlUrl: String = "",
    val body: String = "",
    val draft: Boolean = false,
    val prerelease: Boolean = false,
    val assets: List<GitHubReleaseAssetDto> = emptyList()
)

data class AppUpdateInfo(
    val tagName: String,
    val versionName: String,
    val releaseName: String,
    val releaseNotes: String,
    val assetName: String,
    val downloadUrl: String,
    val assetSizeBytes: Long,
    val releasePageUrl: String
)

data class UpdateUiState(
    val currentVersion: String = "2.1.0",
    val isWifiConnected: Boolean = false,
    val availableUpdate: AppUpdateInfo? = null,
    val showPromptDialog: Boolean = false,
    val isChecking: Boolean = false,
    val isDownloading: Boolean = false,
    val downloadProgress: Float = 0f,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val downloadedApkFile: File? = null,
    val needsInstallPermission: Boolean = false,
    val statusMessage: String? = null,
    val errorMessage: String? = null
)

/**
 * Monitors Wi-Fi connectivity and checks GitHub Releases for newer DhakaFlix APK versions.
 * Only prompts and downloads updates when the device is connected to a Wi-Fi network.
 */
class AppUpdater(
    context: Context,
    baseOkHttp: OkHttpClient
) {
    companion object {
        const val GITHUB_REPO = "IkramulHasanSohan/DhakaFlix"
        const val LATEST_RELEASE_URL =
            "https://api.github.com/repos/$GITHUB_REPO/releases/latest"

        fun parseSemVer(raw: String): SemVer {
            val stripped = raw.trim().removePrefix("v").removePrefix("V")
            val dashIdx = stripped.indexOf('-')
            val isPre = dashIdx >= 0
            val base = if (isPre) stripped.substring(0, dashIdx) else stripped
            val parts = base.split('.')
            fun parsePart(idx: Int): Int =
                parts.getOrNull(idx)?.takeWhile { it.isDigit() }?.toIntOrNull() ?: 0
            return SemVer(
                major = parsePart(0),
                minor = parsePart(1),
                patch = parsePart(2),
                isPrerelease = isPre
            )
        }

        fun isNewerVersion(candidate: String, current: String): Boolean {
            val a = parseSemVer(candidate)
            val b = parseSemVer(current)
            if (a.major != b.major) return a.major > b.major
            if (a.minor != b.minor) return a.minor > b.minor
            if (a.patch != b.patch) return a.patch > b.patch
            return !a.isPrerelease && b.isPrerelease
        }

        fun formatBytesMb(bytes: Long): String {
            if (bytes <= 0L) return ""
            val mb = bytes.toDouble() / (1024.0 * 1024.0)
            return String.format(java.util.Locale.US, "%.1f MB", mb)
        }
    }

    data class SemVer(
        val major: Int,
        val minor: Int,
        val patch: Int,
        val isPrerelease: Boolean
    )

    private val appContext = context.applicationContext
    private val connectivityManager =
        appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = Json { ignoreUnknownKeys = true }

    private val apiHttp: OkHttpClient = baseOkHttp.newBuilder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .callTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val downloadHttp: OkHttpClient = baseOkHttp.newBuilder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .callTimeout(0, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val currentVersion: String = resolveCurrentVersionName(appContext)
    private var autoCheckedThisSession = false
    private var dismissedTagThisSession: String? = null
    private var downloadJob: Job? = null

    private val _state = MutableStateFlow(
        UpdateUiState(
            currentVersion = currentVersion,
            isWifiConnected = isCurrentlyOnWifi()
        )
    )
    val state: StateFlow<UpdateUiState> = _state.asStateFlow()

    private val wifiCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            onWifiStateChanged()
        }

        override fun onCapabilitiesChanged(
            network: Network,
            networkCapabilities: NetworkCapabilities
        ) {
            onWifiStateChanged()
        }

        override fun onLost(network: Network) {
            onWifiStateChanged()
        }
    }

    init {
        registerWifiMonitor()
        if (_state.value.isWifiConnected) {
            triggerAutoCheckIfNeeded()
        }
    }

    private fun resolveCurrentVersionName(context: Context): String = runCatching {
        val pm = context.packageManager
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(context.packageName, 0)
        }
        info.versionName?.takeIf { it.isNotBlank() } ?: "2.1.0"
    }.getOrDefault("2.1.0")

    fun isCurrentlyOnWifi(): Boolean = runCatching {
        val network = connectivityManager.activeNetwork ?: return false
        val caps = connectivityManager.getNetworkCapabilities(network) ?: return false
        caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }.getOrDefault(false)

    private fun registerWifiMonitor() {
        runCatching {
            val request = NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            connectivityManager.registerNetworkCallback(request, wifiCallback)
        }
    }

    private fun onWifiStateChanged() {
        val wifiNow = isCurrentlyOnWifi()
        _state.update { cur ->
            val shouldReopenPrompt = wifiNow &&
                cur.availableUpdate != null &&
                cur.availableUpdate.tagName != dismissedTagThisSession
            cur.copy(
                isWifiConnected = wifiNow,
                showPromptDialog = when {
                    !wifiNow && !cur.isDownloading && cur.downloadedApkFile == null -> false
                    shouldReopenPrompt -> true
                    else -> cur.showPromptDialog
                }
            )
        }
        if (wifiNow) {
            triggerAutoCheckIfNeeded()
        }
    }

    fun triggerAutoCheckIfNeeded() {
        if (autoCheckedThisSession) return
        if (!isCurrentlyOnWifi()) return
        autoCheckedThisSession = true
        scope.launch {
            checkForUpdate(manual = false)
        }
    }

    suspend fun checkForUpdate(manual: Boolean = false): AppUpdateInfo? = withContext(Dispatchers.IO) {
        val wifi = isCurrentlyOnWifi()
        _state.update { it.copy(isWifiConnected = wifi) }
        if (!wifi) {
            if (manual) {
                _state.update {
                    it.copy(
                        isChecking = false,
                        errorMessage = null,
                        statusMessage = "Connect to a Wi-Fi network to check for and download updates."
                    )
                }
            }
            return@withContext null
        }

        if (_state.value.isChecking) return@withContext _state.value.availableUpdate
        _state.update {
            it.copy(
                isChecking = true,
                errorMessage = null,
                statusMessage = if (manual) "Checking for updates..." else it.statusMessage
            )
        }

        val req = Request.Builder()
            .url(LATEST_RELEASE_URL)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "DhakaFlix-Android/$currentVersion")
            .get()
            .build()

        val result = runCatching {
            apiHttp.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    error("GitHub returned HTTP ${resp.code}")
                }
                val body = resp.body?.string().orEmpty()
                val dto = json.decodeFromString<GitHubReleaseDto>(body)
                if (dto.draft || dto.prerelease || dto.tagName.isBlank()) {
                    return@use null
                }
                if (!isNewerVersion(dto.tagName, currentVersion)) {
                    return@use null
                }
                val apkAsset = dto.assets.firstOrNull { asset ->
                    val lower = asset.name.lowercase()
                    lower.endsWith(".apk") &&
                        !lower.endsWith(".sha256") &&
                        asset.browserDownloadUrl.isNotBlank()
                } ?: return@use null

                val cleanVer = dto.tagName.trim().removePrefix("v").removePrefix("V")
                AppUpdateInfo(
                    tagName = dto.tagName.trim(),
                    versionName = cleanVer,
                    releaseName = dto.name.trim().ifBlank { "DhakaFlix ${dto.tagName.trim()}" },
                    releaseNotes = dto.body.trim(),
                    assetName = apkAsset.name,
                    downloadUrl = apkAsset.browserDownloadUrl,
                    assetSizeBytes = apkAsset.size,
                    releasePageUrl = dto.htmlUrl.ifBlank {
                        "https://github.com/$GITHUB_REPO/releases/tag/${dto.tagName.trim()}"
                    }
                )
            }
        }

        result.fold(
            onSuccess = { update ->
                if (update != null) {
                    val stillOnWifi = isCurrentlyOnWifi()
                    val shouldPrompt = stillOnWifi && (manual || dismissedTagThisSession != update.tagName)
                    if (manual) {
                        dismissedTagThisSession = null
                    }
                    _state.update { cur ->
                        val existingFile = cur.downloadedApkFile?.takeIf {
                            it.exists() && it.name == update.assetName
                        }
                        cur.copy(
                            isWifiConnected = stillOnWifi,
                            isChecking = false,
                            availableUpdate = update,
                            showPromptDialog = shouldPrompt,
                            downloadedApkFile = existingFile,
                            statusMessage = "Update ${update.tagName} available",
                            errorMessage = null
                        )
                    }
                } else {
                    _state.update {
                        it.copy(
                            isChecking = false,
                            availableUpdate = null,
                            showPromptDialog = false,
                            statusMessage = if (manual) "You're on the latest version (v$currentVersion)." else null,
                            errorMessage = null
                        )
                    }
                }
                update
            },
            onFailure = { err ->
                _state.update {
                    it.copy(
                        isChecking = false,
                        statusMessage = if (manual) "Could not check for updates: ${err.message ?: "Network error"}" else it.statusMessage
                    )
                }
                null
            }
        )
    }

    fun dismissPrompt() {
        val tag = _state.value.availableUpdate?.tagName
        if (tag != null) {
            dismissedTagThisSession = tag
        }
        _state.update { it.copy(showPromptDialog = false) }
    }

    fun reopenPrompt() {
        if (_state.value.availableUpdate != null && isCurrentlyOnWifi()) {
            _state.update { it.copy(showPromptDialog = true, errorMessage = null) }
        }
    }

    fun startDownload() {
        val update = _state.value.availableUpdate ?: return
        if (_state.value.isDownloading) return

        if (!isCurrentlyOnWifi()) {
            _state.update {
                it.copy(
                    isWifiConnected = false,
                    errorMessage = "Connect to a Wi-Fi network to download this update."
                )
            }
            return
        }

        downloadJob?.cancel()
        downloadJob = scope.launch {
            _state.update {
                it.copy(
                    isDownloading = true,
                    downloadProgress = 0f,
                    downloadedBytes = 0L,
                    totalBytes = update.assetSizeBytes.coerceAtLeast(0L),
                    downloadedApkFile = null,
                    needsInstallPermission = false,
                    errorMessage = null,
                    statusMessage = "Downloading ${update.assetName}..."
                )
            }

            val updatesDir = File(appContext.cacheDir, "updates").apply { mkdirs() }
            // Clean previous cached update APKs before downloading the new one
            updatesDir.listFiles()?.forEach { old ->
                if (old.isFile) runCatching { old.delete() }
            }

            val finalFile = File(updatesDir, update.assetName)
            val partFile = File(updatesDir, "${update.assetName}.part")

            try {
                val req = Request.Builder()
                    .url(update.downloadUrl)
                    .header("User-Agent", "DhakaFlix-Android/$currentVersion")
                    .get()
                    .build()

                downloadHttp.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        error("Download failed (HTTP ${resp.code})")
                    }
                    val body = resp.body ?: error("Empty download response")
                    val contentLength = body.contentLength().takeIf { it > 0L }
                        ?: update.assetSizeBytes.coerceAtLeast(0L)

                    var downloaded = 0L
                    var lastEmitMs = 0L
                    val buffer = ByteArray(16 * 1024)

                    body.byteStream().use { input ->
                        FileOutputStream(partFile).use { output ->
                            while (true) {
                                if (!isActive) throw CancellationException("Download cancelled")
                                val read = input.read(buffer)
                                if (read == -1) break
                                output.write(buffer, 0, read)
                                downloaded += read

                                val now = System.currentTimeMillis()
                                if (now - lastEmitMs >= 100L) {
                                    lastEmitMs = now
                                    if (!isCurrentlyOnWifi()) {
                                        error("Wi-Fi disconnected during download. Reconnect to Wi-Fi and tap Retry.")
                                    }
                                    val progress = if (contentLength > 0L) {
                                        (downloaded.toFloat() / contentLength.toFloat()).coerceIn(0f, 1f)
                                    } else 0f
                                    _state.update {
                                        it.copy(
                                            downloadedBytes = downloaded,
                                            totalBytes = contentLength,
                                            downloadProgress = progress
                                        )
                                    }
                                }
                            }
                            output.flush()
                        }
                    }

                    if (downloaded <= 0L) {
                        error("Downloaded APK file was empty")
                    }
                    if (finalFile.exists()) finalFile.delete()
                    if (!partFile.renameTo(finalFile)) {
                        partFile.copyTo(finalFile, overwrite = true)
                        partFile.delete()
                    }

                    _state.update {
                        it.copy(
                            isDownloading = false,
                            downloadProgress = 1f,
                            downloadedBytes = downloaded,
                            totalBytes = contentLength.coerceAtLeast(downloaded),
                            downloadedApkFile = finalFile,
                            errorMessage = null,
                            statusMessage = "Download complete! Ready to install."
                        )
                    }

                    withContext(Dispatchers.Main) {
                        installDownloadedApk(appContext)
                    }
                }
            } catch (ce: CancellationException) {
                runCatching { partFile.delete() }
                _state.update {
                    it.copy(
                        isDownloading = false,
                        downloadProgress = 0f,
                        downloadedBytes = 0L,
                        statusMessage = "Download cancelled"
                    )
                }
            } catch (e: Exception) {
                runCatching { partFile.delete() }
                _state.update {
                    it.copy(
                        isDownloading = false,
                        isWifiConnected = isCurrentlyOnWifi(),
                        errorMessage = e.message ?: "Failed to download update",
                        statusMessage = null
                    )
                }
            }
        }
    }

    fun cancelDownload() {
        downloadJob?.cancel()
        downloadJob = null
    }

    fun installDownloadedApk(context: Context = appContext) {
        val apkFile = _state.value.downloadedApkFile ?: return
        if (!apkFile.exists()) {
            _state.update {
                it.copy(
                    downloadedApkFile = null,
                    errorMessage = "Downloaded file is missing. Please tap Download Update again."
                )
            }
            return
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !appContext.packageManager.canRequestPackageInstalls()
        ) {
            _state.update {
                it.copy(
                    needsInstallPermission = true,
                    statusMessage = "Allow 'Install unknown apps' for DhakaFlix, then return and tap Install Update."
                )
            }
            val permIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${appContext.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(permIntent) }
            return
        }

        val apkUri = FileProvider.getUriForFile(
            appContext,
            "${appContext.packageName}.fileprovider",
            apkFile
        )
        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(apkUri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching {
            context.startActivity(installIntent)
            _state.update {
                it.copy(
                    needsInstallPermission = false,
                    statusMessage = "Installer opened — confirm Update to install in place."
                )
            }
        }.onFailure { err ->
            _state.update {
                it.copy(errorMessage = "Could not launch installer: ${err.message}")
            }
        }
    }
}
