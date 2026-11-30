package com.marwacrazycakes.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import com.marwacrazycakes.app.data.ThemeRepository

@Composable
fun MarwaCrazyCakesTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val theme by ThemeRepository.activeTheme.collectAsState()
    LaunchedEffect(Unit) { ThemeRepository.init(context) }
    LaunchedEffect(theme) { theme?.let(::applyThemeColors) }

    MaterialTheme(
        colorScheme = theme?.toColorScheme() ?: androidx.compose.material3.lightColorScheme(
            primary = com.marwacrazycakes.app.ui.theme.Primary,
            onPrimary = com.marwacrazycakes.app.ui.theme.PrimaryForeground,
            secondary = com.marwacrazycakes.app.ui.theme.Secondary,
            onSecondary = com.marwacrazycakes.app.ui.theme.SecondaryForeground,
            background = com.marwacrazycakes.app.ui.theme.Background,
            onBackground = com.marwacrazycakes.app.ui.theme.Foreground,
            surface = com.marwacrazycakes.app.ui.theme.Card,
            onSurface = com.marwacrazycakes.app.ui.theme.Foreground,
            surfaceVariant = com.marwacrazycakes.app.ui.theme.Muted,
            onSurfaceVariant = com.marwacrazycakes.app.ui.theme.MutedForeground,
            outline = com.marwacrazycakes.app.ui.theme.Border,
            outlineVariant = com.marwacrazycakes.app.ui.theme.Border,
        ),
        typography = AppTypography,
        shapes = Shapes(),
        content = content,
    )
}
