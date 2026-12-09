package android.media
import android.content.Context
class MediaRouter2 private constructor() {
    fun showSystemOutputSwitcher():Boolean = false // original fallback opens actual Windows sound settings
    companion object { fun getInstance(context:Context)=MediaRouter2() }
}
