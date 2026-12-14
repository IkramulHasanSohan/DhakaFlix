package com.dhakaflix.app.data

import com.dhakaflix.app.data.local.AppDatabase
import com.dhakaflix.app.data.local.MetadataCacheEntity
import com.dhakaflix.app.data.local.WatchHistoryEntity
import com.dhakaflix.app.data.model.CategoryConfig
import com.dhakaflix.app.data.model.MediaItem
import com.dhakaflix.app.data.model.MediaType
import com.dhakaflix.app.data.model.PlayableFile
import com.dhakaflix.app.data.model.RemoteEntry
import com.dhakaflix.app.data.network.H5aiClient
import com.dhakaflix.app.data.network.TmdbClient
import kotlinx.coroutines.flow.Flow

class MediaRepository(
    private val h5aiClient: H5aiClient,
    private val tmdbClient: TmdbClient,
    private val db: AppDatabase,
    val settings: SettingsStore
) {
    fun observeContinueWatching(): Flow<List<WatchHistoryEntity>> =
        db.watchHistoryDao().observeRecent()

    suspend fun saveWatchProgress(
        streamUrl: String,
        title: String,
        subtitleUrl: String?,
        posterUrl: String?,
        positionMs: Long,
        durationMs: Long
    ) {
        db.watchHistoryDao().upsert(
            WatchHistoryEntity(
                streamUrl = streamUrl,
                title = title,
                subtitleUrl = subtitleUrl,
                posterUrl = posterUrl,
                positionMs = positionMs,
                durationMs = durationMs,
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun getSavedPosition(streamUrl: String): Long =
        db.watchHistoryDao().getByUrl(streamUrl)?.positionMs ?: 0L

    /**
     * Loads the newest items for a category row on the Home screen.
     * For year-bucketed DhakaFlix categories (e.g. (2026), (2025)), drills into
     * the newest year folders automatically and sorts by modified timestamp.
     */
    suspend fun loadCategoryPreview(category: CategoryConfig, limit: Int = 18): List<MediaItem> {
        val topEntries = h5aiClient.listDirectory(category.url)
        if (topEntries.isEmpty()) return emptyList()

        val rawItems: List<RemoteEntry> = if (category.hasYearFolders) {
            val yearFolders = topEntries
                .filter { it.isDirectory && TitleParser.extractYearBucket(it.name) != null }
                .sortedByDescending { TitleParser.extractYearBucket(it.name) ?: 0 }

            if (yearFolders.isNotEmpty()) {
                val collected = mutableListOf<RemoteEntry>()
                for (yearFolder in yearFolders.take(2)) {
                    val children = h5aiClient.listDirectory(yearFolder.fullUrl)
                        .sortedByDescending { it.modifiedMillis }
                    collected += children
                    if (collected.size >= limit) break
                }
                collected.take(limit)
            } else {
                topEntries.sortedByDescending { it.modifiedMillis }.take(limit)
            }
        } else {
            topEntries.sortedByDescending { it.modifiedMillis }.take(limit)
        }

        return rawItems.map { entry -> toMediaItem(entry, category.id, category.mediaType) }
    }

    suspend fun listDirectory(url: String): List<RemoteEntry> =
        h5aiClient.listDirectory(url)

    /**
     * Resolves playable video files and matching .srt/.vtt subtitles inside a folder
     * (handles both direct movie folders and nested Season folders).
     */
    suspend fun resolvePlayableFiles(url: String, isDirectory: Boolean): List<PlayableFile> {
        if (!isDirectory) {
            return listOf(PlayableFile(name = TitleParser.decodeName(url), url = url, sizeBytes = 0L))
        }
        val entries = h5aiClient.listDirectory(url)
        val subtitles = entries.filter { !it.isDirectory && TitleParser.isSubtitleFile(it.name) }
            .map { it.fullUrl }
        val videos = entries.filter { !it.isDirectory && TitleParser.isVideoFile(it.name) }
            .sortedBy { it.name }

        if (videos.isNotEmpty()) {
            return videos.map { v ->
                PlayableFile(
                    name = v.name,
                    url = v.fullUrl,
                    sizeBytes = v.sizeBytes,
                    subtitleUrls = subtitles
                )
            }
        }

        // If no direct video files, check one level deeper (e.g., Season 01 / Movie subfolder)
        val firstSubDir = entries.firstOrNull { it.isDirectory } ?: return emptyList()
        val subEntries = h5aiClient.listDirectory(firstSubDir.fullUrl)
        val subSubs = subEntries.filter { !it.isDirectory && TitleParser.isSubtitleFile(it.name) }
            .map { it.fullUrl }
        return subEntries.filter { !it.isDirectory && TitleParser.isVideoFile(it.name) }
            .sortedBy { it.name }
            .map { v ->
                PlayableFile(
                    name = "${firstSubDir.name} / ${v.name}",
                    url = v.fullUrl,
                    sizeBytes = v.sizeBytes,
                    subtitleUrls = subSubs
                )
            }
    }

    suspend fun enrichWithTmdb(item: MediaItem): MediaItem {
        val cacheKey = "${item.mediaType.name}:${item.title.lowercase()}:${item.year ?: 0}"
        val cached = db.metadataCacheDao().get(cacheKey)
        if (cached != null) {
            return item.copy(
                posterUrl = cached.posterUrl,
                backdropUrl = cached.backdropUrl,
                overview = cached.overview,
                rating = cached.rating
            )
        }

        val apiKey = settings.tmdbApiKey
        if (apiKey.isBlank()) return item

        val tmdb = tmdbClient.searchMetadata(apiKey, item.title, item.year, item.mediaType)
            ?: return item

        val entity = MetadataCacheEntity(
            cacheKey = cacheKey,
            posterUrl = TmdbClient.posterUrl(tmdb.poster_path),
            backdropUrl = TmdbClient.backdropUrl(tmdb.backdrop_path),
            overview = tmdb.overview,
            rating = tmdb.vote_average
        )
        db.metadataCacheDao().put(entity)

        return item.copy(
            posterUrl = entity.posterUrl,
            backdropUrl = entity.backdropUrl,
            overview = entity.overview,
            rating = entity.rating
        )
    }

    private suspend fun toMediaItem(
        entry: RemoteEntry,
        categoryId: String,
        mediaType: MediaType
    ): MediaItem {
        val parsed = TitleParser.parse(entry.name)
        val base = MediaItem(
            id = entry.fullUrl,
            rawName = entry.name,
            title = parsed.cleanTitle,
            year = parsed.year,
            quality = parsed.quality,
            categoryId = categoryId,
            mediaType = mediaType,
            url = entry.fullUrl,
            isDirectory = entry.isDirectory,
            modifiedMillis = entry.modifiedMillis
        )
        return enrichWithTmdb(base)
    }
}
