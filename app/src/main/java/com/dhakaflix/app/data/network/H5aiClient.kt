package com.dhakaflix.app.data.network

import com.dhakaflix.app.data.TitleParser
import com.dhakaflix.app.data.model.H5aiItemsQuery
import com.dhakaflix.app.data.model.H5aiRequest
import com.dhakaflix.app.data.model.H5aiResponse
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
 * Fetches directory listings from DhakaFlix h5ai v0.29.0 storage nodes.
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
    private val json = Json { ignoreUnknownKeys = true }
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val dateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)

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

            val parsed = json.decodeFromString<H5aiResponse>(body)
            val currentPath = rawPath.trimEnd('/') + "/"

            return parsed.items
                .filter { item ->
                    val href = item.href
                    href != currentPath &&
                        href.startsWith(currentPath) &&
                        !href.contains("/_h5ai/")
                }
                .filter { item ->
                    // Keep only direct children of currentPath
                    val relative = item.href.removePrefix(currentPath).trimEnd('/')
                    relative.isNotEmpty() && !relative.contains('/')
                }
                .map { item ->
                    val isDir = item.href.endsWith("/")
                    RemoteEntry(
                        name = TitleParser.decodeName(item.href),
                        fullUrl = origin + item.href,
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

        okHttp.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return emptyList()
            val html = resp.body?.string().orEmpty()
            val doc = Jsoup.parse(html, normalizedUrl)

            val rows = doc.select("#fallback table tr")
            val entries = mutableListOf<RemoteEntry>()

            for (row in rows) {
                val anchor = row.selectFirst("td.fb-n a") ?: continue
                val rawHref = anchor.attr("href").trim()
                if (rawHref.isEmpty() || rawHref == ".." || rawHref == "../" || rawHref.startsWith("http://browsehappy") || rawHref.contains("larsjung.de")) {
                    continue
                }
                val resolvedUrl = anchor.absUrl("href").ifBlank {
                    if (rawHref.startsWith("/")) origin + rawHref else normalizedUrl + rawHref
                }
                val isDir = resolvedUrl.endsWith("/")
                val dateText = row.selectFirst("td.fb-d")?.text()?.trim().orEmpty()
                val modified = runCatching { dateFormat.parse(dateText)?.time ?: 0L }.getOrDefault(0L)
                val path = runCatching { URI(resolvedUrl).rawPath }.getOrDefault(rawHref)

                if (path == rawPath) continue

                entries += RemoteEntry(
                    name = anchor.text().trim().ifBlank { TitleParser.decodeName(rawHref) },
                    fullUrl = resolvedUrl,
                    path = path,
                    isDirectory = isDir,
                    modifiedMillis = modified,
                    sizeBytes = 0L
                )
            }
            return entries
        }
    }
}
