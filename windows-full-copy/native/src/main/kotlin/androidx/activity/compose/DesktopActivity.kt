package androidx.activity.compose

import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext

fun ComponentActivity.setContent(content:@Composable ()->Unit){this.content=content}
class BackStack {
    private val handlers=linkedMapOf<Any,()->Unit>()
    internal fun add(key:Any,handler:()->Unit){handlers[key]=handler}
    internal fun remove(key:Any){handlers.remove(key)}
    fun back():Boolean { val handler=handlers.values.lastOrNull() ?: return false;handler();return true }
}
val LocalDesktopBackStack=staticCompositionLocalOf<BackStack>{error("Windows back dispatcher missing")}
@Composable
fun BackHandler(enabled:Boolean=true,onBack:()->Unit) {
    val dispatcher=LocalDesktopBackStack.current
    val current by rememberUpdatedState(onBack)
    val key=remember{Any()}
    DisposableEffect(dispatcher,enabled) {
        if(enabled)dispatcher.add(key){current()}
        onDispose{dispatcher.remove(key)}
    }
}
class ManagedActivityResultLauncher<I,O> internal constructor(private val action:(I)->Unit){
    fun launch(input:I)=action(input)
}
@Composable
fun <I,O> rememberLauncherForActivityResult(contract:ActivityResultContract<I,O>,onResult:(O)->Unit):ManagedActivityResultLauncher<I,O> {
    val context=LocalContext.current
    val latest by rememberUpdatedState(onResult)
    val latestContract by rememberUpdatedState(contract)
    return remember(context){ManagedActivityResultLauncher { input->latest(latestContract.perform(context,input)) }}
}
