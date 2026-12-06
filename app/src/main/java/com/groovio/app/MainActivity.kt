package com.groovio.app

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.groovio.app.online.SpotifyLinks
import com.groovio.app.ui.GroovioApp
import com.groovio.app.ui.theme.GroovioTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        // Groovio is always dark, so keep light system-bar icons on a transparent bar.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) handleShare(intent)
        setContent { GroovioTheme { GroovioApp() } }
    }

    override fun onResume() {
        super.onResume()
        // Safety net: never leave a stale "Offline" banner after returning to the app.
        (application as GroovioApplication).connectivity.recheck()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleShare(intent)
    }

    /** "Share → Groovio" from Spotify or anywhere else: open it in Search. */
    private fun handleShare(intent: Intent?) {
        // "Play <song> on Groovio" (Assistant / Android Auto voice) opens it in Search.
        if (intent?.action == android.provider.MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH) {
            intent.getStringExtra(android.app.SearchManager.QUERY)?.takeIf { it.isNotBlank() }?.let {
                (application as GroovioApplication).sharedText.value = it.take(200)
            }
            return
        }
        if (intent?.action != Intent.ACTION_SEND || intent.type != "text/plain") return
        val text = intent.getStringExtra(Intent.EXTRA_TEXT)?.takeIf { it.isNotBlank() } ?: return
        (application as GroovioApplication).sharedText.value =
            SpotifyLinks.findLink(text) ?: text.take(200)
    }
}
