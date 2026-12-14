package com.dhakaflix.app.ui.player

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.ViewGroup
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.dhakaflix.app.DhakaFlixApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class PlayerActivity : ComponentActivity() {

    private var player: ExoPlayer? = null
    private var streamUrl: String = ""
    private var title: String = ""
    private var subtitleUrl: String? = null
    private var posterUrl: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        hideSystemBars()

        streamUrl = intent.getStringExtra(EXTRA_URL).orEmpty()
        title = intent.getStringExtra(EXTRA_TITLE).orEmpty()
        subtitleUrl = intent.getStringExtra(EXTRA_SUBTITLE)
        posterUrl = intent.getStringExtra(EXTRA_POSTER)

        val repo = (application as DhakaFlixApp).repository

        setContent {
            val exoPlayer = remember {
                ExoPlayer.Builder(this).build().also { p ->
                    val mediaItemBuilder = MediaItem.Builder().setUri(Uri.parse(streamUrl))
                    subtitleUrl?.takeIf { it.isNotBlank() }?.let { sub ->
                        val mime = if (sub.endsWith(".vtt", true)) MimeTypes.TEXT_VTT else MimeTypes.APPLICATION_SUBRIP
                        val subConfig = MediaItem.SubtitleConfiguration.Builder(Uri.parse(sub))
                            .setMimeType(mime)
                            .setLanguage("en")
                            .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                            .build()
                        mediaItemBuilder.setSubtitleConfigurations(listOf(subConfig))
                    }
                    p.setMediaItem(mediaItemBuilder.build())
                    p.prepare()
                    p.playWhenReady = true
                    player = p
                }
            }

            LaunchedEffect(streamUrl) {
                val saved = repo.getSavedPosition(streamUrl)
                if (saved > 5000L) {
                    exoPlayer.seekTo(saved)
                }
            }

            DisposableEffect(Unit) {
                onDispose {
                    saveProgressAndRelease(repo)
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black)
            ) {
                AndroidView(
                    factory = { ctx ->
                        PlayerView(ctx).apply {
                            this.player = exoPlayer
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                            useController = true
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )

                IconButton(
                    onClick = { finish() },
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = Color.White
                    )
                }

                if (title.isNotBlank()) {
                    Text(
                        text = title,
                        color = Color.White.copy(alpha = 0.85f),
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 20.dp)
                    )
                }
            }
        }
    }

    private fun saveProgressAndRelease(repo: com.dhakaflix.app.data.MediaRepository) {
        val p = player ?: return
        val pos = p.currentPosition
        val dur = p.duration.coerceAtLeast(0L)
        p.release()
        player = null

        if (streamUrl.isNotBlank() && pos > 2000L) {
            CoroutineScope(Dispatchers.IO).launch {
                repo.saveWatchProgress(
                    streamUrl = streamUrl,
                    title = title.ifBlank { "Video" },
                    subtitleUrl = subtitleUrl,
                    posterUrl = posterUrl,
                    positionMs = pos,
                    durationMs = dur
                )
            }
        }
    }

    private fun hideSystemBars() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.hide(WindowInsetsCompat.Type.systemBars())
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    }

    companion object {
        private const val EXTRA_URL = "extra_url"
        private const val EXTRA_TITLE = "extra_title"
        private const val EXTRA_SUBTITLE = "extra_subtitle"
        private const val EXTRA_POSTER = "extra_poster"

        fun launch(
            context: Context,
            url: String,
            title: String,
            subtitleUrl: String? = null,
            posterUrl: String? = null
        ) {
            val intent = Intent(context, PlayerActivity::class.java).apply {
                putExtra(EXTRA_URL, url)
                putExtra(EXTRA_TITLE, title)
                putExtra(EXTRA_SUBTITLE, subtitleUrl)
                putExtra(EXTRA_POSTER, posterUrl)
            }
            context.startActivity(intent)
        }

        fun openExternal(context: Context, url: String) {
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(Uri.parse(url), "video/*")
            }
            context.startActivity(Intent.createChooser(intent, "Open stream with"))
        }
    }
}
