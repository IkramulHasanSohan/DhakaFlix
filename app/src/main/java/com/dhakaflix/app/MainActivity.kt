package com.dhakaflix.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.dhakaflix.app.data.DhakaFlixCatalog
import com.dhakaflix.app.data.MediaRepository
import com.dhakaflix.app.data.TitleParser
import com.dhakaflix.app.data.model.MediaItem
import com.dhakaflix.app.data.model.MediaType
import com.dhakaflix.app.data.model.PlayableFile
import com.dhakaflix.app.data.model.RemoteEntry
import com.dhakaflix.app.data.update.AppUpdater
import com.dhakaflix.app.data.update.UpdateUiState
import com.dhakaflix.app.ui.HomeViewModel
import com.dhakaflix.app.ui.SearchViewModel
import com.dhakaflix.app.ui.player.PlayerActivity
import com.dhakaflix.app.ui.theme.*
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as DhakaFlixApp
        setContent {
            DhakaFlixTheme {
                DhakaFlixRoot(
                    repository = app.repository,
                    appUpdater = app.appUpdater
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        (application as DhakaFlixApp).appUpdater.triggerAutoCheckIfNeeded()
    }
}

private enum class Tab { HOME, BROWSE, SEARCH, SETTINGS }

@Composable
private fun DhakaFlixRoot(
    repository: MediaRepository,
    appUpdater: AppUpdater
) {
    var activeTab by remember { mutableStateOf(Tab.HOME) }
    val tabBackStack = remember { mutableStateListOf<Tab>() }
    var selectedItem by remember { mutableStateOf<MediaItem?>(null) }
    var browseStack by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var browseEntries by remember { mutableStateOf<List<RemoteEntry>>(emptyList()) }
    val homeVm: HomeViewModel = viewModel(factory = HomeViewModel.Factory(repository))
    val searchVm: SearchViewModel = viewModel(factory = SearchViewModel.Factory(repository))
    val updateState by appUpdater.state.collectAsState()
    val context = LocalContext.current

    if (
        updateState.showPromptDialog &&
        updateState.availableUpdate != null &&
        (updateState.isWifiConnected || updateState.isDownloading || updateState.downloadedApkFile != null)
    ) {
        UpdateAvailableDialog(
            state = updateState,
            onDownload = { appUpdater.startDownload() },
            onCancelDownload = { appUpdater.cancelDownload() },
            onInstall = { appUpdater.installDownloadedApk(context) },
            onDismiss = { appUpdater.dismissPrompt() }
        )
    }

    fun navigateToTab(target: Tab) {
        if (target == activeTab) return
        if (target == Tab.HOME) {
            tabBackStack.clear()
        } else {
            tabBackStack.remove(target)
            tabBackStack.add(activeTab)
        }
        activeTab = target
    }

    fun navigateBackTab() {
        val previous = if (tabBackStack.isNotEmpty()) {
            tabBackStack.removeAt(tabBackStack.lastIndex)
        } else {
            Tab.HOME
        }
        if (previous == Tab.HOME) {
            tabBackStack.clear()
        }
        activeTab = previous
    }

    if (selectedItem != null) {
        DetailScreen(
            item = selectedItem!!,
            repository = repository,
            onBack = { selectedItem = null }
        )
        return
    }

    // Intercept system back on every non-Home tab; on Home, let Android close/minimize the app.
    BackHandler(enabled = activeTab != Tab.HOME) {
        navigateBackTab()
    }

    Scaffold(
        containerColor = DeepBlack,
        bottomBar = {
            NavigationBar(containerColor = Color(0xFF101016)) {
                NavigationBarItem(
                    selected = activeTab == Tab.HOME,
                    onClick = { navigateToTab(Tab.HOME) },
                    icon = { Icon(Icons.Default.Home, contentDescription = "Home") },
                    label = { Text("Home") }
                )
                NavigationBarItem(
                    selected = activeTab == Tab.BROWSE,
                    onClick = { navigateToTab(Tab.BROWSE) },
                    icon = { Icon(Icons.Default.Folder, contentDescription = "Browse") },
                    label = { Text("Browse") }
                )
                NavigationBarItem(
                    selected = activeTab == Tab.SEARCH,
                    onClick = { navigateToTab(Tab.SEARCH) },
                    icon = { Icon(Icons.Default.Search, contentDescription = "Search") },
                    label = { Text("Search") }
                )
                NavigationBarItem(
                    selected = activeTab == Tab.SETTINGS,
                    onClick = { navigateToTab(Tab.SETTINGS) },
                    icon = { Icon(Icons.Default.Settings, contentDescription = "Settings") },
                    label = { Text("Settings") }
                )
            }
        }
    ) { padding ->
        Box(modifier = Modifier.padding(padding).fillMaxSize()) {
            when (activeTab) {
                Tab.HOME -> HomeScreen(
                    viewModel = homeVm,
                    onSelectItem = { selectedItem = it }
                )
                Tab.BROWSE -> BrowseScreen(
                    repository = repository,
                    stack = browseStack,
                    entries = browseEntries,
                    onStackChange = { browseStack = it },
                    onEntriesChange = { browseEntries = it }
                )
                Tab.SEARCH -> SearchScreen(
                    viewModel = searchVm,
                    onSelectItem = { selectedItem = it }
                )
                Tab.SETTINGS -> SettingsScreen(
                    repository = repository,
                    searchViewModel = searchVm,
                    appUpdater = appUpdater,
                    onSaved = {
                        homeVm.refresh()
                        searchVm.refreshMetadataForCurrentResults()
                    },
                    onFtpSwitched = {
                        selectedItem = null
                        browseStack = emptyList()
                        browseEntries = emptyList()
                        homeVm.refresh()
                        searchVm.onServerSwitched()
                        searchVm.reindexCatalog()
                    }
                )
            }
        }
    }
}

@Composable
private fun UpdateAvailableDialog(
    state: UpdateUiState,
    onDownload: () -> Unit,
    onCancelDownload: () -> Unit,
    onInstall: () -> Unit,
    onDismiss: () -> Unit
) {
    val update = state.availableUpdate ?: return
    val sizeLabel = AppUpdater.formatBytesMb(update.assetSizeBytes)
    val downloadedLabel = AppUpdater.formatBytesMb(state.downloadedBytes)
    val totalLabel = AppUpdater.formatBytesMb(state.totalBytes.takeIf { it > 0L } ?: update.assetSizeBytes)

    AlertDialog(
        onDismissRequest = {
            if (!state.isDownloading) onDismiss()
        },
        containerColor = SurfaceDark,
        titleContentColor = TextPrimary,
        textContentColor = TextSecondary,
        icon = {
            Icon(
                imageVector = Icons.Default.SystemUpdate,
                contentDescription = null,
                tint = NetflixRed
            )
        },
        title = {
            Text(
                text = "Update Available (${update.tagName})",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val metaParts = listOfNotNull(
                    "Current: v${state.currentVersion}",
                    "New: ${update.tagName}",
                    sizeLabel.takeIf { it.isNotBlank() }
                )
                Text(
                    text = metaParts.joinToString(" • "),
                    color = TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = if (state.isWifiConnected) Icons.Default.Wifi else Icons.Default.WifiOff,
                        contentDescription = null,
                        tint = if (state.isWifiConnected) Color(0xFF4ADE80) else Color(0xFFF87171),
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (state.isWifiConnected) {
                            "Connected to Wi-Fi — ready to download in-app"
                        } else {
                            "Wi-Fi disconnected — reconnect to download"
                        },
                        color = if (state.isWifiConnected) Color(0xFF4ADE80) else Color(0xFFF87171),
                        fontSize = 12.sp
                    )
                }

                if (update.releaseNotes.isNotBlank() && !state.isDownloading && state.downloadedApkFile == null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 140.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(CardDark)
                            .verticalScroll(rememberScrollState())
                            .padding(10.dp)
                    ) {
                        Text(
                            text = update.releaseNotes.take(900),
                            color = TextSecondary,
                            fontSize = 12.sp,
                            lineHeight = 17.sp
                        )
                    }
                }

                if (state.isDownloading) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (state.totalBytes > 0L) {
                            LinearProgressIndicator(
                                progress = { state.downloadProgress },
                                modifier = Modifier.fillMaxWidth(),
                                color = NetflixRed,
                                trackColor = CardDark
                            )
                            val pct = (state.downloadProgress * 100f).toInt().coerceIn(0, 100)
                            Text(
                                text = "Downloading... $pct% ($downloadedLabel / $totalLabel)",
                                color = TextPrimary,
                                fontSize = 12.sp
                            )
                        } else {
                            LinearProgressIndicator(
                                modifier = Modifier.fillMaxWidth(),
                                color = NetflixRed,
                                trackColor = CardDark
                            )
                            Text(
                                text = "Downloading... $downloadedLabel",
                                color = TextPrimary,
                                fontSize = 12.sp
                            )
                        }
                    }
                }

                state.errorMessage?.let { err ->
                    Text(
                        text = err,
                        color = Color(0xFFF87171),
                        fontSize = 12.sp
                    )
                }

                state.statusMessage?.takeIf { state.errorMessage == null && !state.isDownloading }?.let { msg ->
                    Text(
                        text = msg,
                        color = Color(0xFF4ADE80),
                        fontSize = 12.sp
                    )
                }
            }
        },
        confirmButton = {
            when {
                state.isDownloading -> {
                    OutlinedButton(onClick = onCancelDownload) {
                        Text("Cancel Download", color = TextPrimary)
                    }
                }
                state.downloadedApkFile != null -> {
                    Button(
                        onClick = onInstall,
                        colors = ButtonDefaults.buttonColors(containerColor = NetflixRed)
                    ) {
                        Text(if (state.needsInstallPermission) "Open Permission & Install" else "Install Update")
                    }
                }
                else -> {
                    Button(
                        onClick = onDownload,
                        enabled = state.isWifiConnected,
                        colors = ButtonDefaults.buttonColors(containerColor = NetflixRed)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Download,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(if (state.errorMessage != null) "Retry Download" else "Download Update")
                    }
                }
            }
        },
        dismissButton = {
            if (!state.isDownloading) {
                TextButton(onClick = onDismiss) {
                    Text("Later", color = TextSecondary)
                }
            }
        }
    )
}

