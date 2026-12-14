package com.dhakaflix.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val NetflixRed = Color(0xFFE50914)
val DeepBlack = Color(0xFF0B0B0F)
val SurfaceDark = Color(0xFF16161D)
val CardDark = Color(0xFF20202A)
val TextPrimary = Color(0xFFF5F5F7)
val TextSecondary = Color(0xFFA0A0AD)

private val DhakaFlixColors = darkColorScheme(
    primary = NetflixRed,
    onPrimary = Color.White,
    background = DeepBlack,
    onBackground = TextPrimary,
    surface = SurfaceDark,
    onSurface = TextPrimary,
    surfaceVariant = CardDark,
    onSurfaceVariant = TextSecondary
)

@Composable
fun DhakaFlixTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DhakaFlixColors,
        content = content
    )
}
