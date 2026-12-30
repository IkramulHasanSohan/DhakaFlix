package com.dhakaflix.app.data

import com.dhakaflix.app.data.local.AppDatabase
import com.dhakaflix.app.data.local.CatalogItemEntity
import com.dhakaflix.app.data.local.MetadataCacheEntity
import com.dhakaflix.app.data.local.WatchHistoryEntity
import com.dhakaflix.app.data.model.CategoryConfig
import com.dhakaflix.app.data.model.FtpServerPreset
import com.dhakaflix.app.data.model.IndexProgress
import com.dhakaflix.app.data.model.MediaItem
import com.dhakaflix.app.data.model.MediaType
import com.dhakaflix.app.data.model.PlayableFile
import com.dhakaflix.app.data.model.RemoteEntry
import com.dhakaflix.app.data.network.H5aiClient
import com.dhakaflix.app.data.network.TmdbClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.Collections
import java.util.concurrent.atomic.AtomicInteger

class MediaRepository(
    private val h5aiClient: H5aiClient,
    private val tmdbClient: TmdbClient,
    private val db: AppDatabase,
    val settings: SettingsStore
) {
    private val indexMutex = Mutex()
    private val crawlSemaphore = Semaphore(6)
    private val tmdbSemaphore = Semaphore(4)
    private val json = Json { ignoreUnknownKeys = true }

    private val _activeFtpServer = MutableStateFlow(
        DhakaFlixCatalog.findFtpPresetById(settings.activeFtpServerId)
    )
    val activeFtpServer: StateFlow<FtpServerPreset> = _activeFtpServer.asStateFlow()

    private val _activeCategories = MutableStateFlow(
        loadCachedCategories(_activeFtpServer.value)
    )
    val activeCategories: StateFlow<List<CategoryConfig>> = _activeCategories.asStateFlow()

    private val _indexProgress = MutableStateFlow(IndexProgress())
    val indexProgress: StateFlow<IndexProgress> = _indexProgress.asStateFlow()

    private fun loadCachedCategories(server: FtpServerPreset): List<CategoryConfig> {
        if (server.isDefaultDhakaFlix) return DhakaFlixCatalog.categories
        val raw = settings.getCachedCategoriesJson(server.id)
        if (raw.isNotBlank()) {
            val decoded = runCatching { json.decodeFromString<List<CategoryConfig>>(raw) }.getOrNull()
            if (!decoded.isNullOrEmpty()) return decoded
        }
        val normRoot = if (server.rootUrl.endsWith("/")) server.rootUrl else "${server.rootUrl}/"
        return listOf(
            CategoryConfig(
                id = "ftp_${server.id}_root",
                title = server.name,
                url = normRoot,
                mediaType = MediaType.OTHER,
                hasYearFolders = true
            )
        )
    }

    /**
     * Fetches the root directory of a chosen ISP FTP server via the h5ai JSON API
     * (with HTML fallback), discovers its suggested media categories, and caches them locally.
     */
    suspend fun discoverCategoriesForServer(server: FtpServerPreset): List<CategoryConfig> =
        withContext(Dispatchers.IO) {
            if (server.isDefaultDhakaFlix) {
                if (_activeFtpServer.value.id == server.id) {
                    _activeCategories.value = DhakaFlixCatalog.categories
                }
                return@withContext DhakaFlixCatalog.categories
            }

            val rootEntries = runCatching { h5aiClient.listDirectory(server.rootUrl) }.getOrDefault(emptyList())
            val directDirs = mutableListOf<RemoteEntry>()
            val mountDirs = mutableListOf<RemoteEntry>()
            for (entry in rootEntries) {
                if (!entry.isDirectory) continue
                if (TitleParser.isNonMediaFolder(entry.name) || TitleParser.isSeasonFolder(entry.name)) continue
                if (DhakaFlixCatalog.isGenericMountFolder(entry.name)) {
                    mountDirs += entry
                } else {
                    directDirs += entry
                }
            }

            val candidateEntries = mutableListOf<RemoteEntry>()
            candidateEntries += directDirs
            if (candidateEntries.size < 3 && mountDirs.isNotEmpty()) {
                for (mount in mountDirs.take(4)) {
                    val kids = runCatching { h5aiClient.listDirectory(mount.fullUrl) }.getOrDefault(emptyList())
                    val validKids = kids.filter {
                        it.isDirectory && !TitleParser.isNonMediaFolder(it.name) && !TitleParser.isSeasonFolder(it.name)
                    }
                    if (validKids.isNotEmpty()) {
                        candidateEntries += validKids
                    } else {
                        candidateEntries += mount
                    }
                }
            } else {
                candidateEntries += mountDirs
            }

            val discovered = DhakaFlixCatalog.buildCategoriesFromEntries(server.id, candidateEntries)
            val result = if (discovered.isNotEmpty()) {
                runCatching {
                    settings.setCachedCategoriesJson(server.id, json.encodeToString(discovered))
                }
                discovered
            } else {
                loadCachedCategories(server)
            }

            if (_activeFtpServer.value.id == server.id) {
                _activeCategories.value = result
            }
            result
        }

    /**
     * Switches the active ISP FTP server after user confirmation:
     * 1. Discovers suggested categories via the server's h5ai JSON API.
     * 2. Persists the chosen server and its categories locally.
     * 3. Clears the previous server's local search catalog.
     * 4. Re-indexes (recatalogs) the new FTP server locally.
     */
    suspend fun switchFtpServer(serverId: String): Pair<FtpServerPreset, Int> = withContext(Dispatchers.IO) {
        val target = DhakaFlixCatalog.findFtpPresetById(serverId)
        val categories = discoverCategoriesForServer(target)

        settings.activeFtpServerId = target.id
        _activeFtpServer.value = target
        _activeCategories.value = categories

        // Clear previous server's local search index before recataloging
        runCatching { db.catalogDao().clearAll() }
        _indexProgress.value = IndexProgress(
            isIndexing = true,
            completedCategories = 0,
            totalCategories = categories.size,
            currentLabel = "Recataloging ${target.name}...",
            indexedCount = 0
        )

        target to categories.size
    }

    fun observeCatalogCount(): Flow<Int> = db.catalogDao().observeCount()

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
     * - For year-bucketed DhakaFlix categories (e.g. (2026), (2025)), drills into
     *   the newest year folders automatically and sorts by modified timestamp.
     * - For alphabet/sub-category bucketed categories (e.g. TV & Web Series with
     *   A-L, M-R, S-Z subfolders), drills into all subfolders in parallel, combines
     *   every title across them, and returns the most recently uploaded/updated items.
     */
    suspend fun loadCategoryPreview(category: CategoryConfig, limit: Int = 18): List<MediaItem> {
        val topEntries = h5aiClient.listDirectory(category.url)
            .filter { entry ->
                if (entry.isDirectory) {
                    !TitleParser.isNonMediaFolder(entry.name) && !TitleParser.isSeasonFolder(entry.name)
                } else {
                    TitleParser.isVideoFile(entry.name)
                }
            }
        if (topEntries.isEmpty()) return emptyList()

        val rawItems: List<RemoteEntry> = if (category.hasYearFolders) {
            val yearFolders = topEntries
                .filter { it.isDirectory && TitleParser.extractYearBucket(it.name) != null }
                .sortedByDescending { TitleParser.extractYearBucket(it.name) ?: 0 }

            if (yearFolders.isNotEmpty()) {
                val collected = mutableListOf<RemoteEntry>()
                for (yearFolder in yearFolders.take(2)) {
                    val children = h5aiClient.listDirectory(yearFolder.fullUrl)
                        .filter { entry ->
                            if (entry.isDirectory) !TitleParser.isNonMediaFolder(entry.name)
                            else TitleParser.isVideoFile(entry.name)
                        }
                    collected += children
                    if (collected.size >= limit) break
                }
                collected
                    .distinctBy { TitleParser.normalizeUrlForComparison(it.fullUrl) }
                    .sortedByDescending { it.modifiedMillis }
                    .take(limit)
            } else {
                collectPreviewFromBucketsOrDirect(topEntries, category, limit)
            }
        } else {
            collectPreviewFromBucketsOrDirect(topEntries, category, limit)
        }

        // Persist preview items into the search catalog so they are immediately searchable
        val now = System.currentTimeMillis()
        val entities = rawItems
            .filter { entry ->
                if (entry.isDirectory) !TitleParser.isNonMediaFolder(entry.name)
                else TitleParser.isVideoFile(entry.name)
            }
            .map { entry ->
                toCatalogEntity(
                    entry = entry,
                    categoryId = category.id,
                    categoryTitle = category.title,
                    mediaType = category.mediaType,
                    parentPath = TitleParser.buildParentBreadcrumb(entry.fullUrl, category.title),
                    indexedAt = now
                )
            }
        if (entities.isNotEmpty()) {
            runCatching { db.catalogDao().upsertAll(entities) }
        }

        return coroutineScope {
            rawItems.map { entry ->
                async {
                    toMediaItem(
                        entry = entry,
                        categoryId = category.id,
                        categoryTitle = category.title,
                        mediaType = category.mediaType
                    )
                }
            }.awaitAll()
        }
    }

    private suspend fun collectPreviewFromBucketsOrDirect(
        topEntries: List<RemoteEntry>,
        category: CategoryConfig,
        limit: Int
    ): List<RemoteEntry> {
        val bucketFolders = mutableListOf<RemoteEntry>()
        val directEntries = mutableListOf<RemoteEntry>()

        for (entry in topEntries) {
            if (entry.isDirectory &&
                TitleParser.isCandidateBucketFolder(entry.name, depth = 0, categoryHasYearFolders = category.hasYearFolders)
            ) {
                bucketFolders += entry
            } else {
                directEntries += entry
            }
        }

        if (bucketFolders.isEmpty()) {
            return directEntries
                .distinctBy { TitleParser.normalizeUrlForComparison(it.fullUrl) }
                .sortedByDescending { it.modifiedMillis }
                .take(limit)
        }

        val expandedFromBuckets = coroutineScope {
            bucketFolders.map { bucket ->
                async { expandPreviewBucket(bucket, category, depth = 1) }
            }.awaitAll().flatten()
        }

        val combined = directEntries + expandedFromBuckets
        return combined
            .distinctBy { TitleParser.normalizeUrlForComparison(it.fullUrl) }
            .sortedByDescending { it.modifiedMillis }
            .take(limit)
    }

    private suspend fun expandPreviewBucket(
        bucket: RemoteEntry,
        category: CategoryConfig,
        depth: Int
    ): List<RemoteEntry> {
        val children = crawlSemaphore.withPermit {
            runCatching { h5aiClient.listDirectory(bucket.fullUrl) }.getOrDefault(emptyList())
        }
        if (children.isEmpty()) return emptyList()

        val childVideos = children.count { !it.isDirectory && TitleParser.isVideoFile(it.name) }
        val childDirs = children.filter { it.isDirectory && !TitleParser.isNonMediaFolder(it.name) }
        val seasonDirs = childDirs.count { TitleParser.isSeasonFolder(it.name) }
        val isSingleTitle =
            (childVideos > 0 && childDirs.isEmpty()) ||
                (seasonDirs > 0 && seasonDirs * 2 >= childDirs.size)

        if (isSingleTitle) {
            return listOf(bucket)
        }

        val validChildren = children.filter { entry ->
            if (entry.isDirectory) {
                !TitleParser.isNonMediaFolder(entry.name) && !TitleParser.isSeasonFolder(entry.name)
            } else {
                TitleParser.isVideoFile(entry.name)
            }
        }

        if (depth >= MAX_CRAWL_DEPTH) {
            return validChildren
        }

        val nestedBuckets = mutableListOf<RemoteEntry>()
        val directItems = mutableListOf<RemoteEntry>()
        for (child in validChildren) {
            if (child.isDirectory &&
                TitleParser.isCandidateBucketFolder(child.name, depth = depth, categoryHasYearFolders = category.hasYearFolders)
            ) {
                nestedBuckets += child
            } else {
                directItems += child
            }
        }

        if (nestedBuckets.isEmpty()) {
            return directItems
        }

        val expandedNested = coroutineScope {
            nestedBuckets.map { nested ->
                async { expandPreviewBucket(nested, category, depth = depth + 1) }
            }.awaitAll().flatten()
        }
        return directItems + expandedNested
    }

    suspend fun listDirectory(url: String): List<RemoteEntry> =
        h5aiClient.listDirectory(url)

    /**
     * Opportunistically indexes media entries discovered while using the Browse tab.
     */
    suspend fun indexBrowsedFolder(
        parentUrl: String,
        parentTitle: String,
        entries: List<RemoteEntry>
    ) = withContext(Dispatchers.IO) {
        if (entries.isEmpty()) return@withContext
        val matchedCat = DhakaFlixCatalog.findCategoryByUrlIn(_activeCategories.value, parentUrl)
        val catId = matchedCat?.id ?: "browse"
        val catTitle = matchedCat?.title ?: parentTitle
        val mediaType = matchedCat?.mediaType ?: DhakaFlixCatalog.inferMediaType(parentTitle)
        val now = System.currentTimeMillis()

        val entities = entries.mapNotNull { entry ->
            if (entry.isDirectory) {
                if (TitleParser.isNonMediaFolder(entry.name) ||
                    TitleParser.isSeasonFolder(entry.name) ||
                    TitleParser.isYearBucketFolder(entry.name) ||
                    TitleParser.isAlphaRangeBucketFolder(entry.name)
                ) {
                    return@mapNotNull null
                }
            } else if (!TitleParser.isVideoFile(entry.name)) {
                return@mapNotNull null
            }

            toCatalogEntity(
                entry = entry,
                categoryId = catId,
                categoryTitle = catTitle,
                mediaType = mediaType,
                parentPath = TitleParser.buildParentBreadcrumb(entry.fullUrl, catTitle),
                indexedAt = now
            )
        }

        if (entities.isNotEmpty()) {
            runCatching { db.catalogDao().upsertAll(entities) }
        }
    }

    /**
     * Crawls all libraries of the active FTP server across year, A-Z, and sub-category folders,
     * saving every discovered title to Room.
     */
    suspend fun ensureCatalogIndexed(force: Boolean = false) = withContext(Dispatchers.IO) {
        if (force) {
            indexMutex.lock()
        } else if (!indexMutex.tryLock()) {
            return@withContext
        }
        try {
            val server = _activeFtpServer.value
            val categories = _activeCategories.value
            val roots = if (server.isDefaultDhakaFlix) {
                DhakaFlixCatalog.storageRoots
            } else {
                listOf(server.rootUrl)
            }

            val existingCount = db.catalogDao().count()
            val lastIndexed = db.catalogDao().lastIndexedAt() ?: 0L
            val now = System.currentTimeMillis()
            val cacheAgeMs = now - lastIndexed

            if (!force && existingCount > 0 && cacheAgeMs < INDEX_TTL_MS) {
                _indexProgress.value = IndexProgress(
                    isIndexing = false,
                    completedCategories = categories.size,
                    totalCategories = categories.size,
                    indexedCount = existingCount,
                    lastIndexedAt = lastIndexed
                )
                return@withContext
            }

            val crawlStart = System.currentTimeMillis()
            val visited = Collections.synchronizedSet(mutableSetOf<String>())
            val completedCount = AtomicInteger(0)
            val discoveredCount = AtomicInteger(0)
            val totalKnown = categories.size + roots.size

            _indexProgress.value = IndexProgress(
                isIndexing = true,
                completedCategories = 0,
                totalCategories = totalKnown,
                currentLabel = "Scanning ${server.name} libraries...",
                indexedCount = existingCount,
                lastIndexedAt = lastIndexed
            )

            // Phase 1: Crawl all mapped/discovered categories deeply across year/alphabet/sub-category buckets
            coroutineScope {
                categories.map { category ->
                    async {
                        runCatching {
                            crawlDirectory(
                                dirUrl = category.url,
                                categoryId = category.id,
                                categoryTitle = category.title,
                                mediaType = category.mediaType,
                                hasYearFolders = category.hasYearFolders,
                                breadcrumb = category.title,
                                depth = 0,
                                visited = visited,
                                crawlTimestamp = crawlStart,
                                discoveredCounter = discoveredCount
                            )
                        }
                        val done = completedCount.incrementAndGet()
                        val liveTotal = db.catalogDao().count()
                        _indexProgress.value = _indexProgress.value.copy(
                            completedCategories = done,
                            currentLabel = category.title,
                            indexedCount = liveTotal
                        )
                    }
                }.awaitAll()
            }

            // Phase 2: Discover any extra top-level media libraries on the active server's storage roots
            coroutineScope {
                roots.map { rootUrl ->
                    async {
                        runCatching {
                            val rootEntries = crawlSemaphore.withPermit {
                                h5aiClient.listDirectory(rootUrl)
                            }
                            rootEntries
                                .filter { it.isDirectory && !TitleParser.isNonMediaFolder(it.name) }
                                .map { extraDir ->
                                    async {
                                        val normUrl = TitleParser.normalizeUrlForComparison(extraDir.fullUrl)
                                        if (visited.contains(normUrl)) return@async
                                        val inferredType = DhakaFlixCatalog.inferMediaType(extraDir.name)
                                        val extraId = "extra_" + TitleParser.normalizeForSearch(extraDir.name)
                                            .replace(" ", "_")
                                            .take(24)
                                        crawlDirectory(
                                            dirUrl = extraDir.fullUrl,
                                            categoryId = extraId,
                                            categoryTitle = extraDir.name,
                                            mediaType = inferredType,
                                            hasYearFolders = inferredType == MediaType.MOVIE,
                                            breadcrumb = extraDir.name,
                                            depth = 0,
                                            visited = visited,
                                            crawlTimestamp = crawlStart,
                                            discoveredCounter = discoveredCount
                                        )
                                    }
                                }.awaitAll()
                        }
                        val done = completedCount.incrementAndGet()
                        val liveTotal = db.catalogDao().count()
                        _indexProgress.value = _indexProgress.value.copy(
                            completedCategories = done,
                            currentLabel = TitleParser.decodeName(rootUrl).ifBlank { server.name },
                            indexedCount = liveTotal
                        )
                    }
                }.awaitAll()
            }

            val finalDiscovered = discoveredCount.get()
            if (finalDiscovered > 0) {
                db.catalogDao().deleteStaleBefore(crawlStart)
            }

            val finalCount = db.catalogDao().count()
            val finalLastIndexed = db.catalogDao().lastIndexedAt() ?: lastIndexed
            val errorMsg = if (finalDiscovered == 0 && finalCount == 0) {
                "Could not reach ${server.name} (${server.rootUrl}). Verify your ISP supports this FTP server and tap Re-index."
            } else if (finalDiscovered == 0) {
                "Server unreachable — showing cached catalog ($finalCount titles)."
            } else {
                null
            }

            _indexProgress.value = IndexProgress(
                isIndexing = false,
                completedCategories = totalKnown,
                totalCategories = totalKnown,
                currentLabel = "",
                indexedCount = finalCount,
                lastIndexedAt = finalLastIndexed,
                error = errorMsg
            )
        } finally {
            indexMutex.unlock()
        }
    }

    private suspend fun crawlDirectory(
        dirUrl: String,
        categoryId: String,
        categoryTitle: String,
        mediaType: MediaType,
        hasYearFolders: Boolean,
        breadcrumb: String,
        depth: Int,
        visited: MutableSet<String>,
        crawlTimestamp: Long,
        discoveredCounter: AtomicInteger
    ) {
        val normUrl = TitleParser.normalizeUrlForComparison(dirUrl)
        if (!visited.add(normUrl)) return

        val entries = crawlSemaphore.withPermit {
            runCatching { h5aiClient.listDirectory(dirUrl) }.getOrDefault(emptyList())
        }
        if (entries.isEmpty()) return

        processDirectoryEntries(
            entries = entries,
            categoryId = categoryId,
            categoryTitle = categoryTitle,
            mediaType = mediaType,
            hasYearFolders = hasYearFolders,
            breadcrumb = breadcrumb,
            depth = depth,
            visited = visited,
            crawlTimestamp = crawlTimestamp,
            discoveredCounter = discoveredCounter
        )
    }

    private suspend fun processDirectoryEntries(
        entries: List<RemoteEntry>,
        categoryId: String,
        categoryTitle: String,
        mediaType: MediaType,
        hasYearFolders: Boolean,
        breadcrumb: String,
        depth: Int,
        visited: MutableSet<String>,
        crawlTimestamp: Long,
        discoveredCounter: AtomicInteger
    ) {
        val validDirs = entries.filter {
            it.isDirectory && !TitleParser.isNonMediaFolder(it.name) && !TitleParser.isSeasonFolder(it.name)
        }
        val videoFiles = entries.filter { !it.isDirectory && TitleParser.isVideoFile(it.name) }

        val candidateBuckets = mutableListOf<RemoteEntry>()
        val directMediaDirs = mutableListOf<RemoteEntry>()

        for (dir in validDirs) {
            if (TitleParser.isCandidateBucketFolder(dir.name, depth, hasYearFolders)) {
                candidateBuckets += dir
            } else {
                directMediaDirs += dir
            }
        }

        val directBatch = ArrayList<CatalogItemEntity>(directMediaDirs.size + videoFiles.size)
        for (dir in directMediaDirs) {
            directBatch += toCatalogEntity(
                entry = dir,
                categoryId = categoryId,
                categoryTitle = categoryTitle,
                mediaType = mediaType,
                parentPath = breadcrumb,
                indexedAt = crawlTimestamp
            )
        }
        for (video in videoFiles) {
            directBatch += toCatalogEntity(
                entry = video,
                categoryId = categoryId,
                categoryTitle = categoryTitle,
                mediaType = mediaType,
                parentPath = breadcrumb,
                indexedAt = crawlTimestamp
            )
        }
        if (directBatch.isNotEmpty()) {
            db.catalogDao().upsertAll(directBatch)
            discoveredCounter.addAndGet(directBatch.size)
        }

        if (candidateBuckets.isEmpty() || depth >= MAX_CRAWL_DEPTH) return

        coroutineScope {
            candidateBuckets.map { bucket ->
                async {
                    val bucketNorm = TitleParser.normalizeUrlForComparison(bucket.fullUrl)
                    if (!visited.add(bucketNorm)) return@async

                    val children = crawlSemaphore.withPermit {
                        runCatching { h5aiClient.listDirectory(bucket.fullUrl) }.getOrDefault(emptyList())
                    }
                    if (children.isEmpty()) return@async

                    // Confirm whether this folder is actually a grouping bucket or a single media title
                    // (e.g. a show folder containing Season 01/02 or a movie folder containing .mkv files).
                    val childVideos = children.count { !it.isDirectory && TitleParser.isVideoFile(it.name) }
                    val childDirs = children.filter { it.isDirectory && !TitleParser.isNonMediaFolder(it.name) }
                    val seasonDirs = childDirs.count { TitleParser.isSeasonFolder(it.name) }
                    val isLikelySingleTitle =
                        (childVideos > 0 && childDirs.isEmpty()) ||
                            (seasonDirs > 0 && seasonDirs * 2 >= childDirs.size)

                    if (isLikelySingleTitle) {
                        // Treat the folder itself as a media item instead of drilling past it
                        val entity = toCatalogEntity(
                            entry = bucket,
                            categoryId = categoryId,
                            categoryTitle = categoryTitle,
                            mediaType = mediaType,
                            parentPath = breadcrumb,
                            indexedAt = crawlTimestamp
                        )
                        db.catalogDao().upsertAll(listOf(entity))
                        discoveredCounter.incrementAndGet()
                    } else {
                        processDirectoryEntries(
                            entries = children,
                            categoryId = categoryId,
                            categoryTitle = categoryTitle,
                            mediaType = mediaType,
                            hasYearFolders = hasYearFolders,
                            breadcrumb = "$breadcrumb › ${bucket.name}",
                            depth = depth + 1,
                            visited = visited,
                            crawlTimestamp = crawlTimestamp,
                            discoveredCounter = discoveredCounter
                        )
                    }
                }
            }.awaitAll()
        }
    }

    /**
     * Searches the local Room catalog index with multi-token matching and relevance ranking.
     */
    suspend fun searchCatalogLocal(
        query: String,
        categoryId: String? = null,
        limit: Int = 80
    ): List<MediaItem> = withContext(Dispatchers.IO) {
        val normQuery = TitleParser.normalizeForSearch(query)
        if (normQuery.isBlank()) {
            val recent = db.catalogDao().getRecent(categoryId, limit = 40)
            return@withContext hydrateWithCachedMetadata(recent.map { it.toMediaItem() })
        }

        val tokens = normQuery.split(" ").filter { it.isNotBlank() }
        if (tokens.isEmpty()) return@withContext emptyList()
        val compactQuery = normQuery.replace(" ", "")
        val primaryToken = tokens.maxByOrNull { it.length } ?: tokens.first()

        val candidates = db.catalogDao().searchCandidates(
            token = primaryToken,
            categoryId = categoryId,
            limit = 800
        )

        val scored = candidates.mapNotNull { entity ->
            val score = scoreMatch(
                cleanTitle = entity.cleanTitle,
                rawName = entity.rawName,
                searchText = entity.searchText,
                isDirectory = entity.isDirectory,
                normQuery = normQuery,
                compactQuery = compactQuery,
                tokens = tokens
            )
            if (score > 0) ScoredItem(entity.toMediaItem(), score) else null
        }

        val ranked = scored
            .sortedWith(
                compareByDescending<ScoredItem> { it.score }
                    .thenByDescending { it.item.year ?: 0 }
                    .thenByDescending { it.item.modifiedMillis }
            )
            .take(limit)
            .map { it.item }

        hydrateWithCachedMetadata(ranked)
    }

    /**
     * Queries h5ai's server-side search API across DhakaFlix storage roots in parallel,
     * caches any newly discovered hits into Room, and returns them ranked.
     */
    suspend fun searchServerLive(
        query: String,
        categoryId: String? = null,
        limit: Int = 50
    ): List<MediaItem> = withContext(Dispatchers.IO) {
        val normQuery = TitleParser.normalizeForSearch(query)
        if (normQuery.length < 3) return@withContext emptyList()

        val server = _activeFtpServer.value
        val categories = _activeCategories.value
        val selectedCategory = categoryId?.let { DhakaFlixCatalog.findCategoryByIdIn(categories, it) }
        val targetRoots = if (selectedCategory != null) {
            listOf(selectedCategory.url)
        } else if (server.isDefaultDhakaFlix) {
            DhakaFlixCatalog.storageRoots
        } else {
            listOf(server.rootUrl)
        }

        val rawHits = coroutineScope {
            targetRoots.map { root ->
                async { h5aiClient.searchServer(root, query.trim()) }
            }.awaitAll().flatten()
        }
        if (rawHits.isEmpty()) return@withContext emptyList()

        val now = System.currentTimeMillis()
        val deduped = linkedMapOf<String, CatalogItemEntity>()
        for (entry in rawHits) {
            val normUrl = TitleParser.normalizeUrlForComparison(entry.fullUrl)
            if (deduped.containsKey(normUrl)) continue

            val matchedCat = selectedCategory ?: DhakaFlixCatalog.findCategoryByUrlIn(categories, entry.fullUrl)
            if (categoryId != null && matchedCat?.id != categoryId) continue

            val catId = matchedCat?.id ?: "server"
            val catTitle = matchedCat?.title ?: TitleParser.buildParentBreadcrumb(entry.fullUrl, server.name)
            val mediaType = matchedCat?.mediaType ?: DhakaFlixCatalog.inferMediaType(catTitle)
            val parentPath = TitleParser.buildParentBreadcrumb(entry.fullUrl, catTitle)

            deduped[normUrl] = toCatalogEntity(
                entry = entry,
                categoryId = catId,
                categoryTitle = catTitle,
                mediaType = mediaType,
                parentPath = parentPath,
                indexedAt = now
            )
        }

        if (deduped.isEmpty()) return@withContext emptyList()

        // Cache live hits so future searches are instant
        runCatching { db.catalogDao().upsertAll(deduped.values.toList()) }

        val tokens = normQuery.split(" ").filter { it.isNotBlank() }
        val compactQuery = normQuery.replace(" ", "")
        val ranked = deduped.values
            .map { entity ->
                val score = scoreMatch(
                    cleanTitle = entity.cleanTitle,
                    rawName = entity.rawName,
                    searchText = entity.searchText,
                    isDirectory = entity.isDirectory,
                    normQuery = normQuery,
                    compactQuery = compactQuery,
                    tokens = tokens
                ).coerceAtLeast(50)
                ScoredItem(entity.toMediaItem(), score)
            }
            .sortedWith(
                compareByDescending<ScoredItem> { it.score }
                    .thenByDescending { it.item.year ?: 0 }
                    .thenByDescending { it.item.modifiedMillis }
            )
            .take(limit)
            .map { it.item }

        hydrateWithCachedMetadata(ranked)
    }

    /**
     * Ranks and merges local + live search results, deduplicating by normalized URL.
     */
    fun mergeAndRankResults(
        query: String,
        localResults: List<MediaItem>,
        liveResults: List<MediaItem>,
        limit: Int = 100
    ): List<MediaItem> {
        if (liveResults.isEmpty()) return localResults
        val seen = linkedMapOf<String, MediaItem>()
        for (item in localResults) {
            seen[TitleParser.normalizeUrlForComparison(item.url)] = item
        }
        for (item in liveResults) {
            val key = TitleParser.normalizeUrlForComparison(item.url)
            if (!seen.containsKey(key)) {
                seen[key] = item
            }
        }
        val normQuery = TitleParser.normalizeForSearch(query)
        val tokens = normQuery.split(" ").filter { it.isNotBlank() }
        val compactQuery = normQuery.replace(" ", "")
        if (tokens.isEmpty()) return seen.values.take(limit)

        return seen.values
            .map { item ->
                val searchText = TitleParser.buildSearchText(
                    cleanTitle = item.title,
                    rawName = item.rawName,
                    year = item.year,
                    quality = item.quality,
                    categoryTitle = item.categoryTitle,
                    parentPath = item.parentPath
                )
                val score = scoreMatch(
                    cleanTitle = item.title,
                    rawName = item.rawName,
                    searchText = searchText,
                    isDirectory = item.isDirectory,
                    normQuery = normQuery,
                    compactQuery = compactQuery,
                    tokens = tokens
                )
                ScoredItem(item, score)
            }
            .sortedWith(
                compareByDescending<ScoredItem> { it.score }
                    .thenByDescending { it.item.year ?: 0 }
                    .thenByDescending { it.item.modifiedMillis }
            )
            .take(limit)
            .map { it.item }
    }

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

        // If no direct video files, check nested subdirectories (supports multi-season TV series folders)
        val subDirs = entries
            .filter { it.isDirectory && !TitleParser.isNonMediaFolder(it.name) }
            .sortedBy { it.name }
        if (subDirs.isEmpty()) return emptyList()

        val dirsToInspect = if (subDirs.any { TitleParser.isSeasonFolder(it.name) }) {
            subDirs.take(12)
        } else {
            subDirs.take(3)
        }

        return coroutineScope {
            dirsToInspect.map { subDir ->
                async {
                    val subEntries = crawlSemaphore.withPermit {
                        runCatching { h5aiClient.listDirectory(subDir.fullUrl) }.getOrDefault(emptyList())
                    }
                    val subSubs = subEntries
                        .filter { !it.isDirectory && TitleParser.isSubtitleFile(it.name) }
                        .map { it.fullUrl }
                    val directVideos = subEntries
                        .filter { !it.isDirectory && TitleParser.isVideoFile(it.name) }
                        .sortedBy { it.name }
                    if (directVideos.isNotEmpty()) {
                        directVideos.map { v ->
                            PlayableFile(
                                name = "${subDir.name} / ${v.name}",
                                url = v.fullUrl,
                                sizeBytes = v.sizeBytes,
                                subtitleUrls = subSubs
                            )
                        }
                    } else {
                        // Support an extra nested subfolder (e.g., Season 01 / 1080p / S01E01.mkv)
                        val nestedDir = subEntries.firstOrNull {
                            it.isDirectory && !TitleParser.isNonMediaFolder(it.name)
                        } ?: return@async emptyList()
                        val nestedEntries = crawlSemaphore.withPermit {
                            runCatching { h5aiClient.listDirectory(nestedDir.fullUrl) }.getOrDefault(emptyList())
                        }
                        val nestedSubs = nestedEntries
                            .filter { !it.isDirectory && TitleParser.isSubtitleFile(it.name) }
                            .map { it.fullUrl }
                        nestedEntries
                            .filter { !it.isDirectory && TitleParser.isVideoFile(it.name) }
                            .sortedBy { it.name }
                            .map { v ->
                                PlayableFile(
                                    name = "${subDir.name} / ${nestedDir.name} / ${v.name}",
                                    url = v.fullUrl,
                                    sizeBytes = v.sizeBytes,
                                    subtitleUrls = nestedSubs.ifEmpty { subSubs }
                                )
                            }
                    }
                }
            }.awaitAll().flatten()
        }
    }

    suspend fun enrichWithTmdb(item: MediaItem): MediaItem {
        val cacheKey = metadataCacheKey(item)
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

        val tmdb = tmdbSemaphore.withPermit {
            tmdbClient.searchMetadata(apiKey, item.title, item.year, item.mediaType)
        } ?: return item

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

    private suspend fun hydrateWithCachedMetadata(items: List<MediaItem>): List<MediaItem> {
        if (items.isEmpty()) return items
        val keys = items.map { metadataCacheKey(it) }.distinct()
        val cachedByKey = keys.chunked(400)
            .flatMap { chunk -> db.metadataCacheDao().getByKeys(chunk) }
            .associateBy { it.cacheKey }

        return items.map { item ->
            val cached = cachedByKey[metadataCacheKey(item)]
            if (cached != null) {
                item.copy(
                    posterUrl = cached.posterUrl,
                    backdropUrl = cached.backdropUrl,
                    overview = cached.overview,
                    rating = cached.rating
                )
            } else {
                item
            }
        }
    }

    private fun metadataCacheKey(item: MediaItem): String =
        "${item.mediaType.name}:${item.title.lowercase()}:${item.year ?: 0}"

    private fun scoreMatch(
        cleanTitle: String,
        rawName: String,
        searchText: String,
        isDirectory: Boolean,
        normQuery: String,
        compactQuery: String,
        tokens: List<String>
    ): Int {
        val allTokensMatch = tokens.all { token -> searchText.contains(token) } ||
            (compactQuery.length >= 3 && searchText.contains(compactQuery))
        if (!allTokensMatch) return 0

        val normTitle = TitleParser.normalizeForSearch(cleanTitle)
        val compactTitle = normTitle.replace(" ", "")
        val normRaw = TitleParser.normalizeForSearch(rawName)

        var score = when {
            normTitle == normQuery || compactTitle == compactQuery -> 1000
            normTitle.startsWith(normQuery) || compactTitle.startsWith(compactQuery) -> 700
            containsWholePhrase(normTitle, normQuery) -> 520
            tokens.all { normTitle.contains(it) } -> 380
            compactTitle.contains(compactQuery) -> 280
            normRaw.contains(normQuery) -> 180
            else -> 100
        }
        if (isDirectory) score += 15
        return score
    }

    private fun containsWholePhrase(haystack: String, needle: String): Boolean {
        if (needle.isBlank()) return false
        val paddedHaystack = " $haystack "
        return paddedHaystack.contains(" $needle ")
    }

    private fun toCatalogEntity(
        entry: RemoteEntry,
        categoryId: String,
        categoryTitle: String,
        mediaType: MediaType,
        parentPath: String,
        indexedAt: Long
    ): CatalogItemEntity {
        val parsed = TitleParser.parse(entry.name)
        val searchText = TitleParser.buildSearchText(
            cleanTitle = parsed.cleanTitle,
            rawName = entry.name,
            year = parsed.year,
            quality = parsed.quality,
            categoryTitle = categoryTitle,
            parentPath = parentPath
        )
        return CatalogItemEntity(
            url = entry.fullUrl,
            rawName = entry.name,
            cleanTitle = parsed.cleanTitle,
            searchText = searchText,
            year = parsed.year,
            quality = parsed.quality,
            categoryId = categoryId,
            categoryTitle = categoryTitle,
            mediaType = mediaType.name,
            parentPath = parentPath,
            isDirectory = entry.isDirectory,
            modifiedMillis = entry.modifiedMillis,
            indexedAt = indexedAt
        )
    }

    private fun CatalogItemEntity.toMediaItem(): MediaItem {
        val parsedType = runCatching { MediaType.valueOf(mediaType) }.getOrDefault(MediaType.OTHER)
        return MediaItem(
            id = url,
            rawName = rawName,
            title = cleanTitle,
            year = year,
            quality = quality,
            categoryId = categoryId,
            mediaType = parsedType,
            url = url,
            isDirectory = isDirectory,
            modifiedMillis = modifiedMillis,
            categoryTitle = categoryTitle,
            parentPath = parentPath
        )
    }

    private suspend fun toMediaItem(
        entry: RemoteEntry,
        categoryId: String,
        categoryTitle: String,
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
            modifiedMillis = entry.modifiedMillis,
            categoryTitle = categoryTitle,
            parentPath = TitleParser.buildParentBreadcrumb(entry.fullUrl, categoryTitle)
        )
        return enrichWithTmdb(base)
    }

    private data class ScoredItem(
        val item: MediaItem,
        val score: Int
    )

    companion object {
        private const val MAX_CRAWL_DEPTH = 2
        private const val INDEX_TTL_MS = 12L * 60L * 60L * 1000L // 12 hours
    }
}
