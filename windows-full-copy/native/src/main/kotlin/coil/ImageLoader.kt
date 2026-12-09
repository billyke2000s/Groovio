package coil

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import coil.request.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

annotation class ExperimentalCoilApi
class ImageLoader(private val context:Context) {
    private val dir=File(context.cacheDir,"artwork").apply{mkdirs()}
    private val client=OkHttpClient.Builder().callTimeout(15,TimeUnit.SECONDS).build()
    class Cache(private val clearAction:()->Unit){fun clear()=clearAction()}
    val memoryCache=Cache{}
    val diskCache=Cache{dir.listFiles().orEmpty().filter{it.isFile && !java.nio.file.Files.isSymbolicLink(it.toPath())}.forEach{it.delete()}}
    suspend fun execute(request:ImageRequest):ImageResult=withContext(Dispatchers.IO) {
        try {
            val bytes=when(val model=request.data){
                is ByteArray->model
                is Bitmap->model.encoded()
                is String->load(model)
                is Uri->load(model.toString())
                else->null
            } ?: return@withContext ErrorResult(java.io.IOException("Artwork unavailable"))
            val opts=BitmapFactory.Options().apply{inJustDecodeBounds=true}
            BitmapFactory.decodeByteArray(bytes,0,bytes.size,opts)
            var sample=1
            while(maxOf(opts.outWidth,opts.outHeight)/sample>request.size*2)sample*=2
            val decoded=BitmapFactory.decodeByteArray(bytes,0,bytes.size,BitmapFactory.Options().apply{inSampleSize=sample})
            if(decoded!=null)SuccessResult(decoded)else ErrorResult(java.io.IOException("Invalid artwork"))
        }catch(e:kotlinx.coroutines.CancellationException){throw e}
        catch(e:Exception){ErrorResult(e)}
    }
    private fun load(url:String):ByteArray? {
        val uri=Uri.parse(url)
        if(uri.scheme=="content")return context.contentResolver.openInputStream(uri)?.use{it.readNBytes(16*1024*1024+1)}?.takeIf{it.size<=16*1024*1024}
        if(uri.scheme!="https")return null
        val key=MessageDigest.getInstance("SHA-256").digest(url.toByteArray()).joinToString(""){"%02x".format(it)}
        val cached=File(dir,key)
        if(cached.isFile && cached.length()<=16L*1024*1024){cached.setLastModified(System.currentTimeMillis());return cached.readBytes()}
        if(context.getSharedPreferences("groovio_settings",Context.MODE_PRIVATE).getBoolean("offline_only",false))return null
        val bytes=client.newCall(Request.Builder().url(url).build()).execute().use{r->
            if(!r.isSuccessful || !r.request.url.isHttps)return null
            val body=r.body?:return null
            if(body.contentLength()>16L*1024*1024)return null
            body.byteStream().use{it.readNBytes(16*1024*1024+1)}.takeIf{it.size<=16*1024*1024}
        }?:return null
        if(BitmapFactory.decodeByteArray(bytes,0,bytes.size)==null)return null
        synchronized(this){
            val tmp=File.createTempFile("art-",".part",dir)
            try{tmp.writeBytes(bytes);java.nio.file.Files.move(tmp.toPath(),cached.toPath(),java.nio.file.StandardCopyOption.REPLACE_EXISTING)}
            finally{tmp.delete()}
            val entries=dir.listFiles().orEmpty().filter{it.isFile}.sortedBy{it.lastModified()}
            var size=entries.sumOf{it.length()}
            for(file in entries){if(size<=128L*1024*1024)break;val length=file.length();if(file.delete())size-=length}
        }
        return bytes
    }
}
private val loaders=java.util.WeakHashMap<Context,ImageLoader>()
val Context.imageLoader:ImageLoader get()=synchronized(loaders){loaders.getOrPut(applicationContext){ImageLoader(applicationContext)}}
