package com.groovio.app.ui.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.groovio.app.GroovioApplication

/**
 * Network-aware cover art. Keep original URLs on mobile data unless explicitly opted in.
 * A missing high-res image retries the original; no fabricated sharpening/AI upscaling.
 */
@Composable
fun GroovioArtwork(
    model: Any?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Fit,
    highDetail: Boolean = true,
) {
    val app = LocalContext.current.applicationContext as GroovioApplication
    val wifi by app.connectivity.wifiConnected.collectAsStateWithLifecycle()
    val highMobile by app.settings.highResolutionMobileArtwork.collectAsStateWithLifecycle()
    val offlineOnly by app.settings.offlineOnly.collectAsStateWithLifecycle()
    val upgraded = remember(model, wifi, highMobile, highDetail, offlineOnly) {
        if (highDetail && !offlineOnly && (wifi || highMobile)) {
            (model as? String)?.let(ArtworkQuality::highResolutionUrl)
        } else null
    }
    var useOriginal by remember(model, upgraded) { mutableStateOf(false) }
    AsyncImage(
        model = if (useOriginal || upgraded == null) model else upgraded,
        contentDescription = contentDescription,
        contentScale = contentScale,
        modifier = modifier,
        onError = { if (!useOriginal && upgraded != null) useOriginal = true },
    )
}
