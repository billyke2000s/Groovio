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
    val app=GroovioApplication()
    app.onCreate()
    val activity=MainActivity()
    activity.attach(app)
    if(args.isNotEmpty()) activity.intent=android.content.Intent(android.content.Intent.ACTION_SEND).apply {
        type="text/plain";putExtra(android.content.Intent.EXTRA_TEXT,args.joinToString(" ").take(2000))
    }
    activity.onCreate(null)
    val root=checkNotNull(activity.content){"Original MainActivity did not install content"}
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
    try {
        application {
            Window(onCloseRequest={exitApplication()},title="Groovio",onPreviewKeyEvent={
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
                        CompositionLocalProvider(LocalConfiguration provides Configuration(orientation)) { root() }
                    }
                }
            }
        }
    } finally {
        androidx.media3.session.MediaController.closeFor(app)
        owner.viewModelStore.clear()
        app.appScope.cancel()
        app.close()
    }
}
