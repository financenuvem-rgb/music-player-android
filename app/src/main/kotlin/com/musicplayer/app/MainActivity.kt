package com.musicplayer.app

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.hilt.navigation.compose.hiltViewModel
import com.musicplayer.app.ui.AppScreen
import com.musicplayer.app.ui.LibraryViewModel
import com.musicplayer.core.designsystem.theme.ArcticTheme
import com.musicplayer.core.designsystem.theme.isDark
import dagger.hilt.android.AndroidEntryPoint

/** Única Activity: as telas da F2 ficam em AppScreen; a tela técnica da F1 continua em Ajustes, Diagnóstico. */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val vm: LibraryViewModel = hiltViewModel()
            val theme by vm.themeMode.collectAsStateWithLifecycle()
            val dark = theme.isDark()
            // Ícones das barras do sistema seguem o tema escolhido no app, não só o do aparelho.
            LaunchedEffect(dark) {
                val style = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark }
                enableEdgeToEdge(style, style)
            }
            ArcticTheme(themeMode = theme) {
                AppScreen(vm)
            }
        }
    }
}
