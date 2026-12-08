package com.groovio.windowsfull

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.lifecycle.viewmodel.compose.viewModel
import com.groovio.app.GroovioApplication
import com.groovio.app.playback.PlayerViewModel
import com.groovio.app.ui.GroovioApp
import com.groovio.app.ui.home.HomeViewModel
import com.groovio.app.ui.library.LibraryViewModel
import com.groovio.app.ui.search.SearchViewModel
import com.groovio.app.ui.theme.GroovioTheme

/** The original application root, not a separate Windows navigation/UI implementation. */
fun main() {
    val app=GroovioApplication()
    app.onCreate()
    application {
        Window(onCloseRequest={app.close(); exitApplication()},title="Groovio") {
            CompositionLocalProvider(LocalContext provides app) {
                val player=viewModel { PlayerViewModel(app) }
                val search=viewModel { SearchViewModel(app) }
                val library=viewModel { LibraryViewModel(app) }
                val home=viewModel { HomeViewModel(app) }
                GroovioTheme { GroovioApp(player,search,library,home) }
            }
        }
    }
}
