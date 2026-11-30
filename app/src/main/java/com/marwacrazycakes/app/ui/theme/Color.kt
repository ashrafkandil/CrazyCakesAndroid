package com.marwacrazycakes.app.ui.theme

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import com.marwacrazycakes.app.data.Theme

private var backgroundState by mutableStateOf(Color(0xFFFDFDFD))
private var foregroundState by mutableStateOf(Color(0xFF2F2322))
private var cardState by mutableStateOf(Color(0xFFFFFFFF))
private var primaryState by mutableStateOf(Color(0xFFE58F92))
private var primaryForegroundState by mutableStateOf(Color(0xFFFEFBFB))
private var secondaryState by mutableStateOf(Color(0xFFF5CCCD))
private var secondaryForegroundState by mutableStateOf(Color(0xFF2F2322))
private var mutedState by mutableStateOf(Color(0xFFFAF1F1))
private var mutedForegroundState by mutableStateOf(Color(0xFF766867))
private var accentState by mutableStateOf(Color(0xFFFDE0E1))
private var borderState by mutableStateOf(Color(0xFFEADAD9))
private var blushState by mutableStateOf(Color(0xFFFFF4F4))
private var goldState by mutableStateOf(Color(0xFFD29E25))
private var overlayState by mutableStateOf(Color(0x940D0605))
private var overlaySoftState by mutableStateOf(Color(0x590D0605))
private var overlayStrongState by mutableStateOf(Color(0xA60D0605))
private var overlayLightboxState by mutableStateOf(Color(0xD90D0605))
private var footerState by mutableStateOf(Color(0xFF231716))
private var footerForegroundState by mutableStateOf(Color(0xFFF8EFEF))

val Background get() = backgroundState
val Foreground get() = foregroundState
val Card get() = cardState
val Primary get() = primaryState
val PrimaryForeground get() = primaryForegroundState
val Secondary get() = secondaryState
val SecondaryForeground get() = secondaryForegroundState
val Muted get() = mutedState
val MutedForeground get() = mutedForegroundState
val Accent get() = accentState
val Border get() = borderState
val Blush get() = blushState
val Gold get() = goldState
val Overlay get() = overlayState
val OverlaySoft get() = overlaySoftState
val OverlayStrong get() = overlayStrongState
val OverlayLightbox get() = overlayLightboxState
val Footer get() = footerState
val FooterForeground get() = footerForegroundState

fun applyThemeColors(theme: Theme) {
    fun color(value: String, fallback: Color) = runCatching { Color(android.graphics.Color.parseColor(value)) }.getOrDefault(fallback)
    primaryState = color(theme.primaryColor, Primary)
    primaryForegroundState = color(theme.primaryForeground, PrimaryForeground)
    secondaryState = color(theme.secondaryColor, Secondary)
    secondaryForegroundState = color(theme.secondaryForeground, SecondaryForeground)
    backgroundState = color(theme.background, Background)
    foregroundState = color(theme.secondaryForeground, Foreground)
    cardState = color(theme.surface, Card)
    mutedState = color(theme.muted, Muted)
    mutedForegroundState = color(theme.mutedForeground, MutedForeground)
    borderState = color(theme.border, Border)
    goldState = color(theme.gold, Gold)
    blushState = color(theme.blush, Blush)
    accentState = Blush
    overlayState = color(theme.overlay, Overlay)
    overlaySoftState = Overlay.copy(alpha = 0.35f)
    overlayStrongState = Overlay.copy(alpha = 0.65f)
    overlayLightboxState = Overlay.copy(alpha = 0.85f)
    footerState = Color(0xFF231716)
    footerForegroundState = Color(0xFFF8EFEF)
}
