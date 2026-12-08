package com.groovio.app.ui.player
import android.graphics.BitmapFactory
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Decodes embedded artwork off the main thread, downsampled to about [targetPx]. */
@Composable
fun rememberArtwork(data: ByteArray?, targetPx: Int): ImageBitmap? {
    var bitmap by remember(data, targetPx) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(data, targetPx) {
        bitmap = if (data == null) null
        else withContext(Dispatchers.Default) { decodeSampled(data, targetPx) }
    }
    return bitmap
}

private fun decodeSampled(bytes: ByteArray, targetPx: Int): ImageBitmap? = try {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    var sample = 1
    while (bounds.outWidth / (sample * 2) >= targetPx && bounds.outHeight / (sample * 2) >= targetPx) {
        sample *= 2
    }
    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)?.asImageBitmap()
} catch (_: Throwable) {
    // Corrupt or huge artwork must never crash playback UI.
    null
}

