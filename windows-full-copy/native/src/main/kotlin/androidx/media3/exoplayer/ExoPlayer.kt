package androidx.media3.exoplayer

import android.content.Context
import androidx.media3.common.*
import androidx.media3.common.Player.Companion.STATE_IDLE
import androidx.media3.common.Player.Companion.STATE_BUFFERING
import androidx.media3.common.Player.Companion.STATE_READY
import androidx.media3.common.Player.Companion.STATE_ENDED
import androidx.media3.datasource.*
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.groovio.windowsfull.AsyncWindowsAudioEngine
import com.groovio.windowsfull.ResolvedRecording
import java.util.concurrent.ScheduledThreadPoolExecutor
import kotlinx.coroutines.*
import java.io.File
import javax.swing.SwingUtilities
import javax.swing.Timer

/** Runs the original service's queue and callbacks against native audio output.
 * All queue mutations and listener callbacks are on the Swing/Compose event thread.
 * Resolver work is off that thread. A superseded request cannot start audio.
 */
class ExoPlayer private constructor(private val context:Context,private val resolveRecording:(String)->ResolvedRecording,
    private val dummyOutput:Boolean):Player {
    class Builder(private val context:Context) {
        private var source=DefaultMediaSourceFactory(DefaultHttpDataSource.Factory())
        private var dummy=System.getProperty("groovio.smokeAudio")=="true"
        fun setMediaSourceFactory(v:DefaultMediaSourceFactory)=apply{source=v}
        fun setAudioAttributes(v:AudioAttributes,handleFocus:Boolean)=this
        fun setHandleAudioBecomingNoisy(v:Boolean)=this
        internal fun testAudioOutput()=apply{dummy=true}
        fun build()=ExoPlayer(context,{ uri -> val spec=source.resolve(DataSpec(android.net.Uri.parse(uri)));ResolvedRecording(spec.uri.toString(),spec.httpRequestHeaders) },dummy)
    }
    companion object {
        fun direct(context:Context,dummyOutput:Boolean=System.getProperty("groovio.smokeAudio")=="true",resolve:(String)->ResolvedRecording):ExoPlayer =
            ExoPlayer(context,resolve,dummyOutput)
    }
    private val items=mutableListOf<MediaItem>()
    private var index=-1
    private var shuffleOrder=emptyList<Int>()
    private var pendingPosition=0L
    private var seekPending=false
    private var prepared=false
    private var ready=false
    private var released=false
    private var revision=0L
    private val audioWorker=ScheduledThreadPoolExecutor(1){task->Thread(task,"groovio-vlc-output").apply{isDaemon=true}}.apply{
        removeOnCancelPolicy=true
        setExecuteExistingDelayedTasksAfterShutdownPolicy(false)
    }
    private var engine:AsyncWindowsAudioEngine?=null
    private var resolving:Job?=null
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
    private val listeners=linkedSetOf<Player.Listener>()
    private var state=STATE_IDLE
    private var playing=false
    private var error:PlaybackException?=null
    private var length=C.TIME_UNSET
    private var position=0L
    private var rate=1f
    private var wants=false
    private val timer=Timer(100){poll()}.apply{start()}
    val audioSessionId=android.media.audiofx.WindowsAudioSessions.register(this)
    private var effectBands:List<Int>?=null
    private var normalisation=false
    private var videoCanvas:java.awt.Canvas?=null
    private var firstFrame=false
    fun attachVideoSurface(canvas:java.awt.Canvas){videoCanvas=canvas}
    fun setSessionEqualizer(bands:List<Int>?){effectBands=bands;engine?.equalizer(bands!=null,bands?:emptyList())}
    fun setSessionNormalisation(value:Boolean){normalisation=value}
    var trackSelectionParameters=TrackSelectionParameters()
    override val mediaMetadata get()=currentMediaItem?.mediaMetadata ?: MediaMetadata()
    override val mediaItemCount get()=items.size
    override val currentMediaItem get()=items.getOrNull(index)
    override val currentMediaItemIndex get()=index
    override val currentTimeline get()=Timeline(items.indices.toList(),shuffleOrder)
    override val nextMediaItemIndex get()=currentTimeline.getNextWindowIndex(index,if(repeatMode==Player.REPEAT_MODE_ALL)repeatMode else Player.REPEAT_MODE_OFF,shuffleModeEnabled)
    override val previousMediaItemIndex get():Int {
        val order=if(shuffleModeEnabled)shuffleOrder else items.indices.toList()
        val at=order.indexOf(index);if(at<0)return C.INDEX_UNSET
        return order.getOrNull(at-1) ?: if(repeatMode==Player.REPEAT_MODE_ALL)order.last() else C.INDEX_UNSET
    }
    override val currentTracks get()=Tracks() // Unknown codec/bitrate: never fabricate a label.
    override val isPlaying get()=playing
    override val playbackState get()=state
    override val currentPosition get()=if(seekPending || engine==null)pendingPosition else position
    override val duration get()=length
    override val playerError get()=error
    override var playWhenReady:Boolean
        get()=wants
        set(value){if(value)play() else pause()}
    private var userGain=1f
    fun setUserGain(v:Float){userGain=v.coerceIn(0f,1f);engine?.gain((volume*userGain*100).toInt())}
    override var volume:Float=1f
        set(v){val next=v.coerceIn(0f,1f);if(field!=next){field=next;engine?.gain((field*userGain*100).toInt())}}
    override var shuffleModeEnabled=false
        set(v){if(field!=v){field=v;reorder();emit(Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED)}}
    override var repeatMode=Player.REPEAT_MODE_OFF
        set(v){require(v in 0..2);if(field!=v){field=v;emit(Player.EVENT_REPEAT_MODE_CHANGED)}}
    private fun onThread(){check(SwingUtilities.isEventDispatchThread());check(!released)}
    private fun emit(vararg events:Int){val event=Player.Events(events.toSet());listeners.toList().forEach{it.onEvents(this,event)}}
    private fun setState(v:Int){if(state!=v){state=v;listeners.toList().forEach{it.onPlaybackStateChanged(v)};emit(Player.EVENT_PLAYBACK_STATE_CHANGED)}}
    private fun setPlaying(v:Boolean){if(playing!=v){playing=v;emit(Player.EVENT_IS_PLAYING_CHANGED)}}
    private fun reorder(){shuffleOrder=items.indices.toList().shuffled().let { order->if(index in order)listOf(index)+order.filter{it!=index} else order }}
    private fun clearOutput() {
        revision++;resolving?.cancel();resolving=null
        engine?.close();engine=null;ready=false;seekPending=false;firstFrame=false
        setPlaying(false)
    }
    private fun transition(old:Player.PositionInfo,reason:Int) {
        listeners.toList().forEach{it.onPositionDiscontinuity(old,Player.PositionInfo(currentMediaItem,currentPosition),reason)}
        listeners.toList().forEach{it.onMediaItemTransition(currentMediaItem,reason)}
        emit(Player.EVENT_MEDIA_ITEM_TRANSITION,Player.EVENT_MEDIA_METADATA_CHANGED,Player.EVENT_POSITION_DISCONTINUITY)
    }
    override fun getMediaItemAt(index:Int)=items[index]
    override fun setMediaItems(items:List<MediaItem>,startIndex:Int,startPositionMs:Long) {
        onThread();val old=Player.PositionInfo(currentMediaItem,currentPosition)
        clearOutput();this.items.clear();this.items.addAll(items)
        index=if(items.isEmpty())-1 else startIndex.coerceIn(items.indices)
        pendingPosition=startPositionMs.coerceAtLeast(0);length=C.TIME_UNSET;error=null;prepared=false
        reorder();setState(STATE_IDLE);transition(old,Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED)
        emit(Player.EVENT_TIMELINE_CHANGED)
    }
    override fun addMediaItem(index:Int,item:MediaItem) {
        onThread();require(index in 0..items.size)
        items.add(index,item)
        if(this.index<0){this.index=0;pendingPosition=0;transition(Player.PositionInfo(null,0),Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED)}
        else if(index<=this.index)this.index++
        reorder();emit(Player.EVENT_TIMELINE_CHANGED)
    }
    override fun moveMediaItem(from:Int,to:Int) {
        onThread();require(from in items.indices && to in items.indices)
        val active=index
        items.add(to,items.removeAt(from))
        index=when{active==from->to;from<active && active<=to->active-1;to<=active && active<from->active+1;else->active}
        reorder();emit(Player.EVENT_TIMELINE_CHANGED)
    }
    override fun removeMediaItem(index:Int) {
        onThread();require(index in items.indices)
        if(index!=this.index){items.removeAt(index);if(index<this.index)this.index--;reorder();emit(Player.EVENT_TIMELINE_CHANGED);return}
        val old=Player.PositionInfo(currentMediaItem,currentPosition);clearOutput();items.removeAt(index)
        this.index=if(items.isEmpty())-1 else index.coerceAtMost(items.lastIndex)
        pendingPosition=0;length=C.TIME_UNSET;prepared=false;reorder();setState(STATE_IDLE)
        transition(old,Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED);emit(Player.EVENT_TIMELINE_CHANGED)
        if(wants && items.isNotEmpty())prepare()
    }
    override fun seekTo(ms:Long) {
        onThread();val old=Player.PositionInfo(currentMediaItem,currentPosition)
        pendingPosition=ms.coerceAtLeast(0).let{if(length>0)it.coerceAtMost(length)else it}
        if(engine!=null){seekPending=true;engine?.seek(pendingPosition)}
        listeners.toList().forEach{it.onPositionDiscontinuity(old,Player.PositionInfo(currentMediaItem,pendingPosition),Player.MEDIA_ITEM_TRANSITION_REASON_SEEK)}
        emit(Player.EVENT_POSITION_DISCONTINUITY)
    }
    override fun seekToDefaultPosition(index:Int) {
        onThread();if(index !in items.indices)return
        if(index==this.index && state!=STATE_ENDED){seekTo(0);return}
        changeItem(index,Player.MEDIA_ITEM_TRANSITION_REASON_SEEK)
    }
    private fun changeItem(next:Int,reason:Int) {
        val old=Player.PositionInfo(currentMediaItem,currentPosition);clearOutput()
        index=next;pendingPosition=0;length=C.TIME_UNSET;prepared=false;error=null;setState(STATE_IDLE)
        transition(old,reason)
        if(wants)prepare()
    }
    override fun setPlaybackSpeed(speed:Float){onThread();rate=speed.coerceIn(.5f,2f);engine?.speed(rate)}
    override fun prepare() {
        onThread();if(currentMediaItem==null)return
        prepared=true;error=null
        if(wants && resolving?.isActive!=true && engine==null && (C.TRACK_TYPE_AUDIO !in trackSelectionParameters.disabled || videoCanvas?.isDisplayable==true))start()
    }
    override fun play() {
        onThread();wants=true
        if(currentMediaItem==null)return
        if(state==STATE_ENDED){pendingPosition=0;clearOutput();setState(STATE_IDLE)}
        prepared=true
        if(engine!=null){engine?.resume();return}
        if(resolving?.isActive!=true && (C.TRACK_TYPE_AUDIO !in trackSelectionParameters.disabled || videoCanvas?.isDisplayable==true))start()
    }
    override fun pause() {
        onThread();wants=false;engine?.pause();setPlaying(false)
    }
    override fun stop() {
        onThread();val saved=currentPosition;clearOutput();pendingPosition=saved;prepared=false;setState(STATE_IDLE)
    }
    private fun start() {
        val item=currentMediaItem ?: return
        val request=++revision
        setState(STATE_BUFFERING)
        resolving=scope.launch {
            try {
                val uri=item.localConfiguration?.uri ?: error("Recording has no URI")
                val recording=withContext(Dispatchers.IO){resolveRecording(uri.toString())}
                val resolvedUri=android.net.Uri.parse(recording.location)
                if(request!=revision || !wants || released){if(request==revision)setState(STATE_IDLE);return@launch}
                val video=C.TRACK_TYPE_AUDIO in trackSelectionParameters.disabled
                val canvas=if(video)checkNotNull(videoCanvas?.takeIf{it.isDisplayable}){"Video surface unavailable"}else null
                val next=AsyncWindowsAudioEngine(audioWorker,dummyOutput,canvas)
                engine=next
                val local=when(resolvedUri.scheme){
                    "file"->File(java.net.URI(resolvedUri.toString()))
                    "content"->context.contentResolver.readableFile(resolvedUri) ?: error("Local music grant is unavailable")
                    else->null
                }
                if(local!=null)next.openFile(local,normalisation)
                else next.openStream(recording.location,normalisation,recording.headers)
                effectBands?.let{next.equalizer(true,it)}
                seekPending=pendingPosition>0
                next.gain((volume*userGain*100).toInt());next.speed(rate)
            } catch(e:CancellationException){throw e}
            catch(e:Exception){if(request==revision && !released)fail(e)}
            finally{if(request==revision)resolving=null}
        }
    }
    private fun fail(cause:Throwable) {
        val saved=currentPosition
        val code=when(cause){
            is java.net.SocketTimeoutException -> PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT
            is java.net.ConnectException, is java.net.UnknownHostException -> PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED
            is HttpDataSource.InvalidResponseCodeException -> PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS
            is java.io.IOException -> PlaybackException.ERROR_CODE_IO_UNSPECIFIED
            else -> PlaybackException.ERROR_CODE_DECODING_FAILED
        }
        clearOutput();pendingPosition=saved;error=PlaybackException(cause.message ?: "Native playback failed",cause,code)
        setState(STATE_IDLE);val failure=error!!
        listeners.toList().forEach{it.onPlayerError(failure)}
        emit(Player.EVENT_PLAYER_ERROR)
    }
    private fun poll() {
        if(released)return
        val output=engine ?: run { if(wants && prepared && error==null && resolving?.isActive!=true && C.TRACK_TYPE_AUDIO in trackSelectionParameters.disabled && videoCanvas?.isDisplayable==true && currentMediaItem!=null)start();return }
        if(output.failed){fail(output.failure ?: java.io.IOException("VLC could not decode recording"));return}
        if(output.ended) {
            if(repeatMode==Player.REPEAT_MODE_ONE && wants){changeItem(index,Player.MEDIA_ITEM_TRANSITION_REASON_AUTO);return}
            if(hasNextMediaItem() && wants){changeItem(nextMediaItemIndex,Player.MEDIA_ITEM_TRANSITION_REASON_AUTO);return}
            pendingPosition=length.coerceAtLeast(0);clearOutput();setState(STATE_ENDED);return
        }
        val now=output.snapshot();position=now.positionMs;length=now.durationMs ?: C.TIME_UNSET
        if(now.playing && !wants)output.pause()
        if(seekPending && now.seekable){output.seek(pendingPosition);seekPending=false}
        if(now.playing && !ready){ready=true;setState(STATE_READY)}
        if(now.playing && videoCanvas!=null && !firstFrame){firstFrame=true;listeners.toList().forEach{it.onRenderedFirstFrame()}}
        setPlaying(now.playing && wants)
    }
    override fun addListener(listener:Player.Listener){onThread();listeners.add(listener)}
    override fun removeListener(listener:Player.Listener){listeners.remove(listener)}
    override fun release(){if(released)return;onThread();timer.stop();listeners.clear();clearOutput();scope.cancel();audioWorker.shutdown();android.media.audiofx.WindowsAudioSessions.unregister(audioSessionId);released=true}
}
