package com.groovio.app.ui.player

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.groovio.app.ui.theme.GroovioColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Square artwork: embedded bytes first, then an online URL, else a neutral fallback.
 */
@Composable
fun ArtworkImage(bitmap: ImageBitmap?, url: String?, iconSize: Dp, modifier: Modifier = Modifier) {
    Box(modifier.background(GroovioColors.ArtworkFallback), contentAlignment = Alignment.Center) {
        if (bitmap == null && url != null) {
            GroovioArtwork(
                model = url,
                contentDescription = "Album artwork",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
                highDetail = iconSize >= 80.dp,
            )
        } else if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = "Album artwork",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Icon(
                Icons.Default.MusicNote,
                contentDescription = null,
                tint = GroovioColors.Accent,
                modifier = Modifier.size(iconSize),
            )
        }
    }
}
