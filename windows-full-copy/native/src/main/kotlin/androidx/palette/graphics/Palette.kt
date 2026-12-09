package androidx.palette.graphics
import android.graphics.Bitmap

/** Desktop color quantization used by the original artwork tint animation. */
class Palette private constructor(val darkVibrantSwatch:Swatch?,val vibrantSwatch:Swatch?,val dominantSwatch:Swatch?) {
    data class Swatch(val rgb:Int)
    class Builder(private val bitmap:Bitmap) {
        private var count=16
        fun maximumColorCount(value:Int)=apply { count=value.coerceIn(1,256) }
        fun generate():Palette {
            val bins=mutableMapOf<Int,Int>()
            val image=bitmap.image
            for(y in 0 until image.height step maxOf(1,image.height/64)) for(x in 0 until image.width step maxOf(1,image.width/64)) {
                val rgb=image.getRGB(x,y)
                if(rgb ushr 24 <128)continue
                val r=(rgb ushr 16 and 255)/32;val g=(rgb ushr 8 and 255)/32;val b=(rgb and 255)/32
                val key=(r shl 6) or (g shl 3) or b
                bins[key]=(bins[key]?:0)+1
            }
            val ranked=bins.entries.sortedByDescending{it.value}.take(count).map { e ->
                val r=(e.key shr 6 and 7)*32+16;val g=(e.key shr 3 and 7)*32+16;val b=(e.key and 7)*32+16
                val hsb=java.awt.Color.RGBtoHSB(r,g,b,null)
                Triple(Swatch(0xff000000.toInt() or (r shl 16) or (g shl 8) or b),hsb,e.value)
            }
            return Palette(ranked.firstOrNull{it.second[1]>=.45f && it.second[2] in .18f.. .55f}?.first,
                ranked.firstOrNull{it.second[1]>=.45f && it.second[2]>.45f}?.first,ranked.firstOrNull()?.first)
        }
    }
    companion object{fun from(bitmap:Bitmap)=Builder(bitmap)}
}
