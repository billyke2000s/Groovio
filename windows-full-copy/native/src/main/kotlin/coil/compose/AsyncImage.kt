package coil.compose

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import coil.imageLoader
import coil.request.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal fun artworkSize(pixels:Int):Int = when {
    pixels<=64->64
    pixels<=128->128
    pixels<=256->256
    pixels<=512->512
    pixels<=1024->1024
    else->2048
}

/** Preserve the existing layout and load only the resolution this cover needs. */
@Composable
fun AsyncImage(model:Any?,contentDescription:String?,modifier:Modifier=Modifier,contentScale:ContentScale=ContentScale.Fit,onError:((ErrorResult)->Unit)?=null) {
    val context=LocalContext.current.applicationContext
    var size by remember{mutableIntStateOf(0)}
    var image by remember(model){mutableStateOf<ImageBitmap?>(null)}
    val error by rememberUpdatedState(onError)
    val measured=modifier.onSizeChanged{bounds->if(bounds.width>0 && bounds.height>0)size=artworkSize(maxOf(bounds.width,bounds.height))}
    LaunchedEffect(model,context,size){
        if(model==null || (size==0 && model !is ImageRequest))return@LaunchedEffect
        val result=context.imageLoader.execute(if(model is ImageRequest)model else ImageRequest.Builder(context).data(model).size(size).build())
        when(result){
            is SuccessResult->image=withContext(Dispatchers.Default){result.drawable.asImageBitmap()}
            is ErrorResult->{image=null;error?.invoke(result)}
        }
    }
    val bitmap=image
    if(bitmap==null)Box(measured)else Image(bitmap,contentDescription,measured,contentScale=contentScale)
}
