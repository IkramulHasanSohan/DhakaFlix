package com.dhakaflix.app.data

import com.dhakaflix.app.data.model.ParsedTitle
import java.net.URLDecoder

object TitleParser {
    private val VIDEO_EXTENSIONS = setOf("mp4", "mkv", "avi", "webm", "mov", "m4v", "ts")
    private val SUBTITLE_EXTENSIONS = setOf("srt", "vtt", "ass", "ssa")

    private val YEAR_REGEX = Regex("""\b(19\d{2}|20\d{2})\b""")
    private val QUALITY_REGEX = Regex("""\b(2160p|4K|1080p|720p|480p|BluRay|WEBRip|WEB-DL|HDRip|BRRip|HEVC|x265|x264)\b""", RegexOption.IGNORE_CASE)
    private val SEASON_EP_REGEX = Regex("""S(\d{1,2})E(\d{1,2})""", RegexOption.IGNORE_CASE)
    private val JUNK_TAGS = Regex(
        """\b(1080p|720p|480p|2160p|4k|bluray|brrip|webrip|web-dl|hdrip|dvdrip|x264|x265|hevc|10bit|aac|ac3|dts|dd5\.1|dual\s*audio|hindi|english|esub|yify|yts|rarbg|psa|amzn|nf|hmax|extended|unrated|repack|proper)\b.*$""",
        RegexOption.IGNORE_CASE
    )
    private val YEAR_FOLDER_REGEX = Regex("""^\(?\s*(19\d{2}|20\d{2})\s*\)?""")
    private val PURE_YEAR_BUCKET_REGEX = Regex(
        """^\(?\s*(?:19\d{2}|20\d{2})\s*\)?(?:\s*(?:[-–—&/]|to|and)\s*\(?\s*(?:19\d{2}|20\d{2}|before|earlier|older)\s*\)?|\s*'s|\s*s)?$|^before\s+(?:19\d{2}|20\d{2})$|^(?:19\d{2}|20\d{2})\s*&\s*(?:before|earlier)$""",
        RegexOption.IGNORE_CASE
    )
    private val SINGLE_ALPHA_BUCKET_REGEX = Regex(
        """^[\(\[\s]*(?:[A-Z]|#|0\s*[-–—]\s*9)[\)\]\s]*$""",
        RegexOption.IGNORE_CASE
    )
    private val ALPHA_RANGE_REGEX = Regex(
        """(?<![A-Za-z0-9])([A-Za-z0-9])\s*[-–—―−]\s*([A-Za-z0-9])(?![A-Za-z0-9])"""
    )
    private val SEASON_FOLDER_REGEX = Regex(
        """^(?:season|series|book|part|vol(?:ume)?|disc|cd)\s*0*\d{1,2}\b|^s0*\d{1,2}(?:\s*[-–—]\s*s?0*\d{1,2})?$""",
        RegexOption.IGNORE_CASE
    )
    private val TITLE_WITH_RELEASE_YEAR_REGEX = Regex(
        """^.{2,}[\s._\-(\[](?:19\d{2}|20\d{2})[\)\]]?(?:\s|$|[\s._\-](?:1080p|720p|480p|2160p|4k|bluray|web|hdrip|brrip|hevc|x264|x265|dual|hindi|english))""",
        RegexOption.IGNORE_CASE
    )
    private val NON_MEDIA_NAMES = setOf(
        "_h5ai", "subs", "subtitles", "subtitle", "sample", "samples", "extras",
        "featurettes", "trailers", "trailer", "software", "softwares", "games",
        "pc games", "mobile games", "android games", "apps", "apk", "os",
        "operating system", "drivers", "tutorials", "tutorial", "ebooks", "books",
        "comics", "wallpapers", "music", "audio", "mp3", "songs", "iso", "temp", "tmp"
    )
    private val NON_MEDIA_KEYWORDS = Regex(
        """\b(software|softwares|pc\s*games?|mobile\s*games?|android\s*games?|console\s*games?|drivers?|operating\s*system|ebooks?|wallpapers?|tutorials?|courses?|apk|mp3|audio\s*songs?)\b""",
        RegexOption.IGNORE_CASE
    )
    private val BUCKET_CATEGORY_KEYWORDS = Regex(
        """\b(movies?|films?|tv[\s\-]*series|web[\s\-]*series|mini[\s\-]*series|series|k[\s\-]*dramas?|dramas?|anime|cartoons?|natoks?|telefilms?|dubbed|dual\s*audio|collections?|4k|uhd|1080p|720p|hevc|3d|documentar(?:y|ies)|wwe|wrestling|award\s*shows?|tv\s*shows?|animation|animated|hollywood|bollywood|tollywood|kolkata|south\s*indian|foreign\s*language|imdb\s*top|oscar|classics?|upcoming|new\s*releases?)\b""",
        RegexOption.IGNORE_CASE
    )
    private val LANGUAGE_COUNTRY_BUCKET_NAMES = setOf(
        "english", "hindi", "bangla", "bengali", "korean", "japanese", "chinese",
        "tamil", "telugu", "malayalam", "kannada", "punjabi", "marathi", "gujarati",
        "turkish", "iranian", "persian", "spanish", "french", "german", "italian",
        "russian", "thai", "indonesian", "arabic", "pakistani", "bangladeshi",
        "swedish", "danish", "norwegian", "polish", "dutch", "portuguese", "mexican",
        "brazilian", "vietnamese", "filipino", "taiwanese", "hong kong", "foreign",
        "south", "indian", "animation", "animated", "anime", "cartoon", "documentary",
        "documentaries", "action", "horror", "comedy", "sci-fi", "thriller", "romance",
        "drama", "crime", "adventure", "fantasy", "mystery", "biography", "history",
        "war", "sports", "musical", "family", "kids", "stand-up", "others", "all"
    )

