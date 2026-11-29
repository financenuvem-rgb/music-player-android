package com.musicplayer.core.designsystem.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import com.musicplayer.core.model.ThemeMode

/** Resolve o modo escolhido pelo usuário: automático segue o sistema. */
@Composable
fun ThemeMode.isDark(): Boolean = when (this) {
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
}

/** Tema Arctic Blue. Sem cores dinâmicas do sistema: a identidade é própria (seção 17). */
@Composable
fun ArcticTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    content: @Composable () -> Unit,
) {
    val dark = themeMode.isDark()
    MaterialTheme(
        colorScheme = if (dark) ArcticDarkColorScheme else ArcticLightColorScheme,
        typography = ArcticTypography,
        shapes = ArcticShapes,
        content = content,
    )
}
