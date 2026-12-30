package com.dhakaflix.app.data.network

import com.dhakaflix.app.data.BloodBridge
import com.dhakaflix.app.data.TitleParser
import com.dhakaflix.app.data.model.H5aiItemsQuery
import com.dhakaflix.app.data.model.H5aiRequest
import com.dhakaflix.app.data.model.H5aiResponse
import com.dhakaflix.app.data.model.H5aiSearchQuery
import com.dhakaflix.app.data.model.H5aiSearchRequest
import com.dhakaflix.app.data.model.H5aiSearchResponse
import com.dhakaflix.app.data.model.RemoteEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.jsoup.Jsoup
import java.net.URI
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Fetches directory listings and optional server-side search results from DhakaFlix h5ai v0.29.0 storage nodes.
 * Primary: h5ai JSON API (POST ? with action="get").
 * Fallback: parses h5ai's server-rendered <div id="fallback"><table> HTML.
 */
class H5aiClient(
    val okHttp: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()
) {
    private val searchHttp: OkHttpClient by lazy {
        okHttp.newBuilder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .callTimeout(12, TimeUnit.SECONDS)
            .build()
    }
    private val json = Json { ignoreUnknownKeys = true }
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val dateFormatThreadLocal = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue(): SimpleDateFormat =
            SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
    }

    suspend fun listDirectory(directoryUrl: String): List<RemoteEntry> = withContext(Dispatchers.IO) {
        val normalizedUrl = if (directoryUrl.endsWith("/")) directoryUrl else "$directoryUrl/"
        val uri = URI(normalizedUrl)
        val origin = "${uri.scheme}://${uri.authority}"
        val rawPath = uri.rawPath.ifBlank { "/" }

        // 1. Try h5ai JSON API first (fast, includes exact Unix ms timestamps & byte sizes)
        val jsonResult = runCatching { fetchViaH5aiApi(origin, normalizedUrl, rawPath) }.getOrNull()
        if (!jsonResult.isNullOrEmpty()) {
            return@withContext jsonResult
        }

        // 2. Fallback to h5ai HTML <div id="fallback"><table>
        fetchViaHtmlFallback(origin, normalizedUrl, rawPath)
    }

    /**
     * Queries h5ai's built-in recursive server search API if enabled on the storage node.
     * Returns an empty list silently if the node has server-side search disabled or times out.
     */
    suspend fun searchServer(rootUrl: String, query: String): List<RemoteEntry> = withContext(Dispatchers.IO) {
        val trimmedQuery = query.trim()
        if (trimmedQuery.length < 2) return@withContext emptyList()

        val normalizedUrl = if (rootUrl.endsWith("/")) rootUrl else "$rootUrl/"
        val uri = runCatching { URI(normalizedUrl) }.getOrNull() ?: return@withContext emptyList()
        val origin = "${uri.scheme}://${uri.authority}"
        val rawPath = uri.rawPath.ifBlank { "/" }
        val decodedRootPath = normalizeDecodedPath(rawPath)

        val payload = json.encodeToString(
            H5aiSearchRequest(
                action = "get",
                search = H5aiSearchQuery(
                    href = rawPath,
                    pattern = trimmedQuery,
                    ignorecase = true
                )
            )
        )
        val req = Request.Builder()
            .url("${normalizedUrl}?")
            .header("User-Agent", "Mozilla/5.0 (Android 14; Mobile) DhakaFlix/1.0")
            .post(payload.toRequestBody(jsonMediaType))
            .build()

        runCatching {
            searchHttp.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use emptyList()
                val body = resp.body?.string().orEmpty()
                if (!body.trimStart().startsWith("{")) return@use emptyList()

                BloodBridge.parseH5aiSearchJson(body, origin, rawPath)?.let { return@use it }

                val parsed = json.decodeFromString<H5aiSearchResponse>(body)
                parsed.search.mapNotNull { item ->
                    val href = item.href
                    if (href.isBlank() || href.contains("/_h5ai/")) return@mapNotNull null
                    val decodedItemPath = normalizeDecodedPath(href)
                    if (decodedItemPath == decodedRootPath) return@mapNotNull null

                    val isDir = href.endsWith("/")
                    val name = TitleParser.decodeName(href)
                    if (name.isBlank()) return@mapNotNull null
                    if (isDir) {
                        if (TitleParser.isNonMediaFolder(name) || TitleParser.isSeasonFolder(name)) {
                            return@mapNotNull null
                        }
                    } else if (!TitleParser.isVideoFile(name)) {
                        return@mapNotNull null
                    }

                    val fullUrl = if (href.startsWith("http://") || href.startsWith("https://")) {
                        href
                    } else {
                        origin + if (href.startsWith("/")) href else "/$href"
                    }

                    RemoteEntry(
                        name = name,
                        fullUrl = fullUrl,
                        path = href,
                        isDirectory = isDir,
                        modifiedMillis = item.time ?: 0L,
                        sizeBytes = item.size ?: 0L
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun fetchViaH5aiApi(origin: String, normalizedUrl: String, rawPath: String): List<RemoteEntry> {
        val payload = json.encodeToString(
            H5aiRequest(action = "get", items = H5aiItemsQuery(href = rawPath, what = 1))
        )
        val req = Request.Builder()
            .url("${normalizedUrl}?")
            .header("User-Agent", "Mozilla/5.0 (Android 14; Mobile) DhakaFlix/1.0")
            .post(payload.toRequestBody(jsonMediaType))
            .build()

        okHttp.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return emptyList()
            val body = resp.body?.string().orEmpty()
            if (!body.trimStart().startsWith("{")) return emptyList()

            BloodBridge.parseH5aiJson(body, origin, rawPath)?.let { return it }

            val parsed = json.decodeFromString<H5aiResponse>(body)
            val decodedCurrentPath = normalizeDecodedPath(rawPath)

            return parsed.items
                .filter { item ->
                    val href = item.href
                    if (href.isBlank() || href.contains("/_h5ai/")) return@filter false
                    val decodedHref = normalizeDecodedPath(href)
                    if (decodedHref == decodedCurrentPath || !decodedHref.startsWith(decodedCurrentPath)) {
                        return@filter false
                    }
                    // Keep only direct children of currentPath
                    val relative = decodedHref.removePrefix(decodedCurrentPath).trimEnd('/')
                    relative.isNotEmpty() && !relative.contains('/')
                }
                .map { item ->
                    val isDir = item.href.endsWith("/")
                    val fullUrl = if (item.href.startsWith("http://") || item.href.startsWith("https://")) {
                        item.href
                    } else {
                        origin + if (item.href.startsWith("/")) item.href else "/${item.href}"
                    }
                    RemoteEntry(
                        name = TitleParser.decodeName(item.href),
                        fullUrl = fullUrl,
                        path = item.href,
                        isDirectory = isDir,
                        modifiedMillis = item.time ?: 0L,
                        sizeBytes = item.size ?: 0L
                    )
                }
        }
    }

    private fun fetchViaHtmlFallback(origin: String, normalizedUrl: String, rawPath: String): List<RemoteEntry> {
        val req = Request.Builder()
            .url(normalizedUrl)
            .header("User-Agent", "Mozilla/5.0 (Android 14; Mobile) DhakaFlix/1.0")
            .get()
            .build()

        val decodedCurrentPath = normalizeDecodedPath(rawPath)

        okHttp.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return emptyList()
            val html = resp.body?.string().orEmpty()
            BloodBridge.parseH5aiHtml(html, origin, normalizedUrl, rawPath)?.let { return it }
            val doc = Jsoup.parse(html, normalizedUrl)

            val rows = doc.select("#fallback table tr")
            val entries = mutableListOf<RemoteEntry>()

            for (row in rows) {
                val anchor = row.selectFirst("td.fb-n a") ?: continue
                val linkText = anchor.text().trim()
                val rawHref = anchor.attr("href").trim()
                if (rawHref.isEmpty() ||
                    rawHref == ".." ||
                    rawHref == "../" ||
                    linkText.equals("Parent Directory", ignoreCase = true) ||
                    rawHref.startsWith("http://browsehappy") ||
                    rawHref.contains("larsjung.de") ||
                    rawHref.contains("/_h5ai/")
                ) {
                    continue
                }
                val resolvedUrl = anchor.absUrl("href").ifBlank {
                    if (rawHref.startsWith("/")) origin + rawHref else normalizedUrl + rawHref
                }
                val path = runCatching { URI(resolvedUrl).rawPath }.getOrDefault(rawHref)
                val decodedPath = normalizeDecodedPath(path)

                // Strictly keep only direct children (prevents parent-directory loops)
                if (decodedPath == decodedCurrentPath || !decodedPath.startsWith(decodedCurrentPath)) {
                    continue
                }
                val relative = decodedPath.removePrefix(decodedCurrentPath).trimEnd('/')
                if (relative.isEmpty() || relative.contains('/')) {
                    continue
                }

                val isDir = resolvedUrl.endsWith("/")
                val dateText = row.selectFirst("td.fb-d")?.text()?.trim().orEmpty()
                val modified = runCatching { dateFormatThreadLocal.get()?.parse(dateText)?.time ?: 0L }
                    .getOrDefault(0L)

                entries += RemoteEntry(
                    name = linkText.ifBlank { TitleParser.decodeName(rawHref) },
                    fullUrl = resolvedUrl,
                    path = path,
                    isDirectory = isDir,
                    modifiedMillis = modified,
                    sizeBytes = 0L
                )
            }

            // Tertiary fallback: generic Apache/Nginx autoindex <a href> directory listing
            if (entries.isEmpty()) {
                val seen = HashSet<String>()
                for (anchor in doc.select("a[href]")) {
                    val linkText = anchor.text().trim()
                    val rawHref = anchor.attr("href").trim()
                    if (rawHref.isEmpty() ||
                        rawHref == ".." ||
                        rawHref == "../" ||
                        rawHref == "/" ||
                        rawHref.startsWith("?") ||
                        rawHref.startsWith("#") ||
                        rawHref.startsWith("javascript:", ignoreCase = true) ||
                        rawHref.startsWith("mailto:", ignoreCase = true) ||
                        linkText.equals("Parent Directory", ignoreCase = true) ||
                        rawHref.startsWith("http://browsehappy") ||
                        rawHref.contains("larsjung.de") ||
                        rawHref.contains("/_h5ai/")
                    ) {
                        continue
                    }
                    val resolvedUrl = anchor.absUrl("href").ifBlank {
                        if (rawHref.startsWith("/")) origin + rawHref else normalizedUrl + rawHref
                    }
                    if (!resolvedUrl.startsWith(origin, ignoreCase = true)) continue
                    val path = runCatching { URI(resolvedUrl).rawPath }.getOrDefault(rawHref)
                    val decodedPath = normalizeDecodedPath(path)
                    if (decodedPath == decodedCurrentPath || !decodedPath.startsWith(decodedCurrentPath)) {
                        continue
                    }
                    val relative = decodedPath.removePrefix(decodedCurrentPath).trimEnd('/')
                    if (relative.isEmpty() || relative.contains('/')) continue
                    if (!seen.add(decodedPath.lowercase())) continue

                    val isDir = resolvedUrl.endsWith("/")
                    val cleanName = linkText.trimEnd('/').ifBlank { TitleParser.decodeName(rawHref) }
                    entries += RemoteEntry(
                        name = cleanName,
                        fullUrl = resolvedUrl,
                        path = path,
                        isDirectory = isDir,
                        modifiedMillis = 0L,
                        sizeBytes = 0L
                    )
                }
            }
            return entries
        }
    }

    private fun normalizeDecodedPath(path: String): String {
        val decoded = TitleParser.decodePath(path).trim()
        val withLeading = if (decoded.startsWith("/")) decoded else "/$decoded"
        return withLeading.trimEnd('/') + "/"
    }
}