    fun isVideoFile(name: String): Boolean {
        val ext = name.substringAfterLast('.', "").lowercase()
        return ext in VIDEO_EXTENSIONS
    }

    fun isSubtitleFile(name: String): Boolean {
        val ext = name.substringAfterLast('.', "").lowercase()
        return ext in SUBTITLE_EXTENSIONS
    }

    fun isNonMediaFolder(name: String): Boolean {
        val clean = name.trim().trimEnd('/').lowercase()
        if (clean.isEmpty() || clean.startsWith(".")) return true
        if (clean in NON_MEDIA_NAMES) return true
        return NON_MEDIA_KEYWORDS.containsMatchIn(clean)
    }

    fun isSeasonFolder(name: String): Boolean {
        val clean = name.trim().trimEnd('/')
        return SEASON_FOLDER_REGEX.containsMatchIn(clean)
    }

    fun isYearBucketFolder(name: String): Boolean {
        return PURE_YEAR_BUCKET_REGEX.matches(name.trim())
    }

    fun isAlphaRangeBucketFolder(name: String): Boolean {
        val trimmed = name.trim()
        if (SINGLE_ALPHA_BUCKET_REGEX.matches(trimmed)) return true
        for (match in ALPHA_RANGE_REGEX.findAll(trimmed)) {
            val start = match.groupValues[1].first().uppercaseChar()
            val end = match.groupValues[2].first().uppercaseChar()
            val isAlphaRange = start in 'A'..'Z' && end in 'A'..'Z' && start < end
            val isDigitRange = start == '0' && end == '9'
            if (isAlphaRange || isDigitRange) return true
        }
        return false
    }

    /**
     * Heuristic to detect organizational bucket folders (years, A-Z ranges, language/sub-library folders)
     * that should be drilled into during catalog indexing instead of treated as single titles.
     */
    fun isCandidateBucketFolder(name: String, depth: Int, categoryHasYearFolders: Boolean): Boolean {
        BloodBridge.isCandidateBucketFolder(name, depth, categoryHasYearFolders)?.let { return it }
        val trimmed = name.trim().trimEnd('/')
        if (trimmed.isEmpty() || depth >= 2) return false
        if (isNonMediaFolder(trimmed) || isSeasonFolder(trimmed)) return false

        if (isYearBucketFolder(trimmed)) return true
        if (isAlphaRangeBucketFolder(trimmed)) return true

        if (depth == 0) {
            if (categoryHasYearFolders && extractYearBucket(trimmed) != null && trimmed.length <= 24) {
                return true
            }
            val lower = trimmed.lowercase()
            if (lower in LANGUAGE_COUNTRY_BUCKET_NAMES) return true
            if (!TITLE_WITH_RELEASE_YEAR_REGEX.containsMatchIn(trimmed) &&
                BUCKET_CATEGORY_KEYWORDS.containsMatchIn(trimmed)
            ) {
                return true
            }
        }
        return false
    }

