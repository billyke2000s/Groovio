package androidx.media3.common
import android.net.Uri

data class MediaMetadata(val title:CharSequence?=null,val artist:CharSequence?=null,val artworkUri:Uri?=null,
    val albumArtist:CharSequence?=null,val artworkData:ByteArray?=null,val isBrowsable:Boolean?=null,val isPlayable:Boolean?=null,val mediaType:Int?=null) {
    class Builder(private var value:MediaMetadata=MediaMetadata()) {
        fun setTitle(v:CharSequence?)=apply{value=value.copy(title=v)}
        fun setArtist(v:CharSequence?)=apply{value=value.copy(artist=v)}
        fun setArtworkUri(v:Uri?)=apply{value=value.copy(artworkUri=v)}
        fun setIsBrowsable(v:Boolean)=apply{value=value.copy(isBrowsable=v)}
        fun setIsPlayable(v:Boolean)=apply{value=value.copy(isPlayable=v)}
        fun setMediaType(v:Int)=apply{value=value.copy(mediaType=v)}
        fun build()=value
    }
    fun buildUpon()=Builder(this)
    companion object { const val MEDIA_TYPE_FOLDER_MIXED=1;const val MEDIA_TYPE_PLAYLIST=2;const val MEDIA_TYPE_FOLDER_PLAYLISTS=3;const val MEDIA_TYPE_MUSIC=4 }
}
data class MediaItem(val mediaId:String,val localConfiguration:LocalConfiguration?,val mediaMetadata:MediaMetadata,
    val requestMetadata:RequestMetadata=RequestMetadata()) {
    data class LocalConfiguration(val uri:Uri)
    data class RequestMetadata(val searchQuery:String?=null)
    class Builder {
        private var id=DEFAULT_MEDIA_ID
        private var uri:Uri?=null
        private var metadata=MediaMetadata()
        private var request=RequestMetadata()
        fun setMediaId(v:String)=apply{id=v}
        fun setUri(v:String?)=apply{uri=v?.let(Uri::parse)}
        fun setUri(v:Uri?)=apply{uri=v}
        fun setMediaMetadata(v:MediaMetadata)=apply{metadata=v}
        fun setRequestMetadata(v:RequestMetadata)=apply{request=v}
        fun build()=MediaItem(id,uri?.let(::LocalConfiguration),metadata,request)
    }
    fun buildUpon()=Builder().setMediaId(mediaId).setUri(localConfiguration?.uri).setMediaMetadata(mediaMetadata).setRequestMetadata(requestMetadata)
    companion object { const val DEFAULT_MEDIA_ID="";fun fromUri(uri:Uri)=Builder().setUri(uri).build() }
}
