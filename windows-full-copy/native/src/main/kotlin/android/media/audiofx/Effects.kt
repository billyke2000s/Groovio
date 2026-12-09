package android.media.audiofx
import androidx.media3.exoplayer.ExoPlayer
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

object WindowsAudioSessions {
    private val next=AtomicInteger(1)
    private val sessions=ConcurrentHashMap<Int,ExoPlayer>()
    fun register(player:ExoPlayer)=next.getAndIncrement().also{sessions[it]=player}
    fun unregister(id:Int){sessions.remove(id)}
    fun player(id:Int)=sessions[id]?:error("Audio session unavailable")
}
object AudioEffect {
    const val ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION="android.media.action.OPEN_AUDIO_EFFECT_CONTROL_SESSION"
    const val ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION="android.media.action.CLOSE_AUDIO_EFFECT_CONTROL_SESSION"
    const val EXTRA_AUDIO_SESSION="android.media.extra.AUDIO_SESSION"
    const val EXTRA_PACKAGE_NAME="android.media.extra.PACKAGE_NAME"
    const val EXTRA_CONTENT_TYPE="android.media.extra.CONTENT_TYPE"
    const val CONTENT_TYPE_MUSIC=0
}
class Equalizer(priority:Int,session:Int) {
    private val output=WindowsAudioSessions.player(session)
    private val levels=IntArray(5)
    val bandLevelRange=shortArrayOf(-1200,600)
    val numberOfBands:Short=5
    fun getCenterFreq(band:Short)=listOf(60,230,910,3600,14000)[band.toInt()]*1000
    fun setBandLevel(band:Short,level:Short){levels[band.toInt()]=level.toInt()/100;if(enabled)output.setSessionEqualizer(levels.toList())}
    var enabled=false
        set(value){field=value;output.setSessionEqualizer(if(value)levels.toList()else null)}
    fun release(){enabled=false}
}
/** VLC's levelling filter is selected at the next media open, not Android's compressor. */
class DynamicsProcessing(priority:Int,session:Int,config:Config) {
    private val output=WindowsAudioSessions.player(session)
    var enabled=false
        set(value){field=value;output.setSessionNormalisation(value)}
    fun setMbcBandAllChannelsTo(index:Int,band:MbcBand){}
    fun release(){enabled=false}
    class Config {
        class Builder(variant:Int,channels:Int,preEq:Boolean,preBands:Int,mbc:Boolean,mbcBands:Int,postEq:Boolean,postBands:Int,limiter:Boolean){fun build()=Config()}
    }
    class MbcBand(enabled:Boolean,cutoff:Float,attack:Float,release:Float,ratio:Float,threshold:Float,knee:Float,noiseGate:Float,expander:Float,preGain:Float,postGain:Float)
    companion object{const val VARIANT_FAVOR_FREQUENCY_RESOLUTION=0}
}