    fun extractYearBucket(folderName: String): Int? {
        val match = YEAR_FOLDER_REGEX.find(folderName.trim()) ?: return null
        return match.groupValues[1].toIntOrNull()
    }

    fun decodeSegment(segment: String): String {
        val safe = segment.replace("+", "%2B")
        return runCatching { URLDecoder.decode(safe, "UTF-8") }.getOrDefault(segment)
    }

    fun decodePath(rawPath: String): String {
        val safe = rawPath.replace("+", "%2B")
        return runCatching { URLDecoder.decode(safe, "UTF-8") }.getOrDefault(rawPath)
    }

    fun normalizeUrlForComparison(url: String): String {
        val decoded = decodePath(url.trim())
        return decoded.trimEnd('/') + "/"
    }

    fun decodeName(rawHref: String): String {
        val trimmed = rawHref.trimEnd('/').substringAfterLast('/')
        return decodeSegment(trimmed)
    }

    fun normalizeForSearch(text: String): String {
        BloodBridge.normalizeForSearch(text)?.let { return it }
        return text.lowercase()
            .replace(Regex("""[^\p{L}\p{N}]+"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    fun buildSearchText(
        cleanTitle: String,
        rawName: String,
        year: Int?,
        quality: String?,
        categoryTitle: String,
        parentPath: String
    ): String {
        val normTitle = normalizeForSearch(cleanTitle)
        val compactTitle = normTitle.replace(" ", "")
        val normRaw = normalizeForSearch(rawName)
        val compactRaw = normRaw.replace(" ", "")
        val normCategory = normalizeForSearch(categoryTitle)
        val normParent = normalizeForSearch(parentPath)
        return listOfNotNull(
            normTitle,
            compactTitle.takeIf { it != normTitle },
            normRaw.takeIf { it != normTitle },
            compactRaw.takeIf { it != compactTitle && it != normRaw },
            year?.toString(),
            quality?.lowercase(),
            normCategory.takeIf { it.isNotBlank() },
            normParent.takeIf { it.isNotBlank() }
        ).joinToString(" ")
    }

    fun buildParentBreadcrumb(fullUrl: String, fallbackCategory: String): String {
        val path = runCatching { java.net.URI(fullUrl).rawPath }.getOrDefault(fullUrl)
        val segments = path.trim('/').split('/')
            .filter { it.isNotBlank() }
            .map { decodeSegment(it) }
        if (segments.size <= 2) return fallbackCategory
        // Drop root mount (e.g. DHAKA-FLIX-14) and the item itself
        val middle = segments.drop(1).dropLast(1)
        return if (middle.isEmpty()) fallbackCategory else middle.joinToString(" › ")
    }

    fun parse(rawName: String): ParsedTitle {
        BloodBridge.parseTitle(rawName)?.let { return it }
        val withoutExt = rawName.replace(Regex("""\.[a-zA-Z0-9]{2,4}$"""), "")
        val normalized = withoutExt.replace('.', ' ').replace('_', ' ').trim()

        val yearMatch = YEAR_REGEX.findAll(normalized).lastOrNull()
        val year = yearMatch?.groupValues?.get(1)?.toIntOrNull()
        val quality = QUALITY_REGEX.find(normalized)?.value?.uppercase()
        val seMatch = SEASON_EP_REGEX.find(normalized)

        var title = normalized
        if (yearMatch != null && yearMatch.range.first > 1) {
            title = title.substring(0, yearMatch.range.first)
        }
        title = title.replace(JUNK_TAGS, "")
        title = title.replace(Regex("""[\[\(\{].*?[\]\)\}]"""), " ")
        title = title.replace(Regex("""[\(\[\{][^\)\]\}]*$"""), " ")
        title = title.replace(Regex("""[\-–—―−:;,\s]+$"""), "")
        title = title.replace(Regex("""\s+"""), " ").trim()

        if (title.isBlank()) title = normalized

        return ParsedTitle(
            cleanTitle = title,
            year = year,
            quality = quality,
            season = seMatch?.groupValues?.get(1)?.toIntOrNull(),
            episode = seMatch?.groupValues?.get(2)?.toIntOrNull()
        )
    }
}
