package android.widget
import android.app.PendingIntent
import android.graphics.Bitmap
class RemoteViews(packageName:String,layout:Int){
    fun setTextViewText(id:Int,value:CharSequence?){}
    fun setImageViewResource(id:Int,value:Int){}
    fun setContentDescription(id:Int,value:CharSequence?){}
    fun setImageViewBitmap(id:Int,bitmap:Bitmap){}
    fun setOnClickPendingIntent(id:Int,intent:PendingIntent){}
}
