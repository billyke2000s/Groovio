package android.graphics

import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO

class Bitmap(val image:BufferedImage) {
    val width get()=image.width
    val height get()=image.height
    internal val composeImage:androidx.compose.ui.graphics.ImageBitmap by lazy {
        // Convert pixel data directly instead of compressing PNG and decoding it again.
        androidx.compose.ui.graphics.toDesktopBitmap(image)
    }
    fun encoded():ByteArray=ByteArrayOutputStream().use { ImageIO.write(image,"png",it);it.toByteArray() }
}
object BitmapFactory {
    class Options {
        var inJustDecodeBounds=false
        var outWidth=0
        var outHeight=0
        var inSampleSize=1
    }
    fun decodeByteArray(data:ByteArray,offset:Int,length:Int,options:Options=Options()):Bitmap? {
        if(length<=0 || length>24*1024*1024)return null
        return runCatching {
            ImageIO.createImageInputStream(ByteArrayInputStream(data,offset,length)).use { input ->
                val readers=ImageIO.getImageReaders(input)
                if(!readers.hasNext())return null
                val reader=readers.next()
                try {
                    reader.input=input
                    options.outWidth=reader.getWidth(0);options.outHeight=reader.getHeight(0)
                    if(options.inJustDecodeBounds)return null
                    require(options.outWidth>0 && options.outHeight>0 && options.outWidth.toLong()*options.outHeight<=80_000_000)
                    val param=reader.defaultReadParam
                    val sample=options.inSampleSize.coerceAtLeast(1)
                    param.setSourceSubsampling(sample,sample,0,0)
                    Bitmap(reader.read(0,param))
                }finally{reader.dispose()}
            }
        }.getOrNull()
    }
}
