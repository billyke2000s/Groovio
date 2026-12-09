package coil.compose

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil.imageLoader
import coil.request.*

/** Original Coil2 call signature, backed by the desktop image loader. */
@Composable
fun AsyncImage(model:Any?,contentDescription:String?,modifier:Modifier=Modifier,contentScale:ContentScale=ContentScale.Fit,onError:((ErrorResult)->Unit)?=null) {
    val context=LocalContext.current.applicationContext
    var image by remember(model){mutableStateOf<ImageBitmap?>(null)}
    val error by rememberUpdatedState(onError)
    LaunchedEffect(model,context){
        val result=context.imageLoader.execute(if(model is ImageRequest)model else ImageRequest.Builder(context).data(model).build())
        when(result){
            is SuccessResult->image=result.drawable.asImageBitmap()
            is ErrorResult->{image=null;error?.invoke(result)}
        }
    }
    val bitmap=image
    if(bitmap==null)Box(modifier)else Image(bitmap,contentDescription,modifier,contentScale=contentScale)
}
