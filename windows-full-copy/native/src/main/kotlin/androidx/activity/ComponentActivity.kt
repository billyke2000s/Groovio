package androidx.activity
import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.ContentResolver
import android.os.Bundle
import androidx.compose.runtime.Composable

/** Desktop host for the original Activity lifecycle and content callback. */
open class ComponentActivity:Context() {
    lateinit var application:Application
        private set
    fun attach(app:Application){check(!::application.isInitialized);application=app}
    override val applicationContext:Context get()=application
    override val contentResolver:ContentResolver get()=application.contentResolver
    var intent:Intent?=null
    internal var content:(@Composable ()->Unit)?=null
    open fun onCreate(savedInstanceState:Bundle?){}
    open fun onResume(){}
    open fun onNewIntent(intent:Intent){this.intent=intent}
}
data class SystemBarStyle(val color:Int) {
    companion object { fun dark(scrim:Int)=SystemBarStyle(scrim) }
}
// The Compose Desktop window has no Android status or navigation bars.
fun ComponentActivity.enableEdgeToEdge(statusBarStyle:SystemBarStyle,navigationBarStyle:SystemBarStyle)=Unit
