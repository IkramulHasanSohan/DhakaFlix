package com.dhakaflix.app.data.network

import com.dhakaflix.app.data.model.MediaType
import com.dhakaflix.app.data.model.TmdbResult
import com.dhakaflix.app.data.model.TmdbSearchResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

class TmdbClient(
    private val okHttp: OkHttpClient
) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun searchMetadata(
        apiKey: String,
        title: String,
        year: Int?,
        mediaType: MediaType
    ): TmdbResult? = withContext(Dispatchers.IO) {
        if (apiKey.isBlank() || title.isBlank()) return@withContext null

        val endpoint = if (mediaType == MediaType.SERIES) "search/tv" else "search/movie"
        val urlBuilder = "https://api.themoviedb.org/3/$endpoint".toHttpUrl().newBuilder()
            .addQueryParameter("api_key", apiKey.trim())
            .addQueryParameter("query", title)

        if (year != null) {
            val yearParam = if (mediaType == MediaType.SERIES) "first_air_date_year" else "year"
            urlBuilder.addQueryParameter(yearParam, year.toString())
        }

        val req = Request.Builder().url(urlBuilder.build()).get().build()
        runCatching {
            okHttp.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext null
                val body = resp.body?.string().orEmpty()
                val decoded = json.decodeFromString<TmdbSearchResponse>(body)
                decoded.results.firstOrNull()
            }
        }.getOrNull()
    }

    companion object {
        fun posterUrl(path: String?): String? =
            path?.takeIf { it.isNotBlank() }?.let { "https://image.tmdb.org/t/p/w342$it" }

        fun backdropUrl(path: String?): String? =
            path?.takeIf { it.isNotBlank() }?.let { "https://image.tmdb.org/t/p/w780$it" }
    }
}
