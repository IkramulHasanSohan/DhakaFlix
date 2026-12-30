package com.dhakaflix.app.data

import com.dhakaflix.app.data.model.CategoryConfig
import com.dhakaflix.app.data.model.FtpServerPreset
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

    const val DEFAULT_FTP_SERVER_ID = "dhakaflix"

    val ftpServerPresets: List<FtpServerPreset> = listOf(
        FtpServerPreset(
            id = "dhakaflix",
            name = "DhakaFlix (Default)",
            rootUrl = "http://172.16.50.4/",
            isDefaultDhakaFlix = true
        ),
        FtpServerPreset(
            id = "ctgfun",
            name = "CTG Fun",
            rootUrl = "https://media.ctgfun.com/",
            isDefaultDhakaFlix = false
        ),
        FtpServerPreset(
            id = "isp_30_data",
            name = "ISP FTP (30.30.30.130/data)",
            rootUrl = "http://30.30.30.130/data/",
            isDefaultDhakaFlix = false
        ),
        FtpServerPreset(
            id = "isp_172_22",
            name = "ISP FTP (172.22.22.100)",
            rootUrl = "http://172.22.22.100/",
            isDefaultDhakaFlix = false
        ),
        FtpServerPreset(
            id = "mazeda",
            name = "Mazeda Networks FTP",
            rootUrl = "http://ftpweb.mazedanetworks.net/",
            isDefaultDhakaFlix = false
        ),
        FtpServerPreset(
            id = "circleftp_main",
            name = "Circle FTP (Main)",
            rootUrl = "http://main.circleftp.net/",
            isDefaultDhakaFlix = false
        ),
        FtpServerPreset(
            id = "circleftp_ftp4",
            name = "Circle FTP (FTP4)",
            rootUrl = "http://ftp4.circleftp.net/",
            isDefaultDhakaFlix = false
        ),
        FtpServerPreset(
            id = "isp_103_77",
            name = "ISP FTP (103.77.252.113)",
            rootUrl = "http://103.77.252.113/",
            isDefaultDhakaFlix = false
        ),
        FtpServerPreset(
            id = "ebox_live",
            name = "Ebox Live FTP",
            rootUrl = "http://fs.ebox.live/",
            isDefaultDhakaFlix = false
        ),
        FtpServerPreset(
            id = "isp_10_16_ftps3",
            name = "ISP FTP (10.16.100.206/ftps3)",
            rootUrl = "http://10.16.100.206/ftps3/",
            isDefaultDhakaFlix = false
        ),
        FtpServerPreset(
            id = "isp_10_16_ftps10",
            name = "ISP FTP (10.16.100.202/ftps10)",
            rootUrl = "http://10.16.100.202/ftps10/",
            isDefaultDhakaFlix = false
        )
    )

    fun findFtpPresetById(id: String): FtpServerPreset =
        ftpServerPresets.firstOrNull { it.id == id } ?: ftpServerPresets.first()

    fun findCategoryByIdIn(cats: List<CategoryConfig>, id: String): CategoryConfig? =
        cats.firstOrNull { it.id == id }

    fun findCategoryByUrlIn(cats: List<CategoryConfig>, url: String): CategoryConfig? {
        val decodedUrl = TitleParser.normalizeUrlForComparison(url)
        return cats
            .sortedByDescending { it.url.length }
            .firstOrNull { cat ->
                val catNorm = TitleParser.normalizeUrlForComparison(cat.url)
                decodedUrl.startsWith(catNorm, ignoreCase = true)
            }
    }

    fun findCategoryById(id: String): CategoryConfig? =
        findCategoryByIdIn(categories, id)

    fun findCategoryByUrl(url: String): CategoryConfig? =
        findCategoryByUrlIn(categories, url)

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

    fun isGenericMountFolder(name: String): Boolean {
        val norm = TitleParser.normalizeForSearch(name)
        if (norm.isBlank()) return false
        return norm in setOf(
            "data", "ftp", "media", "files", "public", "share", "server",
            "vod", "bdix", "content", "all", "video", "videos"
        ) || norm.startsWith("hdd") || norm.startsWith("disk") ||
            norm.startsWith("drive") || norm.startsWith("ftp ") ||
            (norm.startsWith("ftp") && norm.length <= 6)
    }

    fun buildCategoriesFromEntries(
        serverId: String,
        entries: List<com.dhakaflix.app.data.model.RemoteEntry>
    ): List<CategoryConfig> {
        val out = mutableListOf<CategoryConfig>()
        val seenUrls = HashSet<String>()
        val seenIds = HashSet<String>()

        for ((idx, entry) in entries.withIndex()) {
            if (!entry.isDirectory) continue
            if (TitleParser.isNonMediaFolder(entry.name) || TitleParser.isSeasonFolder(entry.name)) continue

            val normUrl = if (entry.fullUrl.endsWith("/")) entry.fullUrl else "${entry.fullUrl}/"
            val urlKey = TitleParser.normalizeUrlForComparison(normUrl).lowercase()
            if (!seenUrls.add(urlKey)) continue

            val rawSlug = TitleParser.normalizeForSearch(entry.name).replace(" ", "_")
            val baseSlug = rawSlug.ifBlank { "cat_$idx" }
            var catId = "ftp_${serverId}_$baseSlug"
            if (!seenIds.add(catId)) {
                catId = "${catId}_$idx"
                seenIds.add(catId)
            }

            val mediaType = inferMediaType(entry.name)
            out += CategoryConfig(
                id = catId,
                title = entry.name,
                url = normUrl,
                mediaType = mediaType,
                hasYearFolders = mediaType != MediaType.SERIES
            )
            if (out.size >= 24) break
        }
        return out
    }
}
