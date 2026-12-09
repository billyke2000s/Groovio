package androidx.media3.datasource
import android.net.Uri
import android.content.Context
import java.io.IOException

data class DataSpec(val uri:Uri,val httpRequestHeaders:Map<String,String> = emptyMap(),val key:String?=null) {
    fun withUri(v:Uri)=copy(uri=v)
    fun buildUpon()=Builder(this)
    class Builder(private var value:DataSpec){
        fun setUri(v:Uri)=apply{value=value.copy(uri=v)}
        fun setHttpRequestHeaders(v:Map<String,String>)=apply{value=value.copy(httpRequestHeaders=v)}
        fun setKey(v:String?)=apply{value=value.copy(key=v)}
        fun build()=value
    }
}
interface DataSource { interface Factory { fun resolve(spec:DataSpec):DataSpec } }
class DefaultHttpDataSource {
    class Factory:DataSource.Factory {
        private var headers=emptyMap<String,String>()
        fun setAllowCrossProtocolRedirects(value:Boolean)=this
        fun setConnectTimeoutMs(value:Int)=this
        fun setReadTimeoutMs(value:Int)=this
        fun setDefaultRequestProperties(value:Map<String,String>)=apply{headers=value.toMap()}
        override fun resolve(spec:DataSpec)=spec.copy(httpRequestHeaders=headers+spec.httpRequestHeaders)
    }
}
class DefaultDataSource {
    class Factory(context:Context,private val upstream:DataSource.Factory):DataSource.Factory {
        override fun resolve(spec:DataSpec)=upstream.resolve(spec)
    }
}
class ResolvingDataSource {
    class Factory(private val upstream:DataSource.Factory,private val resolver:(DataSpec)->DataSpec):DataSource.Factory {
        override fun resolve(spec:DataSpec)=upstream.resolve(resolver(spec))
    }
}
class HttpDataSource {
    class InvalidResponseCodeException(val responseCode:Int):IOException("HTTP $responseCode")
}
