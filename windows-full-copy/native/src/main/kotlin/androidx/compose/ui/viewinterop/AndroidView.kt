package androidx.compose.ui.viewinterop

import android.content.Context
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.SwingPanel
import androidx.compose.ui.platform.LocalContext
import java.awt.Component

/** Native desktop component hosting for the original AndroidView call sites. */
@Composable
fun <T:Component> AndroidView(factory:(Context)->T,modifier:Modifier=Modifier,update:(T)->Unit={},onRelease:(T)->Unit={}) {
    val context=LocalContext.current
    val view=remember(context){factory(context)}
    val release by rememberUpdatedState(onRelease)
    DisposableEffect(view){onDispose{release(view)}}
    SwingPanel(factory={view},modifier=modifier,update=update)
}
