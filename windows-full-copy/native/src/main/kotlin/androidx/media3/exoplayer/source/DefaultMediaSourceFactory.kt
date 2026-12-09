package androidx.media3.exoplayer.source
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
class DefaultMediaSourceFactory(private val source:DataSource.Factory){
    fun resolve(spec:DataSpec)=source.resolve(spec)
}
