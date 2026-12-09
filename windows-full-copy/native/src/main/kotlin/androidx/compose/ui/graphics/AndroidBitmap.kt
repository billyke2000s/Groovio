package androidx.compose.ui.graphics
import android.graphics.Bitmap
import java.awt.image.BufferedImage

internal fun toDesktopBitmap(image:BufferedImage):ImageBitmap = image.toComposeImageBitmap()
fun Bitmap.asImageBitmap():ImageBitmap = composeImage
fun ImageBitmap.asAndroidBitmap():Bitmap {
    require(width.toLong()*height<=80_000_000)
    val pixels=IntArray(width*height)
    readPixels(pixels)
    val image=BufferedImage(width,height,BufferedImage.TYPE_INT_ARGB)
    image.setRGB(0,0,width,height,pixels,0,width)
    return Bitmap(image)
}