@Composable
private fun HomeScreen(
    viewModel: HomeViewModel,
    onSelectItem: (MediaItem) -> Unit
) {
    val state by viewModel.uiState.collectAsState()
    val history by viewModel.continueWatching.collectAsState()
    val activeServer by viewModel.activeFtpServer.collectAsState()
    val context = LocalContext.current

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(DeepBlack),
        contentPadding = PaddingValues(bottom = 24.dp)
    ) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "DHAKAFLIX",
                        color = NetflixRed,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 2.sp
                    )
                    if (!activeServer.isDefaultDhakaFlix) {
                        Text(
                            text = "${activeServer.name} • ${activeServer.rootUrl}",
                            color = TextSecondary,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                IconButton(onClick = { viewModel.refresh() }) {
                    Icon(Icons.Default.Refresh, contentDescription = "Refresh", tint = TextPrimary)
                }
            }
        }

        if (state.networkWarning != null) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = CardDark),
                    modifier = Modifier.fillMaxWidth().padding(16.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(state.networkWarning!!, color = TextPrimary)
                        Spacer(Modifier.height(10.dp))
                        Button(
                            onClick = { viewModel.refresh() },
                            colors = ButtonDefaults.buttonColors(containerColor = NetflixRed)
                        ) {
                            Text("Retry Connection")
                        }
                    }
                }
            }
        }

        state.heroItem?.let { hero ->
            item {
                HeroBanner(
                    item = hero,
                    onPlayClick = { onSelectItem(hero) }
                )
            }
        }

        if (history.isNotEmpty()) {
            item {
                Text(
                    text = "Continue Watching",
                    color = TextPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(start = 16.dp, top = 20.dp, bottom = 10.dp)
                )
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(history, key = { it.streamUrl }) { entry ->
                        val progress = if (entry.durationMs > 0) {
                            (entry.positionMs.toFloat() / entry.durationMs.toFloat()).coerceIn(0f, 1f)
                        } else 0f

                        Column(
                            modifier = Modifier
                                .width(150.dp)
                                .clickable {
                                    PlayerActivity.launch(
                                        context,
                                        entry.streamUrl,
                                        entry.title,
                                        entry.subtitleUrl,
                                        entry.posterUrl
                                    )
                                }
                        ) {
                            Box(
                                modifier = Modifier
                                    .height(92.dp)
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(CardDark),
                                contentAlignment = Alignment.Center
                            ) {
                                if (!entry.posterUrl.isNullOrBlank()) {
                                    AsyncImage(
                                        model = entry.posterUrl,
                                        contentDescription = entry.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                                Icon(
                                    Icons.Default.PlayArrow,
                                    contentDescription = "Resume",
                                    tint = Color.White,
                                    modifier = Modifier.size(34.dp)
                                )
                                LinearProgressIndicator(
                                    progress = { progress },
                                    color = NetflixRed,
                                    trackColor = Color.White.copy(alpha = 0.25f),
                                    modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(3.dp)
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = entry.title,
                                color = TextPrimary,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        items(state.rows, key = { it.config.id }) { row ->
            Column(modifier = Modifier.padding(top = 20.dp)) {
                Text(
                    text = row.config.title,
                    color = TextPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
                when {
                    row.isLoading -> {
                        Box(
                            modifier = Modifier.fillMaxWidth().height(170.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = NetflixRed, strokeWidth = 2.dp)
                        }
                    }
                    row.items.isEmpty() -> {
                        Text(
                            text = row.error ?: "No items found",
                            color = TextSecondary,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(horizontal = 16.dp)
                        )
                    }
                    else -> {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(row.items, key = { it.id }) { media ->
                                PosterCard(item = media, onClick = { onSelectItem(media) })
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HeroBanner(item: MediaItem, onPlayClick: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(260.dp)
            .padding(horizontal = 16.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xFF2B1014), Color(0xFF121218))
                )
            )
            .clickable { onPlayClick() }
    ) {
        val imageUrl = item.backdropUrl ?: item.posterUrl
        if (!imageUrl.isNullOrBlank()) {
            AsyncImage(
                model = imageUrl,
                contentDescription = item.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(Color.Transparent, DeepBlack.copy(alpha = 0.92f))
                    )
                )
        )
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(18.dp)
        ) {
            val badge = listOfNotNull(item.year?.toString(), item.quality).joinToString(" • ")
            if (badge.isNotBlank()) {
                Text(badge, color = NetflixRed, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
            Text(
                text = item.title,
                color = Color.White,
                fontSize = 24.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(10.dp))
            Button(
                onClick = onPlayClick,
                colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black),
                shape = RoundedCornerShape(6.dp)
            ) {
                Icon(Icons.Default.PlayArrow, contentDescription = null)
                Spacer(Modifier.width(4.dp))
                Text("Play", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun PosterCard(item: MediaItem, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .width(120.dp)
            .clickable { onClick() }
    ) {
        Box(
            modifier = Modifier
                .height(176.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(
                    Brush.linearGradient(
                        listOf(Color(0xFF232332), Color(0xFF14141B))
                    )
                )
        ) {
            if (!item.posterUrl.isNullOrBlank()) {
                AsyncImage(
                    model = item.posterUrl,
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Box(
                    modifier = Modifier.fillMaxSize().padding(10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = item.title,
                        color = TextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            item.quality?.let { q ->
                Text(
                    text = q,
                    color = Color.White,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(NetflixRed.copy(alpha = 0.88f))
                        .padding(horizontal = 5.dp, vertical = 2.dp)
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = item.title,
            color = TextPrimary,
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        item.year?.let {
            Text(text = it.toString(), color = TextSecondary, fontSize = 11.sp)
        }
    }
}

@Composable
private fun DetailScreen(
    item: MediaItem,
    repository: MediaRepository,
    onBack: () -> Unit
) {
    BackHandler(enabled = true) {
        onBack()
    }

    val context = LocalContext.current
    var displayItem by remember(item.id) { mutableStateOf(item) }
    var files by remember { mutableStateOf<List<PlayableFile>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(item.id) {
        if (item.posterUrl.isNullOrBlank() || item.overview.isNullOrBlank()) {
            val enriched = runCatching { repository.enrichWithTmdb(item) }.getOrNull()
            if (enriched != null) {
                displayItem = enriched
            }
        }
    }

    LaunchedEffect(item.url) {
        isLoading = true
        error = null
        runCatching { repository.resolvePlayableFiles(item.url, item.isDirectory) }
            .onSuccess { files = it; isLoading = false }
            .onFailure { error = it.message; isLoading = false }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(DeepBlack),
        contentPadding = PaddingValues(bottom = 32.dp)
    ) {
        item {
            Box(modifier = Modifier.fillMaxWidth().height(250.dp).background(SurfaceDark)) {
                val img = displayItem.backdropUrl ?: displayItem.posterUrl
                if (!img.isNullOrBlank()) {
                    AsyncImage(
                        model = img,
                        contentDescription = displayItem.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                Box(
                    modifier = Modifier.fillMaxSize().background(
                        Brush.verticalGradient(listOf(Color.Transparent, DeepBlack))
                    )
                )
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.align(Alignment.TopStart).statusBarsPadding().padding(12.dp)
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
                }
            }
        }

        item {
            Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                Text(displayItem.title, color = TextPrimary, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                val meta = listOfNotNull(
                    displayItem.year?.toString(),
                    displayItem.quality,
                    displayItem.rating?.let { "TMDB %.1f".format(it) }
                ).joinToString(" • ")
                if (meta.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(meta, color = TextSecondary, fontSize = 13.sp)
                }
                val locationLabel = displayItem.parentPath.ifBlank { displayItem.categoryTitle }
                if (locationLabel.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(locationLabel, color = NetflixRed.copy(alpha = 0.9f), fontSize = 12.sp)
                }
                displayItem.overview?.takeIf { it.isNotBlank() }?.let { overview ->
                    Spacer(Modifier.height(10.dp))
                    Text(overview, color = TextPrimary.copy(alpha = 0.9f), fontSize = 14.sp)
                }
                Spacer(Modifier.height(16.dp))
                Text("Available Streams", color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
            }
        }

        when {
            isLoading -> item {
                Box(modifier = Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = NetflixRed)
                }
            }
            error != null -> item {
                Text("Error loading folder: $error", color = NetflixRed, modifier = Modifier.padding(16.dp))
            }
            files.isEmpty() -> item {
                Text(
                    "No direct video files found at this level. Use the Browse tab to drill into nested season folders.",
                    color = TextSecondary,
                    modifier = Modifier.padding(16.dp)
                )
            }
            else -> items(files) { file ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = CardDark),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(file.name, color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        if (file.subtitleUrls.isNotEmpty()) {
                            Text(
                                "${file.subtitleUrls.size} subtitle file(s) auto-detected",
                                color = Color(0xFF4ADE80),
                                fontSize = 12.sp
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = {
                                    PlayerActivity.launch(
                                        context = context,
                                        url = file.url,
                                        title = displayItem.title,
                                        subtitleUrl = file.subtitleUrls.firstOrNull(),
                                        posterUrl = displayItem.posterUrl
                                    )
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = NetflixRed),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.PlayArrow, contentDescription = null)
                                Spacer(Modifier.width(4.dp))
                                Text("Play")
                            }
                            OutlinedButton(
                                onClick = { PlayerActivity.openExternal(context, file.url) }
                            ) {
                                Icon(Icons.Default.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("VLC/MX")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BrowseScreen(
    repository: MediaRepository,
    stack: List<Pair<String, String>>,
    entries: List<RemoteEntry>,
    onStackChange: (List<Pair<String, String>>) -> Unit,
    onEntriesChange: (List<RemoteEntry>) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var isLoading by remember { mutableStateOf(false) }
    var loadJob by remember { mutableStateOf<Job?>(null) }

    fun openFolder(title: String, url: String) {
        loadJob?.cancel()
        onStackChange(stack + (title to url))
        loadJob = scope.launch {
            isLoading = true
            val fetched = runCatching { repository.listDirectory(url) }.getOrDefault(emptyList())
            if (!isActive) return@launch
            onEntriesChange(fetched)
            isLoading = false
            launch { repository.indexBrowsedFolder(url, title, fetched) }
        }
    }

    fun goBack() {
        loadJob?.cancel()
        if (stack.size <= 1) {
            isLoading = false
            onStackChange(emptyList())
            onEntriesChange(emptyList())
        } else {
            val popped = stack.dropLast(1)
            onStackChange(popped)
            loadJob = scope.launch {
                isLoading = true
                val target = popped.last()
                val fetched = runCatching { repository.listDirectory(target.second) }.getOrDefault(emptyList())
                if (!isActive) return@launch
                onEntriesChange(fetched)
                isLoading = false
                launch { repository.indexBrowsedFolder(target.second, target.first, fetched) }
            }
        }
    }

    // Step up through nested folders first; once at Browse root, back falls through to previous tab.
    BackHandler(enabled = stack.isNotEmpty()) {
        goBack()
    }

    val activeCategories by repository.activeCategories.collectAsState()
    val activeServer by repository.activeFtpServer.collectAsState()

    Column(modifier = Modifier.fillMaxSize().background(DeepBlack)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (stack.isNotEmpty()) {
                IconButton(onClick = { goBack() }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = TextPrimary)
                }
            }
            Text(
                text = stack.lastOrNull()?.first ?: "All ${activeServer.name} Libraries",
                color = TextPrimary,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (isLoading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = NetflixRed)
            }
        } else if (stack.isEmpty()) {
            LazyColumn(contentPadding = PaddingValues(12.dp)) {
                items(activeCategories, key = { it.id }) { cat ->
                    ListItem(
                        headlineContent = { Text(cat.title, color = TextPrimary) },
                        supportingContent = { Text(cat.url, color = TextSecondary, fontSize = 11.sp, maxLines = 1) },
                        leadingContent = { Icon(Icons.Default.Folder, contentDescription = null, tint = NetflixRed) },
                        colors = ListItemDefaults.colors(containerColor = SurfaceDark),
                        modifier = Modifier
                            .padding(vertical = 4.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { openFolder(cat.title, cat.url) }
                    )
                }
            }
        } else {
            val subtitleUrls = entries.filter { !it.isDirectory && TitleParser.isSubtitleFile(it.name) }
                .map { it.fullUrl }
            LazyColumn(contentPadding = PaddingValues(12.dp)) {
                items(entries, key = { it.fullUrl }) { entry ->
                    val isVideo = !entry.isDirectory && TitleParser.isVideoFile(entry.name)
                    ListItem(
                        headlineContent = { Text(entry.name, color = TextPrimary, fontSize = 14.sp) },
                        leadingContent = {
                            Icon(
                                imageVector = if (entry.isDirectory) Icons.Default.Folder else Icons.Default.VideoFile,
                                contentDescription = null,
                                tint = if (entry.isDirectory) NetflixRed else Color(0xFF60A5FA)
                            )
                        },
                        colors = ListItemDefaults.colors(containerColor = SurfaceDark),
                        modifier = Modifier
                            .padding(vertical = 3.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable {
                                if (entry.isDirectory) {
                                    openFolder(entry.name, entry.fullUrl)
                                } else if (isVideo) {
                                    PlayerActivity.launch(
                                        context,
                                        entry.fullUrl,
                                        TitleParser.parse(entry.name).cleanTitle,
                                        subtitleUrls.firstOrNull()
                                    )
                                }
                            }
                    )
                }
            }
        }
    }
}

@Composable
private fun SearchScreen(
    viewModel: SearchViewModel,
    onSelectItem: (MediaItem) -> Unit
) {
    val uiState by viewModel.uiState.collectAsState()
    val indexProgress by viewModel.indexProgress.collectAsState()
    val indexedCount by viewModel.indexedCount.collectAsState()
    val activeCategories by viewModel.activeCategories.collectAsState()
    val activeServer by viewModel.activeFtpServer.collectAsState()
    val focusManager = LocalFocusManager.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DeepBlack)
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        OutlinedTextField(
            value = uiState.query,
            onValueChange = { viewModel.onQueryChange(it) },
            placeholder = { Text("Search all movies, series, anime, years...", color = TextSecondary) },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = TextSecondary) },
            trailingIcon = {
                if (uiState.query.isNotEmpty()) {
                    IconButton(onClick = { viewModel.onQueryChange("") }) {
                        Icon(Icons.Default.Close, contentDescription = "Clear search", tint = TextSecondary)
                    }
                }
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = TextPrimary,
                unfocusedTextColor = TextPrimary,
                focusedBorderColor = NetflixRed,
                unfocusedBorderColor = Color(0xFF2D2D3A),
                cursorColor = NetflixRed,
                focusedContainerColor = SurfaceDark,
                unfocusedContainerColor = SurfaceDark
            ),
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(Modifier.height(10.dp))

        // Live full-catalog indexing status bar
        if (indexProgress.isIndexing) {
            Card(
                colors = CardDefaults.cardColors(containerColor = CardDark),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val stepText = if (indexProgress.totalCategories > 0) {
                            "Indexing libraries (${indexProgress.completedCategories}/${indexProgress.totalCategories})"
                        } else {
                            "Indexing ${activeServer.name} libraries..."
                        }
                        Text(
                            text = stepText,
                            color = TextPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "$indexedCount titles",
                            color = Color(0xFF4ADE80),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    if (indexProgress.currentLabel.isNotBlank()) {
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = indexProgress.currentLabel,
                            color = TextSecondary,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    if (indexProgress.totalCategories > 0) {
                        val frac = (indexProgress.completedCategories.toFloat() /
                            indexProgress.totalCategories.toFloat()).coerceIn(0f, 1f)
                        LinearProgressIndicator(
                            progress = { frac },
                            color = NetflixRed,
                            trackColor = Color.White.copy(alpha = 0.15f),
                            modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp))
                        )
                    } else {
                        LinearProgressIndicator(
                            color = NetflixRed,
                            trackColor = Color.White.copy(alpha = 0.15f),
                            modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp))
                        )
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = indexProgress.error
                        ?: if (indexedCount > 0) "$indexedCount titles indexed across ${activeServer.name}"
                        else "Catalog not indexed yet",
                    color = if (indexProgress.error != null) Color(0xFFF59E0B) else TextSecondary,
                    fontSize = 12.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    onClick = { viewModel.reindexCatalog() },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Icon(
                        Icons.Default.Refresh,
                        contentDescription = "Re-index",
                        tint = NetflixRed,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text("Re-index", color = NetflixRed, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        // Category Filter Chips
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
        ) {
            item(key = "all") {
                FilterChip(
                    selected = uiState.selectedCategoryId == null,
                    onClick = { viewModel.onCategorySelected(null) },
                    label = { Text("All", fontSize = 12.sp) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = NetflixRed,
                        selectedLabelColor = Color.White,
                        containerColor = SurfaceDark,
                        labelColor = TextSecondary
                    )
                )
            }
            items(activeCategories, key = { it.id }) { cat ->
                FilterChip(
                    selected = uiState.selectedCategoryId == cat.id,
                    onClick = { viewModel.onCategorySelected(cat.id) },
                    label = { Text(cat.title, fontSize = 12.sp) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = NetflixRed,
                        selectedLabelColor = Color.White,
                        containerColor = SurfaceDark,
                        labelColor = TextSecondary
                    )
                )
            }
        }

        Spacer(Modifier.height(6.dp))

        // Results header + live server search badge
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            val headerText = if (uiState.query.isBlank()) {
                "Recently Indexed (${uiState.results.size})"
            } else {
                "${uiState.results.size} result(s) for \"${uiState.query.trim()}\""
            }
            Text(
                text = headerText,
                color = TextSecondary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium
            )
            if (uiState.isSearchingServer) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(
                        color = NetflixRed,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(12.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Live server...", color = TextSecondary, fontSize = 11.sp)
                }
            }
        }

        if (uiState.results.isEmpty() && !uiState.isSearchingLocal) {
            Box(
                modifier = Modifier.fillMaxSize().padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                val emptyText = when {
                    indexProgress.isIndexing ->
                        "Indexing ${activeServer.name} libraries — matching titles will appear here automatically..."
                    uiState.query.isBlank() && indexedCount == 0 ->
                        "No catalog indexed yet for ${activeServer.name}. Connect to your ISP Wi-Fi and tap Re-index above."
                    else ->
                        "No matches found. Try a shorter keyword, switch filter to All, or tap Re-index."
                }
                Text(
                    text = emptyText,
                    color = TextSecondary,
                    fontSize = 14.sp
                )
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 20.dp)
            ) {
                items(uiState.results, key = { it.id }) { item ->
                    SearchResultCard(item = item, onClick = { onSelectItem(item) })
                }
            }
        }
    }
}

@Composable
private fun SearchResultCard(
    item: MediaItem,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(SurfaceDark)
            .clickable { onClick() }
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .width(52.dp)
                .height(74.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(
                    Brush.linearGradient(listOf(Color(0xFF232332), Color(0xFF14141B)))
                ),
            contentAlignment = Alignment.Center
        ) {
            if (!item.posterUrl.isNullOrBlank()) {
                AsyncImage(
                    model = item.posterUrl,
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(
                    imageVector = when {
                        !item.isDirectory -> Icons.Default.VideoFile
                        item.mediaType == MediaType.SERIES -> Icons.Default.Tv
                        else -> Icons.Default.Movie
                    },
                    contentDescription = null,
                    tint = TextSecondary,
                    modifier = Modifier.size(24.dp)
                )
            }
        }

        Spacer(Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.title,
                color = TextPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            val metaParts = listOfNotNull(
                item.year?.toString(),
                item.quality,
                item.rating?.let { "TMDB %.1f".format(it) }
            )
            if (metaParts.isNotEmpty()) {
                Spacer(Modifier.height(3.dp))
                Text(
                    text = metaParts.joinToString(" • "),
                    color = TextSecondary,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            val location = item.parentPath.ifBlank { item.categoryTitle }
            if (location.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = location,
                    color = NetflixRed.copy(alpha = 0.85f),
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsScreen(
    repository: MediaRepository,
    searchViewModel: SearchViewModel,
    appUpdater: AppUpdater,
    onSaved: () -> Unit,
    onFtpSwitched: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var apiKey by remember { mutableStateOf(repository.settings.tmdbApiKey) }
    var savedBanner by remember { mutableStateOf(false) }

    val activeServer by repository.activeFtpServer.collectAsState()
    val activeCategories by repository.activeCategories.collectAsState()
    val indexProgress by searchViewModel.indexProgress.collectAsState()
    val indexedCount by searchViewModel.indexedCount.collectAsState()
    val updateState by appUpdater.state.collectAsState()

    val presets = DhakaFlixCatalog.ftpServerPresets
    var selectedPresetId by remember(activeServer.id) { mutableStateOf(activeServer.id) }
    var dropdownExpanded by remember { mutableStateOf(false) }
    var showConfirmDialog by remember { mutableStateOf(false) }
    var confirmedIspSupport by remember { mutableStateOf(false) }
    var isSwitchingFtp by remember { mutableStateOf(false) }
    var switchStatusMessage by remember { mutableStateOf<String?>(null) }

    val selectedPreset = remember(selectedPresetId) {
        DhakaFlixCatalog.findFtpPresetById(selectedPresetId)
    }

    if (showConfirmDialog) {
        AlertDialog(
            onDismissRequest = {
                if (!isSwitchingFtp) {
                    showConfirmDialog = false
                    confirmedIspSupport = false
                }
            },
            containerColor = SurfaceDark,
            titleContentColor = TextPrimary,
            textContentColor = TextSecondary,
            title = {
                Text(
                    text = "Switch FTP Server?",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Are you sure you want to switch to ${selectedPreset.name} (${selectedPreset.rootUrl})?",
                        color = TextPrimary,
                        fontSize = 14.sp
                    )
                    Text(
                        text = "After switching, the app will query this server's h5ai JSON API to load its suggested categories, update Home screen previews, and recatalog your local search index.",
                        color = TextSecondary,
                        fontSize = 13.sp
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(CardDark)
                            .clickable { confirmedIspSupport = !confirmedIspSupport }
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = confirmedIspSupport,
                            onCheckedChange = { confirmedIspSupport = it },
                            colors = CheckboxDefaults.colors(
                                checkedColor = NetflixRed,
                                uncheckedColor = TextSecondary
                            )
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "I confirm that I know ${selectedPreset.name} is supported by my ISP.",
                            color = TextPrimary,
                            fontSize = 13.sp
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val targetId = selectedPreset.id
                        showConfirmDialog = false
                        confirmedIspSupport = false
                        isSwitchingFtp = true
                        switchStatusMessage = "Connecting to ${selectedPreset.name} via h5ai API & recataloging..."
                        scope.launch {
                            val result = runCatching { repository.switchFtpServer(targetId) }
                            isSwitchingFtp = false
                            result.fold(
                                onSuccess = { (srv, catCount) ->
                                    switchStatusMessage = "Switched to ${srv.name} ($catCount categories). Recataloging local search index..."
                                    onFtpSwitched()
                                },
                                onFailure = { err ->
                                    switchStatusMessage = "Switch failed: ${err.message ?: "Unable to reach server"}"
                                }
                            )
                        }
                    },
                    enabled = confirmedIspSupport && !isSwitchingFtp,
                    colors = ButtonDefaults.buttonColors(containerColor = NetflixRed)
                ) {
                    Text("Confirm & Switch")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showConfirmDialog = false
                        confirmedIspSupport = false
                    }
                ) {
                    Text("Cancel", color = TextSecondary)
                }
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DeepBlack)
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {
        Text("Settings", color = TextPrimary, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(18.dp))

        // Switch FTP Server section
        Card(
            colors = CardDefaults.cardColors(containerColor = SurfaceDark),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Dns,
                        contentDescription = null,
                        tint = NetflixRed,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Switch FTP Server",
                        color = TextPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Switch to an FTP server supported by your ISP. DhakaFlix remains the default. The app fetches the chosen server's h5ai JSON API categories and recatalogs your local search index.",
                    color = TextSecondary,
                    fontSize = 12.sp
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Active: ${activeServer.name} (${activeCategories.size} categories)",
                    color = Color(0xFF4ADE80),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
                Spacer(Modifier.height(12.dp))

                // Dropdown menu + Switch button right beside it
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ExposedDropdownMenuBox(
                        expanded = dropdownExpanded,
                        onExpandedChange = { if (!isSwitchingFtp) dropdownExpanded = !dropdownExpanded },
                        modifier = Modifier.weight(1f)
                    ) {
                        OutlinedTextField(
                            value = selectedPreset.name,
                            onValueChange = {},
                            readOnly = true,
                            singleLine = true,
                            label = { Text("ISP FTP Server", fontSize = 12.sp) },
                            supportingText = {
                                Text(
                                    text = selectedPreset.rootUrl,
                                    color = TextSecondary,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            trailingIcon = {
                                ExposedDropdownMenuDefaults.TrailingIcon(expanded = dropdownExpanded)
                            },
                            modifier = Modifier
                                .menuAnchor(MenuAnchorType.PrimaryNotEditable, enabled = !isSwitchingFtp)
                                .fillMaxWidth()
                        )
                        ExposedDropdownMenu(
                            expanded = dropdownExpanded,
                            onDismissRequest = { dropdownExpanded = false },
                            containerColor = CardDark
                        ) {
                            presets.forEach { preset ->
                                DropdownMenuItem(
                                    text = {
                                        Column {
                                            Text(
                                                text = if (preset.id == activeServer.id) "${preset.name} (Active)" else preset.name,
                                                color = TextPrimary,
                                                fontSize = 14.sp,
                                                fontWeight = if (preset.id == selectedPresetId) FontWeight.SemiBold else FontWeight.Normal
                                            )
                                            Text(
                                                text = preset.rootUrl,
                                                color = TextSecondary,
                                                fontSize = 11.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    },
                                    onClick = {
                                        selectedPresetId = preset.id
                                        dropdownExpanded = false
                                    }
                                )
                            }
                        }
                    }

                    Button(
                        onClick = {
                            confirmedIspSupport = false
                            showConfirmDialog = true
                        },
                        enabled = !isSwitchingFtp,
                        colors = ButtonDefaults.buttonColors(containerColor = NetflixRed),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 14.dp),
                        modifier = Modifier.padding(bottom = 16.dp)
                    ) {
                        if (isSwitchingFtp) {
                            CircularProgressIndicator(
                                color = Color.White,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(16.dp)
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.SwapHoriz,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text("Switch")
                        }
                    }
                }

                switchStatusMessage?.let { msg ->
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = msg,
                        color = if (msg.startsWith("Switch failed")) Color(0xFFF87171) else Color(0xFF4ADE80),
                        fontSize = 12.sp
                    )
                }
            }
        }

        Spacer(Modifier.height(24.dp))
        Text("TMDB API Key (Optional)", color = TextPrimary, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(4.dp))
        Text(
            "Add a free TMDB v3 API key from themoviedb.org to automatically load HD posters, backdrops, synopses, and ratings for your FTP folders.",
            color = TextSecondary,
            fontSize = 13.sp
        )
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = apiKey,
            onValueChange = { apiKey = it; savedBanner = false },
            placeholder = { Text("Paste TMDB v3 API key") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(12.dp))
        Button(
            onClick = {
                repository.settings.tmdbApiKey = apiKey
                savedBanner = true
                onSaved()
            },
            colors = ButtonDefaults.buttonColors(containerColor = NetflixRed)
        ) {
            Text("Save & Refresh Posters")
        }
        if (savedBanner) {
            Spacer(Modifier.height(8.dp))
            Text("Saved! Refreshing catalog...", color = Color(0xFF4ADE80), fontSize = 13.sp)
        }

        Spacer(Modifier.height(28.dp))
        Text("Search Catalog Index", color = TextPrimary, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(4.dp))
        Text(
            text = if (indexProgress.isIndexing) {
                "Indexing ${activeServer.name} libraries (${indexProgress.completedCategories}/${indexProgress.totalCategories}) • $indexedCount titles so far..."
            } else {
                "$indexedCount titles indexed locally for ${activeServer.name} for instant thorough search across all discovered categories."
            },
            color = TextSecondary,
            fontSize = 13.sp
        )
        Spacer(Modifier.height(10.dp))
        OutlinedButton(
            onClick = { searchViewModel.reindexCatalog() },
            enabled = !indexProgress.isIndexing
        ) {
            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(if (indexProgress.isIndexing) "Indexing..." else "Rebuild Full Search Index")
        }

        Spacer(Modifier.height(28.dp))
        Card(
            colors = CardDefaults.cardColors(containerColor = SurfaceDark),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.SystemUpdate,
                        contentDescription = null,
                        tint = NetflixRed,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "App Updates",
                        color = TextPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Installed version: v${updateState.currentVersion}. Updates are checked and prompted automatically when connected to Wi-Fi.",
                    color = TextSecondary,
                    fontSize = 12.sp
                )
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = if (updateState.isWifiConnected) Icons.Default.Wifi else Icons.Default.WifiOff,
                        contentDescription = null,
                        tint = if (updateState.isWifiConnected) Color(0xFF4ADE80) else Color(0xFFF87171),
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (updateState.isWifiConnected) "Connected to Wi-Fi" else "Not on Wi-Fi (updates paused)",
                        color = if (updateState.isWifiConnected) Color(0xFF4ADE80) else Color(0xFFF87171),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
                updateState.statusMessage?.let { msg ->
                    Spacer(Modifier.height(6.dp))
                    Text(text = msg, color = TextPrimary, fontSize = 12.sp)
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { scope.launch { appUpdater.checkForUpdate(manual = true) } },
                        enabled = !updateState.isChecking && !updateState.isDownloading
                    ) {
                        if (updateState.isChecking) {
                            CircularProgressIndicator(
                                color = NetflixRed,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Checking...")
                        } else {
                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Check for Updates")
                        }
                    }
                    if (updateState.availableUpdate != null && updateState.isWifiConnected) {
                        Button(
                            onClick = { appUpdater.reopenPrompt() },
                            colors = ButtonDefaults.buttonColors(containerColor = NetflixRed)
                        ) {
                            Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Download ${updateState.availableUpdate!!.tagName}")
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(20.dp))
    }
}
