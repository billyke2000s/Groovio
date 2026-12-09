package com.groovio.app.ui.home
import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toComposeImageBitmap
import com.groovio.desktop.WindowsBrand
import org.jetbrains.skia.Image as SkiaImage
@Composable
internal fun GroovioHomeMark(modifier: Modifier) {
    val image = remember {
        val out=java.io.ByteArrayOutputStream()
        javax.imageio.ImageIO.write(WindowsBrand.image(128),"png",out)
        SkiaImage.makeFromEncoded(out.toByteArray()).toComposeImageBitmap()
    }
    Image(image,"Groovio",modifier)
}
