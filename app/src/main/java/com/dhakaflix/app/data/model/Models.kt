package com.dhakaflix.app.data.model

import kotlinx.serialization.Serializable

enum class MediaType {
    MOVIE,
    SERIES,
    OTHER
}

data class CategoryConfig(
    val id: String,
    val title: String,
    val url: String,
    val mediaType: MediaType,
    val hasYearFolders: Boolean = true
)

data class RemoteEntry(
    val name: String,
    val fullUrl: String,
    val path: String,
    val isDirectory: Boolean,
    val modifiedMillis: Long = 0L,
    val sizeBytes: Long = 0L
)

data class ParsedTitle(
    val cleanTitle: String,
    val year: Int?,
    val quality: String?,
    val season: Int? = null,
    val episode: Int? = null
)

data class MediaItem(
    val id: String,
    val rawName: String,
    val title: String,
    val year: Int?,
    val quality: String?,
    val categoryId: String,
    val mediaType: MediaType,
    val url: String,
    val isDirectory: Boolean,
    val modifiedMillis: Long,
    val posterUrl: String? = null,
    val backdropUrl: String? = null,
    val overview: String? = null,
    val rating: Double? = null
)

data class PlayableFile(
    val name: String,
    val url: String,
    val sizeBytes: Long,
    val subtitleUrls: List<String> = emptyList()
)

@Serializable
data class H5aiRequest(
    val action: String = "get",
    val items: H5aiItemsQuery
)

@Serializable
data class H5aiItemsQuery(
    val href: String,
    val what: Int = 1
)

@Serializable
data class H5aiResponse(
    val items: List<H5aiItem> = emptyList()
)

@Serializable
data class H5aiItem(
    val href: String,
    val time: Long? = null,
    val size: Long? = null
)

@Serializable
data class TmdbSearchResponse(
    val results: List<TmdbResult> = emptyList()
)

@Serializable
data class TmdbResult(
    val id: Int = 0,
    val title: String? = null,
    val name: String? = null,
    val overview: String? = null,
    val poster_path: String? = null,
    val backdrop_path: String? = null,
    val vote_average: Double? = null
)
