package android.provider
import android.net.Uri

object OpenableColumns { const val DISPLAY_NAME="_display_name"; const val SIZE="_size" }
object MediaStore {
    const val INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH="android.media.action.MEDIA_PLAY_FROM_SEARCH"
    object MediaColumns {
        const val SIZE="_size";const val DISPLAY_NAME="_display_name";const val MIME_TYPE="mime_type"
        const val RELATIVE_PATH="relative_path";const val IS_PENDING="is_pending"
    }
    object Downloads { val EXTERNAL_CONTENT_URI=Uri.parse("content://groovio.windows.downloads/files") }
    object Audio { object Media {
        val EXTERNAL_CONTENT_URI=Uri.parse("content://groovio.windows.music/audio")
        const val _ID="_id";const val DISPLAY_NAME="_display_name";const val TITLE="title";const val ARTIST="artist"
    } }
}
object DocumentsContract {
    const val EXTRA_INITIAL_URI="android.provider.extra.INITIAL_URI"
    object Document { const val MIME_TYPE_DIR="vnd.android.document/directory" }
    fun buildDocumentUri(authority:String,documentId:String)=Uri.parse("content://$authority/document/"+java.net.URLEncoder.encode(documentId,Charsets.UTF_8))
}
object Settings {
    const val ACTION_BLUETOOTH_SETTINGS="android.settings.BLUETOOTH_SETTINGS"
    const val ACTION_MANAGE_UNKNOWN_APP_SOURCES="android.settings.MANAGE_UNKNOWN_APP_SOURCES"
}
