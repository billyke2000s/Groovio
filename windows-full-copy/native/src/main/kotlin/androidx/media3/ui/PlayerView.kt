package androidx.media3.ui
import android.content.Context
import androidx.media3.exoplayer.ExoPlayer
import java.awt.Canvas
import java.awt.BorderLayout
import javax.swing.JPanel

object AspectRatioFrameLayout{const val RESIZE_MODE_FIT=0}
class PlayerView(context:Context):JPanel(BorderLayout()) {
    private val surface=Canvas().apply{background=java.awt.Color.BLACK}
    init{add(surface,BorderLayout.CENTER)}
    var useController=false
    var resizeMode=AspectRatioFrameLayout.RESIZE_MODE_FIT
    var player:ExoPlayer?=null
        set(value){if(field!==value){field=value;value?.attachVideoSurface(surface)}}
}
