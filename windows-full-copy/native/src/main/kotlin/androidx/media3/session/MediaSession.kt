package androidx.media3.session

import android.app.Application
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import javax.swing.SwingUtilities

open class MediaSession(val player:Player) {
    data class ControllerInfo(val packageName:String)
    data class MediaItemsWithStartPosition(val mediaItems:List<MediaItem>,val startIndex:Int,val startPositionMs:Long)
    open fun release(){}
}
class SessionToken(val context:Context,val component:ComponentName)
object SessionError { const val ERROR_BAD_VALUE=-3 }
class LibraryResult<T> private constructor(val value:T?,val resultCode:Int) {
    companion object {
        fun ofItem(item:MediaItem,params:MediaLibraryService.LibraryParams?)=LibraryResult(item,0)
        fun ofItemList(items:ImmutableList<MediaItem>,params:MediaLibraryService.LibraryParams?)=LibraryResult(items,0)
        fun <T> ofError(code:Int)=LibraryResult<T>(null,code)
    }
}
class DefaultMediaNotificationProvider private constructor() {
    class Builder(context:Context){fun build()=DefaultMediaNotificationProvider()}
    // Android notification resources have no Windows OS counterpart here.
    fun setSmallIcon(resource:Int){}
}
open class MediaLibraryService:Context() {
    lateinit var application:Application
        private set
    internal fun attach(app:Application){application=app}
    override val applicationContext:Context get()=application
    override val contentResolver get()=application.contentResolver
    open fun onCreate(){}
    open fun onDestroy(){}
    open fun onGetSession(controllerInfo:MediaSession.ControllerInfo):MediaLibrarySession?=null
    fun setMediaNotificationProvider(provider:DefaultMediaNotificationProvider){}
    fun sendBroadcast(intent:android.content.Intent){}
    class LibraryParams
    class MediaLibrarySession private constructor(player:Player,val callback:Callback):MediaSession(player) {
        class Builder(private val service:MediaLibraryService,private val player:Player,private val callback:Callback) {
            fun setSessionActivity(intent:PendingIntent)=this
            fun build()=MediaLibrarySession(player,callback)
        }
        interface Callback {
            fun onGetLibraryRoot(session:MediaLibrarySession,browser:ControllerInfo,params:LibraryParams?):ListenableFuture<LibraryResult<MediaItem>> =
                Futures.immediateFuture(LibraryResult.ofError(SessionError.ERROR_BAD_VALUE))
            fun onGetChildren(session:MediaLibrarySession,browser:ControllerInfo,parentId:String,page:Int,pageSize:Int,params:LibraryParams?):ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> =
                Futures.immediateFuture(LibraryResult.ofError(SessionError.ERROR_BAD_VALUE))
            fun onGetItem(session:MediaLibrarySession,browser:ControllerInfo,mediaId:String):ListenableFuture<LibraryResult<MediaItem>> =
                Futures.immediateFuture(LibraryResult.ofError(SessionError.ERROR_BAD_VALUE))
            fun onSetMediaItems(mediaSession:MediaSession,controller:ControllerInfo,mediaItems:MutableList<MediaItem>,startIndex:Int,startPositionMs:Long):ListenableFuture<MediaItemsWithStartPosition> =
                Futures.immediateFuture(MediaItemsWithStartPosition(mediaItems,startIndex,startPositionMs))
            fun onAddMediaItems(mediaSession:MediaSession,controller:ControllerInfo,mediaItems:MutableList<MediaItem>):ListenableFuture<MutableList<MediaItem>> =
                Futures.immediateFuture(mediaItems)
            fun onPlaybackResumption(mediaSession:MediaSession,controller:ControllerInfo):ListenableFuture<MediaItemsWithStartPosition> =
                Futures.immediateFailedFuture(UnsupportedOperationException("No saved queue"))
        }
    }
}

/** In-process service connection. No Android IPC or alternate application/player view model.
 * The one original service stays alive until the desktop application closes.
 */
class MediaController private constructor(private val session:MediaLibraryService.MediaLibrarySession,
    private val info:MediaSession.ControllerInfo):Player by session.player {
    private val listeners=linkedSetOf<Player.Listener>()
    private var released=false
    override fun addListener(listener:Player.Listener){check(!released);listeners.add(listener);session.player.addListener(listener)}
    override fun removeListener(listener:Player.Listener){listeners.remove(listener);session.player.removeListener(listener)}
    override fun setMediaItems(items:List<MediaItem>,startIndex:Int,startPositionMs:Long) {
        check(!released)
        // The original callback completes immediately for the application's own controllers.
        val future=session.callback.onSetMediaItems(session,info,items.toMutableList(),startIndex,startPositionMs)
        check(future.isDone){"Original in-process queue callback did not complete synchronously"}
        val mapped=future.get()
        session.player.setMediaItems(mapped.mediaItems,mapped.startIndex,mapped.startPositionMs)
    }
    override fun setMediaItem(item:MediaItem)=setMediaItems(listOf(item),0,0)
    override fun addMediaItem(index:Int,item:MediaItem) {
        check(!released)
        val future=session.callback.onAddMediaItems(session,info,mutableListOf(item))
        check(future.isDone){"Original in-process insert callback did not complete synchronously"}
        future.get().forEachIndexed { offset,mapped->session.player.addMediaItem(index+offset,mapped) }
    }
    override fun addMediaItem(item:MediaItem)=addMediaItem(mediaItemCount,item)
    override fun addMediaItems(items:List<MediaItem>){items.forEach{addMediaItem(it)}}
    override fun release() {
        if(released)return
        released=true;listeners.toList().forEach{session.player.removeListener(it)};listeners.clear()
    }
    class Builder(private val context:Context,private val token:SessionToken) {
        fun buildAsync():ListenableFuture<MediaController> {
            val result=SettableFuture.create<MediaController>()
            SwingUtilities.invokeLater {
                if(result.isCancelled)return@invokeLater
                try {
                    val app=context.applicationContext as Application
                    val info=MediaSession.ControllerInfo(app.packageName)
                    val service=Services.start(app,token.component.type)
                    val session=checkNotNull(service.onGetSession(info)){"Original playback service did not create a session"}
                    result.set(MediaController(session,info))
                }catch(e:Throwable){e.printStackTrace();result.setException(e)}
            }
            return result
        }
    }
    companion object {
        fun releaseFuture(future:ListenableFuture<MediaController>){
            if(!future.isDone){future.cancel(false);return}
            runCatching{future.get().release()}
        }
        fun closeFor(context:Context)=Services.close(context.applicationContext as Application)
    }
}

private object Services {
    private val active=java.util.IdentityHashMap<Application,MediaLibraryService>()
    fun start(app:Application,type:Class<*>):MediaLibraryService {
        check(SwingUtilities.isEventDispatchThread())
        require(type.name=="com.groovio.app.playback.GroovioPlaybackService"){"Unknown playback service"}
        active[app]?.let{return it}
        val service=type.asSubclass(MediaLibraryService::class.java).getDeclaredConstructor().newInstance()
        service.attach(app);service.onCreate();active[app]=service
        return service
    }
    fun close(app:Application){
        val action=Runnable{active.remove(app)?.onDestroy()}
        if(SwingUtilities.isEventDispatchThread())action.run() else SwingUtilities.invokeAndWait(action)
    }
}
