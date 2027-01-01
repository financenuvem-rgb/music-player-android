package com.musicplayer.app

import android.app.SearchManager
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.musicplayer.app.ui.AppScreen
import com.musicplayer.app.ui.LibraryViewModel
import com.musicplayer.core.designsystem.theme.ArcticTheme
import com.musicplayer.core.designsystem.theme.isDark
import com.musicplayer.core.playback.PlaybackConnection
import com.musicplayer.core.playback.PlaybackService
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Única Activity: as telas da F2 ficam em AppScreen; a tela técnica da F1 continua em Ajustes, Diagnóstico. */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject lateinit var playback: PlaybackConnection
    private val vm: LibraryViewModel by viewModels()

    private fun handle(intent: Intent?) {
        if (intent?.action == PlaybackService.ACTION_OPEN_PLAYER) vm.requestPlayer() else playFromVoice(intent)
    }

    /** "Ok Google, tocar X no app": espera a conexão com o serviço e repassa o texto. */
    private fun playFromVoice(intent: Intent?) {
        if (intent?.action != MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH) return
        val query = intent.getStringExtra(SearchManager.QUERY).orEmpty()
        lifecycleScope.launch {
            playback.state.first { it.connected }
            playback.playFromSearch(query)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) handle(intent)
        setContent {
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
