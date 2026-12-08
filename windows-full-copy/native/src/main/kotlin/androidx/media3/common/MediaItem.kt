package androidx.media3.common
import android.net.Uri

/**
 * Windows representation of the original Media3 queue records. Preserves identifiers and metadata
 * so TrackMapping and LibraryRepository need no changes. This is NOT a Media3 playback engine.
 */
data class MediaMetadata(val title: CharSequence?,val artist: CharSequence?,val artworkUri: Uri?) {
    class Builder {
        private var title: CharSequence? = null
        private var artist: CharSequence? = null
        private var artwork: Uri? = null
        fun setTitle(v: CharSequence?) = apply { title=v }
        fun setArtist(v: CharSequence?) = apply { artist=v }
        fun setArtworkUri(v: Uri?) = apply { artwork=v }
        fun build() = MediaMetadata(title,artist,artwork)
    }
}
data class MediaItem(val mediaId: String,val localConfiguration: LocalConfiguration?,val mediaMetadata: MediaMetadata) {
    data class LocalConfiguration(val uri: Uri)
    class Builder {
        private var id=DEFAULT_MEDIA_ID
        private var uri: Uri?=null
        private var metadata=MediaMetadata.Builder().build()
        fun setMediaId(v:String)=apply { id=v }
        fun setUri(v:String?)=apply { uri=v?.let(Uri::parse) }
        fun setUri(v:Uri?)=apply { uri=v }
        fun setMediaMetadata(v:MediaMetadata)=apply { metadata=v }
        fun build()=MediaItem(id,uri?.let(::LocalConfiguration),metadata)
    }
    fun buildUpon()=Builder().setMediaId(mediaId).setUri(localConfiguration?.uri).setMediaMetadata(mediaMetadata)
    companion object { const val DEFAULT_MEDIA_ID = "" }
}
