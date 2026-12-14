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

    fun isVideoFile(name: String): Boolean {
        val ext = name.substringAfterLast('.', "").lowercase()
        return ext in VIDEO_EXTENSIONS
    }

    fun isSubtitleFile(name: String): Boolean {
        val ext = name.substringAfterLast('.', "").lowercase()
        return ext in SUBTITLE_EXTENSIONS
    }

    fun extractYearBucket(folderName: String): Int? {
        val match = YEAR_FOLDER_REGEX.find(folderName.trim()) ?: return null
        return match.groupValues[1].toIntOrNull()
    }

    fun decodeName(rawHref: String): String {
        val trimmed = rawHref.trimEnd('/').substringAfterLast('/')
        return runCatching { URLDecoder.decode(trimmed, "UTF-8") }.getOrDefault(trimmed)
    }

    fun parse(rawName: String): ParsedTitle {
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
        title = title.replace(Regex("""[\-–—]+$"""), "")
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
