package com.groovio.windowsfull

import androidx.activity.compose.BackStack
import androidx.activity.compose.LocalDesktopBackStack
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.Alignment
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
import com.groovio.app.ui.GroovioApp
import com.groovio.app.ui.LocalDesktopWorkspace
import com.groovio.app.ui.WorkspacePage
import kotlinx.coroutines.flow.MutableStateFlow
import com.groovio.app.ui.theme.GroovioTheme
import com.groovio.app.online.SpotifyLinks
import com.groovio.app.playback.PlayerViewModel
import com.groovio.app.ui.home.HomeViewModel
import com.groovio.app.ui.library.LibraryViewModel
import com.groovio.app.ui.search.SearchViewModel
import java.awt.KeyboardFocusManager
import java.awt.KeyEventDispatcher
import java.awt.event.KeyEvent
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent
import kotlinx.coroutines.cancel

/** Native Windows entry point invoking the original Compose root directly. */
fun main(args:Array<String>) {
    if (args.firstOrNull()=="--write-windows-icon") {
        require(args.size==2)
        com.groovio.desktop.WindowsBrand.writeIco(File(args[1]))
        return
    }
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
    val sharedArgs=args.filterNot{it=="--post-update" || it=="--no-redirect"}
    if(!smoke && sharedArgs.isNotEmpty()) {
        val text=sharedArgs.joinToString(" ").take(2000)
        app.sharedText.value=SpotifyLinks.findLink(text) ?: text.take(200)
    }
    note("Direct Windows host initialized")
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
    val workspacePage = MutableStateFlow<Pair<WorkspacePage?, Boolean>>(null to false)

    val responsiveness=UiResponsiveness(File(logRoot,if(smoke)"smoke-performance.log" else "performance.log"))
    try {
        application {
            val player: PlayerViewModel = viewModel(viewModelStoreOwner = owner)
            val workspace = remember(player) {
                WindowsWorkspace(player) { page, wide -> workspacePage.value = page to wide }
            }
            val screen = remember { java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment().maximumWindowBounds }
            val startWidth = minOf(1160, screen.width - 32)
            val startHeight = minOf(760, screen.height - 48)
            DisposableEffect(Unit){
                NativeUpdateGate.exitApplication={exitApplication()}
                onDispose{NativeUpdateGate.exitApplication=null}
            }
            Window(
                onCloseRequest = { exitApplication() },
                title = "Groovio",
                state = rememberWindowState(position = WindowPosition(Alignment.Center), width = startWidth.dp, height = startHeight.dp),
            ) {
                DisposableEffect(window) {
                    window.minimumSize = java.awt.Dimension(620, 480)
                    window.iconImages=listOf(16,32,48,64,128,256).map { com.groovio.desktop.WindowsBrand.image(it) }
                    val listener=object:WindowAdapter(){
                        override fun windowActivated(e:WindowEvent){app.connectivity.recheck()}
                    }
                    val keyboard = KeyboardFocusManager.getCurrentKeyboardFocusManager()
                    val dispatcher = KeyEventDispatcher { event ->
                        keyboard.focusedWindow == window && (workspace.handleKey(event) ||
                            (event.id == KeyEvent.KEY_PRESSED && event.keyCode == KeyEvent.VK_ESCAPE && back.back()))
                    }
                    window.addWindowListener(listener)
                    keyboard.addKeyEventDispatcher(dispatcher)
                    app.connectivity.recheck()
                    onDispose {
                        keyboard.removeKeyEventDispatcher(dispatcher)
                        window.removeWindowListener(listener)
                    }
                }
                CompositionLocalProvider(LocalContext provides app,LocalViewModelStoreOwner provides owner,LocalDesktopBackStack provides back, LocalDesktopWorkspace provides workspace) {
                    BoxWithConstraints(Modifier.fillMaxSize()) {
                        val orientation=if(maxWidth>maxHeight)Configuration.ORIENTATION_LANDSCAPE else Configuration.ORIENTATION_PORTRAIT
                        CompositionLocalProvider(LocalConfiguration provides Configuration(orientation)) {
                            GroovioTheme { GroovioApp() }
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
                                            workspacePage.first { it == (WorkspacePage.HOME to true) }
                                            fun capture(name: String) {
                                                runCatching {
                                                    val point = window.locationOnScreen
                                                    val bounds = java.awt.Rectangle(point.x, point.y, window.width, window.height)
                                                    val image = java.awt.Robot().createScreenCapture(bounds)
                                                    javax.imageio.ImageIO.write(image, "png", File(logRoot, name))
                                                }.onFailure { note("Screenshot unavailable: ${it.message}") }
                                            }
                                            fun shortcut(key: Int, shift: Boolean = false) {
                                                val modifiers = KeyEvent.CTRL_DOWN_MASK or (if (shift) KeyEvent.SHIFT_DOWN_MASK else 0)
                                                val event = KeyEvent(window, KeyEvent.KEY_PRESSED, System.currentTimeMillis(),
                                                    modifiers, key, KeyEvent.CHAR_UNDEFINED)
                                                // CI can take a screenshot without owning the OS foreground input.
                                                check(workspace.handleKey(event)) { "Shortcut not handled: ${KeyEvent.getKeyText(key)}" }
                                            }
                                            window.toFront()
                                            window.requestFocus()
                                            delay(400)
                                            capture("desktop-home.png")
                                            shortcut(java.awt.event.KeyEvent.VK_K)
                                            workspacePage.first { it.first == WorkspacePage.SEARCH }
                                            note("Desktop search shown")
                                            delay(450)
                                            capture("desktop-search.png")
                                            shortcut(java.awt.event.KeyEvent.VK_2)
                                            workspacePage.first { it.first == WorkspacePage.LIBRARY }
                                            note("Desktop library shown")
                                            delay(450)
                                            capture("desktop-library.png")
                                            shortcut(java.awt.event.KeyEvent.VK_COMMA)
                                            workspacePage.first { it.first == WorkspacePage.SETTINGS }
                                            note("Desktop settings shown")
                                            delay(450)
                                            capture("desktop-settings.png")
                                            window.setSize(760, 600)
                                            workspacePage.first { it == (WorkspacePage.SETTINGS to false) }
                                            delay(350)
                                            capture("desktop-compact.png")
                                            window.setSize(startWidth, startHeight)
                                            workspacePage.first { it == (WorkspacePage.SETTINGS to true) }
                                            shortcut(java.awt.event.KeyEvent.VK_O)
                                            workspacePage.first { it.first == WorkspacePage.FILES }
                                            note("Desktop files shown")
                                            delay(450)
                                            capture("desktop-local-music.png")
                                            shortcut(java.awt.event.KeyEvent.VK_1)
                                            workspacePage.first { it.first == WorkspacePage.HOME }
                                            note("PASS: desktop navigation shortcuts and wide/compact layouts")

                                            val file=File(smokeRoot!!,"smoke.wav")
                                            val bytes=ByteArray(16000*2*12)
                                            javax.sound.sampled.AudioInputStream(bytes.inputStream(),javax.sound.sampled.AudioFormat(16000f,16,1,true,false),bytes.size/2L).use{
                                                javax.sound.sampled.AudioSystem.write(it,javax.sound.sampled.AudioFileFormat.Type.WAVE,file)
                                            }
                                            val uri=app.contentResolver.grantSelectedFile(file)
                                            vm.playStored(listOf(com.groovio.app.data.TrackEntity(uri.toString(),"Windows startup audio test","Groovio",null)),0)
                                            vm.state.first { s->if(s.error!=null)error(s.error!!);s.isPlaying }
                                            vm.positionMs.first { it>=250L }
                                            vm.seekTo(6_000)
                                            vm.positionMs.first { it in 6_250L..8_000L }
                                            shortcut(java.awt.event.KeyEvent.VK_SPACE)
                                            vm.state.first { !it.isPlaying }
                                            shortcut(java.awt.event.KeyEvent.VK_P, shift = true)
                                            workspacePage.first { it.first == WorkspacePage.PLAYER }
                                            note("Desktop player shown")
                                            delay(500)
                                            capture("desktop-player.png")
                                            shortcut(java.awt.event.KeyEvent.VK_Q, shift = true)
                                            workspacePage.first { it.first == WorkspacePage.QUEUE }
                                            note("Desktop queue shown")
                                            delay(450)
                                            capture("desktop-queue.png")
                                            check(uncaught.get()==null){"Unhandled exception during original UI startup"}
                                            note("PASS: direct Windows host, original Compose root, native playback coordinator, local VLC playback, seek and pause")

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
        runBlocking { withTimeoutOrNull(5000) { app.appScope.coroutineContext[Job]?.children?.toList()?.joinAll() } }
        app.appScope.cancel()
        app.close()
        smokeRoot?.deleteRecursively()
    }
}
