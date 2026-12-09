package com.groovio.windowsfull

import uk.co.caprica.vlcj.factory.MediaPlayerFactory
import uk.co.caprica.vlcj.player.base.MediaPlayer
import uk.co.caprica.vlcj.player.base.MediaPlayerEventAdapter
import java.io.File
import java.net.URI

/** Native decoding/output only; queue, library, recommendations and UI belong to the original app. */
internal class WindowsAudioEngine(dummyOutput:Boolean=false,private val canvas:java.awt.Canvas?=null):AutoCloseable {
    init {
        val packaged=System.getProperty("jpackage.app-path")?.let { File(it).parentFile }?.resolve("app/vlc")
        val path=listOfNotNull(System.getenv("GROOVIO_VLC_DIR")?.let(::File),packaged)
            .firstOrNull { File(it,"libvlc.dll").isFile && File(it,"plugins").isDirectory }
            ?: error("Windows VLC runtime missing")
        System.setProperty("jna.library.path",path.absolutePath)
    }
    private val factory=MediaPlayerFactory(*when{canvas!=null->arrayOf("--no-audio");dummyOutput->arrayOf("--no-video","--aout=dummy");else->arrayOf("--no-video")})
    private val player=if(canvas!=null)factory.mediaPlayers().newEmbeddedMediaPlayer().apply{
        videoSurface().set(factory.videoSurfaces().newVideoSurface(canvas))
    }else factory.mediaPlayers().newMediaPlayer()
    private val eq=factory.equalizer().newEqualizer()
    private var closed=false
    @Volatile var ended=false;private set
    @Volatile var failed=false;private set
    init { player.events().addMediaPlayerEventListener(object:MediaPlayerEventAdapter(){
        override fun finished(mediaPlayer:MediaPlayer){ended=true}
        override fun error(mediaPlayer:MediaPlayer){failed=true}
    }) }
    data class Snapshot(val playing:Boolean,val positionMs:Long,val durationMs:Long?,val seekable:Boolean)
    @Synchronized fun openFile(file:File,normalise:Boolean=false) {
        check(!closed);require(file.isFile) {"Local recording is missing"}
        open(file.absolutePath,normalise)
    }
    @Synchronized fun openStream(url:String,normalise:Boolean=false,headers:Map<String,String> = emptyMap()) {
        check(!closed)
        val uri=URI(url)
        require(uri.scheme=="https" && uri.host!=null && uri.userInfo==null) {"Expected an HTTPS recording URL"}
        open(url,normalise,headers)
    }
    private fun open(source:String,normalise:Boolean,headers:Map<String,String> = emptyMap()) {
        player.controls().stop()
        ended=false;failed=false
        val options=mutableListOf(if(canvas!=null)":no-audio" else ":no-video")
        if(normalise && canvas==null)options.add(":audio-filter=normvol")
        for((key,value) in headers){
            require(value.none{it=='\r'||it=='\n'||it=='\u0000'})
            when(key.lowercase(java.util.Locale.ROOT)){
                "user-agent"->options.add(":http-user-agent=$value")
                "referer"->options.add(":http-referrer=$value")
                else->throw java.io.IOException("Stream requires an unsupported request header")
            }
        }
        check(player.media().play(source,*options.toTypedArray())) {"Audio engine rejected recording"}
    }
    @Synchronized fun snapshot():Snapshot {
        check(!closed)
        return Snapshot(player.status().isPlaying,player.status().time().coerceAtLeast(0),
            player.status().length().takeIf { it>0 },player.status().isSeekable)
    }
    @Synchronized fun pause(){check(!closed);player.controls().setPause(true)}
    @Synchronized fun resume(){check(!closed);player.controls().setPause(false)}
    @Synchronized fun stop(){check(!closed);player.controls().stop()}
    @Synchronized fun seek(ms:Long){check(!closed);if(player.status().isSeekable)player.controls().setTime(ms.coerceAtLeast(0))}
    @Synchronized fun speed(rate:Float){check(!closed);player.controls().setRate(rate.coerceIn(0.5f,2f))}
    @Synchronized fun gain(volume:Int){check(!closed);player.audio().setVolume(volume.coerceIn(0,100))}
    @Synchronized fun equalizer(enabled:Boolean,bands:List<Int>) {
        check(!closed)
        val gains=List(5){bands.getOrElse(it){0}.coerceIn(-6,6)}
        for(i in 0 until 10) eq.setAmp(i,gains[i/2].toFloat())
        eq.setPreamp(-gains.max().coerceAtLeast(0).toFloat())
        player.audio().setEqualizer(if(enabled)eq else null)
    }
    @Synchronized override fun close(){if(!closed){closed=true;try{player.release()}finally{factory.release()}}}
}
