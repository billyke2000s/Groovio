package android.webkit
import android.content.Context
import android.graphics.Bitmap
import javax.swing.JPanel
import javax.swing.JLabel
import java.awt.BorderLayout

/** Embedded Android Google login is not supported on Windows. Never collect browser cookies. */
class WebView(context:Context):JPanel(BorderLayout()) {
    class Settings {
        var javaScriptEnabled=false
        var domStorageEnabled=false
        var userAgentString="Groovio Windows"
    }
    val settings=Settings()
    var webViewClient:WebViewClient?=null
    fun loadUrl(url:String){
        removeAll()
        add(JLabel("<html>Embedded account sign-in is not available on Windows yet.<br>Go back to continue signed out.</html>",JLabel.CENTER),BorderLayout.CENTER)
        revalidate();repaint()
    }
    fun stopLoading(){}
    fun destroy(){removeAll()}
}
open class WebViewClient {
    open fun onPageStarted(view:WebView?,url:String?,favicon:Bitmap?){}
    open fun onPageFinished(view:WebView?,url:String?){}
}
class CookieManager private constructor(){
    fun setAcceptCookie(value:Boolean){}
    fun getCookie(url:String):String?=null
    fun removeAllCookies(callback:((Boolean)->Unit)?){callback?.invoke(false)}
    fun flush(){}
    companion object{private val manager=CookieManager();fun getInstance()=manager}
}
class WebStorage private constructor(){
    fun deleteAllData(){}
    companion object{private val storage=WebStorage();fun getInstance()=storage}
}
