package android.content
import android.net.Uri
import java.awt.Desktop
import java.net.URI

class ActivityNotFoundException(message:String):RuntimeException(message)
class ComponentName(val context:Context,val type:Class<*>)
class Intent(var action:String?=null,var data:Uri?=null) {
    constructor(context:Context,type:Class<*>):this() { component=ComponentName(context,type) }
    var component:ComponentName?=null
    var type:String?=null
    var flags=0
    private val extras=mutableMapOf<String,Any>()
    fun setType(mime:String?)=apply{type=mime}
    fun setAction(value:String?)=apply{action=value}
    fun setDataAndType(uri:Uri?,mime:String?)=apply { data=uri;type=mime }
    fun addFlags(value:Int)=apply { flags=flags or value }
    fun putExtra(key:String,value:Any)=apply { extras[key]=value }
    fun getStringExtra(key:String)=extras[key] as? String
    fun resolveActivity(manager:android.content.pm.PackageManager):ComponentName?=null
    internal fun open(context:Context) {
        try {
            when(action) {
                ACTION_SEND -> {
                    val text=getStringExtra(EXTRA_TEXT)
                    if(text!=null)java.awt.Toolkit.getDefaultToolkit().systemClipboard.setContents(java.awt.datatransfer.StringSelection(text),null)
                    else {
                        val uri=extras[EXTRA_STREAM] as? Uri ?: error("No shared recording")
                        val file=context.contentResolver.readableFile(uri) ?: error("Recording not accessible")
                        Desktop.getDesktop().open(file.parentFile)
                    }
                }
                ACTION_OPEN_DOCUMENT_TREE -> { context.musicRoot.mkdirs(); Desktop.getDesktop().open(context.musicRoot) }
                android.provider.Settings.ACTION_BLUETOOTH_SETTINGS -> Desktop.getDesktop().browse(URI("ms-settings:sound"))
                ACTION_VIEW -> {
                    val target=data?.toString() ?: error("Missing URI")
                    if(target=="content://com.android.externalstorage.documents/document/primary%3AMusic%2FGroovio") {
                        context.musicRoot.mkdirs();Desktop.getDesktop().open(context.musicRoot)
                    } else {
                        val url=URI(target)
                        require(url.scheme in setOf("https","http") && url.host!=null && url.userInfo==null)
                        Desktop.getDesktop().browse(url)
                    }
                }
                else -> throw ActivityNotFoundException("Windows does not support this Android action: $action")
            }
        } catch(e:Exception) { throw ActivityNotFoundException(e.message ?: "Cannot open Windows action") }
    }
    companion object {
        const val ACTION_VIEW="android.intent.action.VIEW"
        const val ACTION_SEND="android.intent.action.SEND"
        const val ACTION_OPEN_DOCUMENT_TREE="android.intent.action.OPEN_DOCUMENT_TREE"
        fun createChooser(intent:Intent,title:CharSequence?)=intent
        const val EXTRA_STREAM="android.intent.extra.STREAM"
        const val EXTRA_TEXT="android.intent.extra.TEXT"
        const val FLAG_GRANT_READ_URI_PERMISSION=1
        const val FLAG_ACTIVITY_NEW_TASK=0x10000000
    }
}
