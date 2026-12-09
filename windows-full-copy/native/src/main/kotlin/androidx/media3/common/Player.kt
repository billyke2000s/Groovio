package androidx.media3.common

object C {
    const val INDEX_UNSET=-1
    const val TIME_UNSET=-9223372036854775807L
    const val USAGE_MEDIA=1
    const val AUDIO_CONTENT_TYPE_MUSIC=2
    const val TRACK_TYPE_AUDIO=1
    const val TRACK_TYPE_VIDEO=2
}
class PlaybackException(message:String,cause:Throwable?,val errorCode:Int):Exception(message,cause) {
    companion object {
        const val ERROR_CODE_IO_UNSPECIFIED=2000
        const val ERROR_CODE_IO_NETWORK_CONNECTION_FAILED=2001
        const val ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT=2002
        const val ERROR_CODE_IO_BAD_HTTP_STATUS=2004
        const val ERROR_CODE_DECODING_FAILED=4003
    }
}
data class Format(val sampleMimeType:String?=null,val bitrate:Int=NO_VALUE,val averageBitrate:Int=NO_VALUE,val sampleRate:Int=NO_VALUE) {
    companion object { const val NO_VALUE=-1 }
}
class Tracks(val groups:List<Group> = emptyList()) {
    class Group(val type:Int,private val formats:List<Format>,private val selected:Set<Int>) {
        val length get()=formats.size
        val isSelected get()=selected.isNotEmpty()
        fun isTrackSelected(index:Int)=index in selected
        fun getTrackFormat(index:Int)=formats[index]
    }
}
class Timeline(private val natural:List<Int>,private val shuffled:List<Int>) {
    val isEmpty get()=natural.isEmpty()
    val windowCount get()=natural.size
    fun getNextWindowIndex(current:Int,repeat:Int,shuffle:Boolean):Int {
        val order=if(shuffle)shuffled else natural
        val at=order.indexOf(current)
        if(at<0)return C.INDEX_UNSET
        if(repeat==Player.REPEAT_MODE_ONE)return current
        return order.getOrNull(at+1) ?: if(repeat==Player.REPEAT_MODE_ALL)order.first() else C.INDEX_UNSET
    }
}
class AudioAttributes private constructor() {
    class Builder {
        fun setUsage(value:Int)=this
        fun setContentType(value:Int)=this
        fun build()=AudioAttributes()
    }
}
data class TrackSelectionParameters(val disabled:Set<Int> = emptySet()) {
    class Builder(private var types:Set<Int>){
        fun setTrackTypeDisabled(type:Int,disabled:Boolean)=apply{types=if(disabled)types+type else types-type}
        fun build()=TrackSelectionParameters(types)
    }
    fun buildUpon()=Builder(disabled)
}
interface Player {
    val mediaMetadata:MediaMetadata
    val mediaItemCount:Int
    val currentMediaItem:MediaItem?
    val currentMediaItemIndex:Int
    val nextMediaItemIndex:Int
    val previousMediaItemIndex:Int
    val currentTimeline:Timeline
    val currentTracks:Tracks
    val isPlaying:Boolean
    val playbackState:Int
    val currentPosition:Long
    val duration:Long
    val playerError:PlaybackException?
    var playWhenReady:Boolean
    var shuffleModeEnabled:Boolean
    var repeatMode:Int
    var volume:Float
    fun getMediaItemAt(index:Int):MediaItem
    fun hasNextMediaItem()=nextMediaItemIndex!=C.INDEX_UNSET
    fun hasPreviousMediaItem()=previousMediaItemIndex!=C.INDEX_UNSET
    fun setMediaItems(items:List<MediaItem>,startIndex:Int=0,startPositionMs:Long=0)
    fun setMediaItem(item:MediaItem)=setMediaItems(listOf(item))
    fun addMediaItem(index:Int,item:MediaItem)
    fun addMediaItem(item:MediaItem)=addMediaItem(mediaItemCount,item)
    fun addMediaItems(items:List<MediaItem>){items.forEach{addMediaItem(it)}}
    fun removeMediaItem(index:Int)
    fun moveMediaItem(from:Int,to:Int)
    fun seekTo(ms:Long)
    fun seekToDefaultPosition(index:Int=currentMediaItemIndex)
    fun seekToNextMediaItem(){if(hasNextMediaItem())seekToDefaultPosition(nextMediaItemIndex)}
    fun seekToPreviousMediaItem(){if(hasPreviousMediaItem())seekToDefaultPosition(previousMediaItemIndex)}
    fun seekToPrevious(){if(currentPosition>3000 || !hasPreviousMediaItem())seekTo(0) else seekToPreviousMediaItem()}
    fun setPlaybackSpeed(speed:Float)
    fun prepare()
    fun play()
    fun pause()
    fun stop()
    fun release()
    fun addListener(listener:Listener)
    fun removeListener(listener:Listener)
    data class PositionInfo(val mediaItem:MediaItem?,val positionMs:Long)
    class Events(private val values:Set<Int>){
        fun contains(value:Int)=value in values
        fun containsAny(vararg value:Int)=value.any{it in values}
    }
    interface Listener {
        fun onEvents(player:Player,events:Events){}
        fun onAudioSessionIdChanged(audioSessionId:Int){}
        fun onPlaybackStateChanged(state:Int){}
        fun onMediaItemTransition(mediaItem:MediaItem?,reason:Int){}
        fun onPositionDiscontinuity(oldPosition:PositionInfo,newPosition:PositionInfo,reason:Int){}
        fun onPlayerError(error:PlaybackException){}
        fun onRenderedFirstFrame(){}
    }
    companion object {
        const val STATE_IDLE=1;const val STATE_BUFFERING=2;const val STATE_READY=3;const val STATE_ENDED=4
        const val REPEAT_MODE_OFF=0;const val REPEAT_MODE_ONE=1;const val REPEAT_MODE_ALL=2
        const val MEDIA_ITEM_TRANSITION_REASON_AUTO=1
        const val MEDIA_ITEM_TRANSITION_REASON_SEEK=2
        const val MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED=3
        const val EVENT_TIMELINE_CHANGED=0;const val EVENT_MEDIA_ITEM_TRANSITION=1
        const val EVENT_MEDIA_METADATA_CHANGED=2;const val EVENT_IS_PLAYING_CHANGED=3
        const val EVENT_SHUFFLE_MODE_ENABLED_CHANGED=4;const val EVENT_REPEAT_MODE_CHANGED=5
        const val EVENT_POSITION_DISCONTINUITY=6;const val EVENT_PLAYBACK_STATE_CHANGED=7
        const val EVENT_PLAYER_ERROR=8
    }
}
