package com.groovio.app.ui.player

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import com.groovio.app.ui.theme.GroovioColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.URI
import java.security.MessageDigest
import javax.imageio.ImageIO
import org.jetbrains.skia.Image as SkiaImage
import okhttp3.OkHttpClient
import okhttp3.Request

internal data class DesktopArtPolicy(val directory: File, val offline: Boolean = false, val highDetail: Boolean = true)
internal val LocalDesktopArt = compositionLocalOf { DesktopArtPolicy(File(System.getProperty("java.io.tmpdir"), "groovio-art"), true, false) }
private val imageHttp = OkHttpClient.Builder().callTimeout(15, java.util.concurrent.TimeUnit.SECONDS).build()
private fun decode(data: ByteArray): ImageBitmap? = runCatching {
    if (data.size > 16 * 1024 * 1024) null else SkiaImage.makeFromEncoded(data).toComposeImageBitmap()
}.getOrNull()
@Composable
fun rememberArtwork(data: ByteArray?, targetPx: Int): ImageBitmap? {
    var result by remember(data, targetPx) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(data,targetPx) { result = withContext(Dispatchers.IO) { data?.let(::decode) } }
    return result
}
private fun fetch(url: String, policy: DesktopArtPolicy, detail: Boolean): ByteArray? {
    if (url.startsWith("file:")) return runCatching { File(URI(url)).takeIf { it.isFile && it.length() <= 16L*1024*1024 }?.readBytes() }.getOrNull()
    if (!url.startsWith("https://")) return null
    val dir = policy.directory.apply { mkdirs() }
    val key = MessageDigest.getInstance("SHA-256").digest(url.toByteArray()).joinToString("") { "%02x".format(it) }
    val existing = File(dir,"$key.png")
    if (existing.isFile && existing.length() <= 16L*1024*1024) return existing.readBytes()
    if (policy.offline) return null
    val requested = if (detail && policy.highDetail) ArtworkQuality.highResolutionUrl(url) else null
    for (candidate in listOfNotNull(requested,url).distinct()) {
        val data = runCatching {
            imageHttp.newCall(Request.Builder().url(candidate).build()).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val body = response.body ?: return@use null
                if (body.contentLength() > 16L*1024*1024) return@use null
                body.byteStream().use { it.readNBytes(16*1024*1024+1) }.takeIf { it.size <= 16*1024*1024 }
            }
        }.getOrNull() ?: continue
        val img = runCatching { ImageIO.read(data.inputStream()) }.getOrNull() ?: continue
        runCatching { ImageIO.write(img,"png",existing) }
        return data
    }
    return null
}
@Composable
fun GroovioArtwork(model: Any?, contentDescription: String?, modifier: Modifier = Modifier, contentScale: ContentScale = ContentScale.Fit, highDetail: Boolean = true) {
    val policy = LocalDesktopArt.current
    var bitmap by remember(model,policy,highDetail) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(model,policy,highDetail) {
        bitmap = withContext(Dispatchers.IO) { (model as? String)?.let { runCatching { fetch(it,policy,highDetail)?.let(::decode) }.getOrNull() } }
    }
    bitmap?.let { Image(it,contentDescription,modifier,contentScale = contentScale) }
}
@Composable
fun rememberArtworkTint(bitmap: ImageBitmap?, url: String?): Color {
    val policy = LocalDesktopArt.current
    var target by remember { mutableStateOf(GroovioColors.Surface) }
    LaunchedEffect(url,bitmap,policy) {
        target = withContext(Dispatchers.IO) {
            val image = url?.let { runCatching { fetch(it,policy,false)?.let { bytes -> ImageIO.read(bytes.inputStream()) } }.getOrNull() }
            if (image == null) GroovioColors.Surface else {
                var r=0L; var g=0L; var b=0L; var n=0L
                for (y in 0 until image.height step maxOf(1,image.height/16)) for (x in 0 until image.width step maxOf(1,image.width/16)) {
                    val v=image.getRGB(x,y); r+=(v shr 16 and 255); g+=(v shr 8 and 255); b+=(v and 255); n++
                }
                if (n==0L) GroovioColors.Surface else lerp(Color((r/n).toInt(),(g/n).toInt(),(b/n).toInt()),Color.Black,0.45f)
            }
        }
    }
    val animated by animateColorAsState(target,tween(600),label="artworkTint")
    return animated
}
@Composable
internal fun PlatformLyricsDialog(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) { Box(Modifier.fillMaxSize()) { content() } }
}
