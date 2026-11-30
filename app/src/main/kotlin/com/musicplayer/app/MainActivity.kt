package com.musicplayer.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.hilt.navigation.compose.hiltViewModel
import com.musicplayer.app.ui.AppScreen
import com.musicplayer.app.ui.LibraryViewModel
import com.musicplayer.core.designsystem.theme.ArcticTheme
import dagger.hilt.android.AndroidEntryPoint

/** Abre a interface provisória de uso; a aba Diagnóstico mantém a tela técnica da F1. Telas finais na F2. */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val vm: LibraryViewModel = hiltViewModel()
            val theme by vm.themeMode.collectAsStateWithLifecycle()
            ArcticTheme(themeMode = theme) {
                AppScreen(vm)
            }
        }
    }
}
