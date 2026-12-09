package androidx.compose.ui.res
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.painter.Painter
@Composable fun painterResource(id:Int):Painter=painterResource(when(id){
    com.groovio.app.R.drawable.groovio_mark->"drawable/groovio_mark.xml"
    com.groovio.app.R.drawable.ic_stat_groovio->"drawable/ic_stat_groovio.xml"
    else->error("Unknown Android drawable resource: $id")
})
