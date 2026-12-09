package com.groovio.windowsfull

import androidx.activity.compose.BackStack
import androidx.activity.compose.LocalDesktopBackStack
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import java.io.File
import java.nio.file.Files
import javax.swing.SwingUtilities
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.HasDefaultViewModelProviderFactory
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import android.content.res.Configuration
import com.groovio.app.GroovioApplication
import com.groovio.app.MainActivity
import com.groovio.app.playback.PlayerViewModel
import com.groovio.app.ui.home.HomeViewModel
import com.groovio.app.ui.library.LibraryViewModel
import com.groovio.app.ui.search.SearchViewModel
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent
import kotlinx.coroutines.cancel

/** Calls the real MainActivity.onCreate; the original setContent callback owns all screen layout. */
fun main(args:Array<String>) {
    System.setProperty("kotlinx.coroutines.fast.service.loader","false")
    val smoke="--ui-smoke-test" in args
    val postUpdate="--post-update" in args
    if(args.firstOrNull()=="--apply-update"){
        try{WindowsUpdateInstaller.apply(args.drop(1))}catch(e:Throwable){NativeUpdateLog.error(e);kotlin.system.exitProcess(1)}
        return
    }
    if(!smoke && !postUpdate && "--no-redirect" !in args && WindowsUpdateInstaller.redirect())return
    val logRoot=File(System.getenv("LOCALAPPDATA") ?: System.getProperty("user.home"),"Groovio/native/logs").apply{mkdirs()}
    val log=File(logRoot,if(smoke)"smoke-startup.log" else "startup.log")
    log.writeText("Original-source Windows startup\n")
    fun note(value:String){synchronized(log){log.appendText(value+"\n")}}
    val uncaught=java.util.concurrent.atomic.AtomicReference<Throwable?>()
    Thread.setDefaultUncaughtExceptionHandler { _,failure ->
        uncaught.compareAndSet(null,failure)
        note(failure.stackTraceToString())
        if(smoke)kotlin.system.exitProcess(1)
    }
    val smokeRoot=if(smoke)Files.createTempDirectory("groovio-native-smoke").toFile()else null
    if(smoke){
        System.setProperty("groovio.smokeRoot",smokeRoot!!.absolutePath)
        System.setProperty("groovio.smokeAudio","true")
        System.setProperty("skiko.renderApi","SOFTWARE")
    }
    val app=GroovioApplication()
    app.onCreate()
    if(smoke)app.settings.setOfflineOnly(true)
    note("Original GroovioApplication.onCreate completed")
    val activity=MainActivity()
    activity.attach(app)
    val sharedArgs=args.filterNot{it=="--post-update" || it=="--no-redirect"}
    if(!smoke && sharedArgs.isNotEmpty()) activity.intent=android.content.Intent(android.content.Intent.ACTION_SEND).apply {
        type="text/plain";putExtra(android.content.Intent.EXTRA_TEXT,sharedArgs.joinToString(" ").take(2000))
    }
    activity.onCreate(null)
    val root=checkNotNull(activity.content){"Original MainActivity did not install content"}
    note("Original MainActivity.onCreate installed content")
    val owner=object:ViewModelStoreOwner,HasDefaultViewModelProviderFactory {
        override val viewModelStore=ViewModelStore()
        override val defaultViewModelProviderFactory=viewModelFactory {
            initializer { PlayerViewModel(app) }
            initializer { SearchViewModel(app) }
            initializer { LibraryViewModel(app) }
            initializer { HomeViewModel(app) }
        }
    }
    val back=BackStack()
    val responsiveness=UiResponsiveness(File(logRoot,if(smoke)"smoke-performance.log" else "performance.log"))
    try {
        application {
            DisposableEffect(Unit){
                NativeUpdateGate.exitApplication={exitApplication()}
                onDispose{NativeUpdateGate.exitApplication=null}
            }
            Window(onCloseRequest={exitApplication()},title="Groovio",state=rememberWindowState(width=500.dp,height=820.dp),onPreviewKeyEvent={
                if(it.type==KeyEventType.KeyDown && it.key==Key.Escape)back.back() else false
            }) {
                DisposableEffect(window) {
                    val listener=object:WindowAdapter(){
                        override fun windowActivated(e:WindowEvent){activity.onResume()}
                    }
                    window.addWindowListener(listener)
                    activity.onResume()
                    onDispose{window.removeWindowListener(listener)}
                }
                CompositionLocalProvider(LocalContext provides activity,LocalViewModelStoreOwner provides owner,LocalDesktopBackStack provides back) {
                    BoxWithConstraints(Modifier.fillMaxSize()) {
                        val orientation=if(maxWidth>maxHeight)Configuration.ORIENTATION_LANDSCAPE else Configuration.ORIENTATION_PORTRAIT
                        CompositionLocalProvider(LocalConfiguration provides Configuration(orientation)) {
                            root()
                            if(postUpdate){
                                val vm:PlayerViewModel=viewModel()
                                LaunchedEffect(Unit){
                                    withTimeout(30_000){vm.state.first{if(it.error!=null)error(it.error!!);it.connected}}
                                    delay(1000)
                                    check(window.isShowing)
                                    WindowsUpdateInstaller.signalReady()
                                }
                            }
                            if(smoke){
                                val vm:PlayerViewModel=viewModel()
                                LaunchedEffect(Unit){
                                    try {
                                        withTimeout(35_000) {
                                            vm.state.first { s->if(s.error!=null)error(s.error!!);s.connected }
                                            delay(1200)
                                            check(window.isShowing){"Original Compose window is not showing"}
                                            note("Original interface composed; original playback service connected")
                                            val file=File(smokeRoot!!,"smoke.wav")
                                            val bytes=ByteArray(16000*2*12)
                                            javax.sound.sampled.AudioInputStream(bytes.inputStream(),javax.sound.sampled.AudioFormat(16000f,16,1,true,false),bytes.size/2L).use{
                                                javax.sound.sampled.AudioSystem.write(it,javax.sound.sampled.AudioFileFormat.Type.WAVE,file)
                                            }
                                            val uri=app.contentResolver.grantSelectedFile(file)
                                            vm.playStored(listOf(com.groovio.app.data.TrackEntity(uri.toString(),"Windows startup audio test","Groovio",null)),0)
                                            vm.state.first { s->if(s.error!=null)error(s.error!!);s.isPlaying }
                                            vm.positionMs.first { it>=250L }
                                            vm.togglePlay()
                                            vm.state.first { !it.isPlaying }
                                            check(uncaught.get()==null){"Unhandled exception during original UI startup"}
                                            note("PASS: original MainActivity, original Compose root, original PlayerViewModel and service, local VLC playback and pause")
                                            runCatching {
                                                val point=window.locationOnScreen
                                                val capture=java.awt.Robot().createScreenCapture(java.awt.Rectangle(point.x,point.y,window.width,window.height))
                                                javax.imageio.ImageIO.write(capture,"png",File(logRoot,"original-ui-smoke.png"))
                                            }
                                        }
                                        exitApplication()
                                    }catch(e:Throwable){note(e.stackTraceToString());kotlin.system.exitProcess(1)}
                                }
                            }
                        }
                    }
                }
            }
        }
    } finally {
        responsiveness.close()
        val clear=Runnable{owner.viewModelStore.clear()}
        if(SwingUtilities.isEventDispatchThread())clear.run()else SwingUtilities.invokeAndWait(clear)
        androidx.media3.session.MediaController.closeFor(app)
        runBlocking { withTimeoutOrNull(5000) { app.appScope.coroutineContext[Job]?.children?.toList()?.joinAll() } }
        app.appScope.cancel()
        app.close()
        smokeRoot?.deleteRecursively()
    }
}
