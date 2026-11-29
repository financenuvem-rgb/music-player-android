package com.musicplayer.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.hilt.navigation.compose.hiltViewModel
import com.musicplayer.app.diagnostics.DiagnosticsScreen
import com.musicplayer.app.diagnostics.DiagnosticsViewModel
import com.musicplayer.core.designsystem.theme.ArcticTheme
import dagger.hilt.android.AndroidEntryPoint

/** F1: abre a tela técnica de diagnóstico. A navegação e as telas finais começam na F2. */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val vm: DiagnosticsViewModel = hiltViewModel()
            val state by vm.state.collectAsStateWithLifecycle()
            ArcticTheme(themeMode = state.themeMode) {
                DiagnosticsScreen(state = state, actions = vm)
            }
        }
    }
}
