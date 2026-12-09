package android.appwidget
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews

/** Windows has no Android home-screen widget host. The original callback stays compiled. */
class AppWidgetManager private constructor() {
    fun getAppWidgetIds(component:ComponentName)=intArrayOf()
    fun updateAppWidget(ids:IntArray,views:RemoteViews){}
    companion object {fun getInstance(context:Context):AppWidgetManager?=null}
}
open class AppWidgetProvider {
    open fun onUpdate(context:Context,manager:AppWidgetManager,ids:IntArray){}
    open fun onReceive(context:Context,intent:Intent){}
    class PendingResult{fun finish(){}}
    fun goAsync()=PendingResult()
}
