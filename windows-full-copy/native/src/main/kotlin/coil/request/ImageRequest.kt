package coil.request
import android.content.Context
import android.graphics.Bitmap
class ImageRequest private constructor(val context:Context,val data:Any?,val size:Int) {
    class Builder(private val context:Context) {
        private var data:Any?=null
        private var size=1024
        fun data(value:Any?)=apply{data=value}
        fun size(value:Int)=apply{size=value.coerceIn(32,2048)}
        fun allowHardware(value:Boolean)=this
        fun build()=ImageRequest(context,data,size)
    }
}
sealed interface ImageResult
data class SuccessResult(val drawable:Bitmap):ImageResult
data class ErrorResult(val throwable:Throwable):ImageResult
