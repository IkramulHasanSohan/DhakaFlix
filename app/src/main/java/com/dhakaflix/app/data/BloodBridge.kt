package com.dhakaflix.app.data

import android.os.Build
import com.dhakaflix.app.data.model.ParsedTitle
import com.dhakaflix.app.data.model.RemoteEntry
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Native JNI bridge into DhakaFlix's Blood core engine (`libdhakaflix_blood.so`).
 *
 * Blood's `android-arm64` target targets Android API 28+ (`aarch64-unknown-linux-android28`).
 * On compatible arm64 devices (API 28+), parsing, bucket classification, h5ai JSON/HTML
 * extraction, and search scoring run natively in compiled Blood code. On non-arm64 emulators
 * or older API 24-27 devices, every method gracefully falls back to null so the Kotlin
 * fallback runs seamlessly without crashing.
 */
object BloodBridge {
    private val json = Json { ignoreUnknownKeys = true }

    @Serializable
    private data class BloodParsedTitle(
        @SerialName("clean_title") val cleanTitle: String,
        val year: Int? = null,
        val quality: String? = null,
        val season: Int? = null,
        val episode: Int? = null
    )

    @Serializable
    private data class BloodRemoteEntry(
        val name: String,
        @SerialName("full_url") val fullUrl: String,
        val path: String,
        @SerialName("is_directory") val isDirectory: Boolean,
        @SerialName("modified_millis") val modifiedMillis: Long = 0L,
        @SerialName("size_bytes") val sizeBytes: Long = 0L
    )

    @Serializable
    private data class BloodScoreRequest(
        @SerialName("clean_title") val cleanTitle: String,
        @SerialName("raw_name") val rawName: String,
        @SerialName("search_text") val searchText: String,
        @SerialName("is_directory") val isDirectory: Boolean = false,
        val query: String
    )

    val isAvailable: Boolean
    val engineVersion: Int

    init {
        var loaded = false
        var version = 0
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try {
                System.loadLibrary("dhakaflix_blood")
                System.loadLibrary("dhakaflix_jni")
                version = nativeVersion()
                loaded = version > 0
            } catch (_: Throwable) {
                loaded = false
                version = 0
            }
        }
        isAvailable = loaded
        engineVersion = version
    }

    @JvmStatic
    private external fun nativeVersion(): Int

    @JvmStatic
    private external fun nativeIsBucketFolder(name: ByteArray, depth: Int, hasYearFolders: Boolean): Boolean

    @JvmStatic
    private external fun nativeParseTitle(input: ByteArray): ByteArray?

    @JvmStatic
    private external fun nativeNormalizeSearch(input: ByteArray): ByteArray?

    @JvmStatic
    private external fun nativeParseH5aiJson(
        body: ByteArray,
        origin: ByteArray,
        rawPath: ByteArray,
        isSearch: Boolean
    ): ByteArray?

    @JvmStatic
    private external fun nativeParseH5aiHtml(
        html: ByteArray,
        origin: ByteArray,
        normUrl: ByteArray,
        rawPath: ByteArray
    ): ByteArray?

    @JvmStatic
    private external fun nativeScoreMatch(reqJson: ByteArray): Long

    fun parseTitle(rawName: String): ParsedTitle? {
        if (!isAvailable) return null
        return runCatching {
            val out = nativeParseTitle(rawName.toByteArray(Charsets.UTF_8)) ?: return null
            val decoded = json.decodeFromString<BloodParsedTitle>(out.toString(Charsets.UTF_8))
            ParsedTitle(
                cleanTitle = decoded.cleanTitle,
                year = decoded.year,
                quality = decoded.quality,
                season = decoded.season,
                episode = decoded.episode
            )
        }.getOrNull()
    }

    fun isCandidateBucketFolder(name: String, depth: Int, categoryHasYearFolders: Boolean): Boolean? {
        if (!isAvailable) return null
        return runCatching {
            nativeIsBucketFolder(name.toByteArray(Charsets.UTF_8), depth, categoryHasYearFolders)
        }.getOrNull()
    }

    fun normalizeForSearch(text: String): String? {
        if (!isAvailable) return null
        return runCatching {
            nativeNormalizeSearch(text.toByteArray(Charsets.UTF_8))?.toString(Charsets.UTF_8)
        }.getOrNull()
    }

    fun parseH5aiJson(body: String, origin: String, rawPath: String): List<RemoteEntry>? {
        if (!isAvailable) return null
        return runCatching {
            val out = nativeParseH5aiJson(
                body.toByteArray(Charsets.UTF_8),
                origin.toByteArray(Charsets.UTF_8),
                rawPath.toByteArray(Charsets.UTF_8),
                false
            ) ?: return null
            json.decodeFromString<List<BloodRemoteEntry>>(out.toString(Charsets.UTF_8)).map {
                RemoteEntry(
                    name = it.name,
                    fullUrl = it.fullUrl,
                    path = it.path,
                    isDirectory = it.isDirectory,
                    modifiedMillis = it.modifiedMillis,
                    sizeBytes = it.sizeBytes
                )
            }
        }.getOrNull()
    }

    fun parseH5aiSearchJson(body: String, origin: String, rawPath: String): List<RemoteEntry>? {
        if (!isAvailable) return null
        return runCatching {
            val out = nativeParseH5aiJson(
                body.toByteArray(Charsets.UTF_8),
                origin.toByteArray(Charsets.UTF_8),
                rawPath.toByteArray(Charsets.UTF_8),
                true
            ) ?: return null
            json.decodeFromString<List<BloodRemoteEntry>>(out.toString(Charsets.UTF_8)).map {
                RemoteEntry(
                    name = it.name,
                    fullUrl = it.fullUrl,
                    path = it.path,
                    isDirectory = it.isDirectory,
                    modifiedMillis = it.modifiedMillis,
                    sizeBytes = it.sizeBytes
                )
            }
        }.getOrNull()
    }

    fun parseH5aiHtml(html: String, origin: String, normUrl: String, rawPath: String): List<RemoteEntry>? {
        if (!isAvailable) return null
        return runCatching {
            val out = nativeParseH5aiHtml(
                html.toByteArray(Charsets.UTF_8),
                origin.toByteArray(Charsets.UTF_8),
                normUrl.toByteArray(Charsets.UTF_8),
                rawPath.toByteArray(Charsets.UTF_8)
            ) ?: return null
            json.decodeFromString<List<BloodRemoteEntry>>(out.toString(Charsets.UTF_8)).map {
                RemoteEntry(
                    name = it.name,
                    fullUrl = it.fullUrl,
                    path = it.path,
                    isDirectory = it.isDirectory,
                    modifiedMillis = it.modifiedMillis,
                    sizeBytes = it.sizeBytes
                )
            }
        }.getOrNull()
    }

    fun scoreMatch(
        cleanTitle: String,
        rawName: String,
        searchText: String,
        isDirectory: Boolean,
        query: String
    ): Long? {
        if (!isAvailable) return null
        return runCatching {
            val payload = json.encodeToString(
                BloodScoreRequest(
                    cleanTitle = cleanTitle,
                    rawName = rawName,
                    searchText = searchText,
                    isDirectory = isDirectory,
                    query = query
                )
            )
            nativeScoreMatch(payload.toByteArray(Charsets.UTF_8))
        }.getOrNull()
    }
}
