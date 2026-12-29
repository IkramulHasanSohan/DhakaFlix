package com.dhakaflix.app.data

import com.dhakaflix.app.data.model.CategoryConfig
import com.dhakaflix.app.data.model.MediaType

/**
 * Exact storage node URLs mapped from http://172.16.50.4/ (DhakaFlix portal).
 * All nodes below run h5ai v0.29.0 with a clean HTML fallback table.
 */
object DhakaFlixCatalog {
    const val PORTAL_URL = "http://172.16.50.4/"

    val categories: List<CategoryConfig> = listOf(
        CategoryConfig(
            id = "english_1080p",
            title = "English Movies (1080p)",
            url = "http://172.16.50.14/DHAKA-FLIX-14/English%20Movies%20%281080p%29/",
            mediaType = MediaType.MOVIE,
            hasYearFolders = true
        ),
        CategoryConfig(
            id = "hindi_movies",
            title = "Hindi Movies",
            url = "http://172.16.50.14/DHAKA-FLIX-14/Hindi%20Movies/",
            mediaType = MediaType.MOVIE,
            hasYearFolders = true
        ),
        CategoryConfig(
            id = "tv_web_series",
            title = "TV & Web Series",
            url = "http://172.16.50.12/DHAKA-FLIX-12/TV-WEB-Series/",
            mediaType = MediaType.SERIES,
            hasYearFolders = false
        ),
        CategoryConfig(
            id = "korean_series",
            title = "Korean TV & Web Series",
            url = "http://172.16.50.14/DHAKA-FLIX-14/KOREAN%20TV%20%26%20WEB%20Series/",
            mediaType = MediaType.SERIES,
            hasYearFolders = false
        ),
        CategoryConfig(
            id = "anime_series",
            title = "Anime & Cartoon Series",
            url = "http://172.16.50.10/DHAKA-FLIX-10/Anime%20%26%20Cartoon%20TV%20Series/",
            mediaType = MediaType.SERIES,
            hasYearFolders = false
        ),
        CategoryConfig(
            id = "south_movies",
            title = "South Indian Movies",
            url = "http://172.16.50.14/DHAKA-FLIX-14/SOUTH%20INDIAN%20MOVIES/South%20Movies/",
            mediaType = MediaType.MOVIE,
            hasYearFolders = true
        ),
        CategoryConfig(
            id = "south_hindi_dubbed",
            title = "South Indian (Hindi Dubbed)",
            url = "http://172.16.50.14/DHAKA-FLIX-14/SOUTH%20INDIAN%20MOVIES/Hindi%20Dubbed/",
            mediaType = MediaType.MOVIE,
            hasYearFolders = true
        ),
        CategoryConfig(
            id = "animation_1080p",
            title = "Animation Movies (1080p)",
            url = "http://172.16.50.14/DHAKA-FLIX-14/Animation%20Movies%20%281080p%29/",
            mediaType = MediaType.MOVIE,
            hasYearFolders = true
        ),
        CategoryConfig(
            id = "kolkata_bangla",
            title = "Kolkata Bangla Movies",
            url = "http://172.16.50.7/DHAKA-FLIX-7/Kolkata%20Bangla%20Movies/",
            mediaType = MediaType.MOVIE,
            hasYearFolders = true
        ),
        CategoryConfig(
            id = "imdb_top_250",
            title = "IMDb Top 250",
            url = "http://172.16.50.14/DHAKA-FLIX-14/IMDb%20Top-250%20Movies/",
            mediaType = MediaType.MOVIE,
            hasYearFolders = false
        ),
        CategoryConfig(
            id = "english_movies",
            title = "English Movies (Archive)",
            url = "http://172.16.50.7/DHAKA-FLIX-7/English%20Movies/",
            mediaType = MediaType.MOVIE,
            hasYearFolders = true
        ),
        CategoryConfig(
            id = "foreign_movies",
            title = "Foreign Language Movies",
            url = "http://172.16.50.7/DHAKA-FLIX-7/Foreign%20Language%20Movies/",
            mediaType = MediaType.MOVIE,
            hasYearFolders = true
        ),
        CategoryConfig(
            id = "documentary",
            title = "Documentaries",
            url = "http://172.16.50.10/DHAKA-FLIX-10/Documentary/",
            mediaType = MediaType.OTHER,
            hasYearFolders = false
        )
    )

    val storageRoots: List<String> = listOf(
        "http://172.16.50.14/DHAKA-FLIX-14/",
        "http://172.16.50.12/DHAKA-FLIX-12/",
        "http://172.16.50.10/DHAKA-FLIX-10/",
        "http://172.16.50.7/DHAKA-FLIX-7/"
    )

    fun findCategoryById(id: String): CategoryConfig? =
        categories.firstOrNull { it.id == id }

    fun findCategoryByUrl(url: String): CategoryConfig? {
        val decodedUrl = TitleParser.normalizeUrlForComparison(url)
        return categories
            .sortedByDescending { it.url.length }
            .firstOrNull { cat ->
                val catNorm = TitleParser.normalizeUrlForComparison(cat.url)
                decodedUrl.startsWith(catNorm, ignoreCase = true)
            }
    }

    fun inferMediaType(folderName: String): MediaType {
        val lower = folderName.lowercase()
        return when {
            lower.contains("series") || lower.contains("tv") || lower.contains("drama") ||
                lower.contains("anime") || lower.contains("cartoon") || lower.contains("natok") -> MediaType.SERIES
            lower.contains("movie") || lower.contains("film") || lower.contains("imdb") ||
                lower.contains("cinema") || lower.contains("dubbed") -> MediaType.MOVIE
            else -> MediaType.OTHER
        }
    }
}
