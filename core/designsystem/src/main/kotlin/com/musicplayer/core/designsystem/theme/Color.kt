package com.musicplayer.core.designsystem.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

private fun c(argb: Long) = Color(argb)

internal val ArcticLightColorScheme: ColorScheme = with(ArcticTokens.Light) {
    lightColorScheme(
        primary = c(primary),
        onPrimary = c(onPrimary),
        primaryContainer = c(surfaceVariant),
        onPrimaryContainer = c(deep),
        secondary = c(textSecondary),
        onSecondary = c(onPrimary),
        tertiary = c(deep),
        onTertiary = c(background),
        background = c(background),
        onBackground = c(deep),
        surface = c(surface),
        onSurface = c(deep),
        surfaceVariant = c(surfaceVariant),
        onSurfaceVariant = c(textSecondary),
        surfaceContainer = c(surface),
        surfaceContainerHigh = c(surfaceVariant),
        outline = c(outline),
        error = c(error),
        onError = c(onError),
    )
}

internal val ArcticDarkColorScheme: ColorScheme = with(ArcticTokens.Dark) {
    darkColorScheme(
        primary = c(primary),
        onPrimary = c(onPrimary),
        primaryContainer = c(surfaceVariant),
        onPrimaryContainer = c(deep),
        secondary = c(textSecondary),
        onSecondary = c(onPrimary),
        tertiary = c(deep),
        onTertiary = c(background),
        background = c(background),
        onBackground = c(deep),
        surface = c(surface),
        onSurface = c(deep),
        surfaceVariant = c(surfaceVariant),
        onSurfaceVariant = c(textSecondary),
        surfaceContainer = c(surface),
        surfaceContainerHigh = c(surfaceVariant),
        outline = c(outline),
        error = c(error),
        onError = c(onError),
    )
}
