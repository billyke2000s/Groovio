package coil

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import coil.request.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

annotation class ExperimentalCoilApi

/** Bounded decoded-artwork cache. Never decode, compress or read files on the UI thread. */
class ImageLoader(private val context:Context) {
    private val dir=File(context.cacheDir,"artwork").apply{mkdirs()}
    private val client=OkHttpClient.Builder().callTimeout(15,TimeUnit.SECONDS).build()
    private val dispatcher=Dispatchers.IO.limitedParallelism(4)
    private data class Key(val model:String,val size:Int)
    private val decoded=LinkedHashMap<Key,Bitmap>(64,.75f,true)
    private var decodedBytes=0L
    private val maxDecodedBytes=64L*1024*1024
    // Coalesce repeated work for each URL without keeping an unbounded map of locks.
    private val locks=Array(64){Mutex()}
    private val cacheLock=Any()
    private val diskLock=Any()
    private var lastTrim=0L
    private var generation=0L
    class Cache(private val clearAction:()->Unit){fun clear()=clearAction()}
    private fun weight(bitmap:Bitmap)=bitmap.width.toLong()*bitmap.height*8L
    val memoryCache=Cache{synchronized(cacheLock){decoded.clear();decodedBytes=0;generation++}}
    val diskCache=Cache{synchronized(diskLock){dir.listFiles().orEmpty().filter{it.isFile && !java.nio.file.Files.isSymbolicLink(it.toPath())}.forEach{it.delete()}}}
    private fun remember(key:Key,bitmap:Bitmap,expectedGeneration:Long){
        synchronized(cacheLock){
            if(generation!=expectedGeneration)return
            val size=weight(bitmap)
            if(size>maxDecodedBytes)return
            decoded.put(key,bitmap)?.let{decodedBytes-=weight(it)}
            decodedBytes+=size
            val iterator=decoded.entries.iterator()
            while(decodedBytes>maxDecodedBytes && iterator.hasNext()){
                decodedBytes-=weight(iterator.next().value);iterator.remove()
            }
        }
    }
    suspend fun execute(request:ImageRequest):ImageResult=withContext(dispatcher) {
        try {
            val model=request.data
            val uri=when(model){is String->model;is Uri->model.toString();else->null}
            if(uri!=null){
                val key=Key(uri,request.size)
                val lock=locks[(uri.hashCode() and Int.MAX_VALUE)%locks.size]
                lock.withLock {
                    val cached=synchronized(cacheLock){decoded[key]}
                    if(cached!=null)return@withLock SuccessResult(cached)
                    val epoch=synchronized(cacheLock){generation}
                    val result=load(uri,request.size)
                    if(result is SuccessResult)remember(key,result.drawable,epoch)
                    result
                }
            }else when(model){
                is ByteArray->decode(model,request.size)
                is Bitmap->SuccessResult(model)
                else->ErrorResult(java.io.IOException("Artwork unavailable"))
            }
        }catch(e:kotlinx.coroutines.CancellationException){throw e}
        catch(e:Exception){ErrorResult(e)}
    }
    private fun decode(bytes:ByteArray,size:Int):ImageResult {
        val opts=BitmapFactory.Options().apply{inJustDecodeBounds=true}
        BitmapFactory.decodeByteArray(bytes,0,bytes.size,opts)
        if(opts.outWidth<=0 || opts.outHeight<=0)return ErrorResult(java.io.IOException("Invalid artwork"))
        var sample=1
        while(maxOf(opts.outWidth,opts.outHeight)/sample>size*2)sample*=2
        val bitmap=BitmapFactory.decodeByteArray(bytes,0,bytes.size,BitmapFactory.Options().apply{inSampleSize=sample})
        return if(bitmap!=null)SuccessResult(bitmap)else ErrorResult(java.io.IOException("Invalid artwork"))
    }
    private fun load(url:String,size:Int):ImageResult {
        val uri=Uri.parse(url)
        if(uri.scheme=="content"){
            val bytes=context.contentResolver.openInputStream(uri)?.use{it.readNBytes(16*1024*1024+1)}?.takeIf{it.size<=16*1024*1024}
            return bytes?.let{decode(it,size)}?:ErrorResult(java.io.IOException("Artwork unavailable"))
        }
        if(uri.scheme!="https")return ErrorResult(java.io.IOException("Artwork unavailable"))
        val key=MessageDigest.getInstance("SHA-256").digest(url.toByteArray()).joinToString(""){"%02x".format(it)}
        val cached=File(dir,key)
        if(cached.isFile && cached.length()<=16L*1024*1024){
            val result=runCatching{decode(cached.readBytes(),size)}.getOrNull()
            if(result is SuccessResult){cached.setLastModified(System.currentTimeMillis());return result}
            cached.delete()
        }
        if(context.getSharedPreferences("groovio_settings",Context.MODE_PRIVATE).getBoolean("offline_only",false))return ErrorResult(java.io.IOException("Artwork not cached"))
        val bytes=client.newCall(Request.Builder().url(url).build()).execute().use{r->
            if(!r.isSuccessful || !r.request.url.isHttps)return ErrorResult(java.io.IOException("Artwork HTTP error"))
            val body=r.body?:return ErrorResult(java.io.IOException("Empty artwork"))
            if(body.contentLength()>16L*1024*1024)return ErrorResult(java.io.IOException("Artwork too large"))
            body.byteStream().use{it.readNBytes(16*1024*1024+1)}.takeIf{it.size<=16*1024*1024}
        }?:return ErrorResult(java.io.IOException("Artwork too large"))
        // Decode only once at the required size. Do not fully decode large images just to validate them.
        val result=decode(bytes,size)
        if(result is SuccessResult){
            synchronized(diskLock){
                val tmp=File.createTempFile("art-",".part",dir)
                try{tmp.writeBytes(bytes);java.nio.file.Files.move(tmp.toPath(),cached.toPath(),java.nio.file.StandardCopyOption.REPLACE_EXISTING)}
                finally{tmp.delete()}
                val now=System.nanoTime()
                if(lastTrim==0L || now-lastTrim>=TimeUnit.SECONDS.toNanos(15)){
                    lastTrim=now
                    val entries=dir.listFiles().orEmpty().filter{it.isFile}.sortedBy{it.lastModified()}
                    var total=entries.sumOf{it.length()}
                    for(file in entries){if(total<=128L*1024*1024)break;val length=file.length();if(file.delete())total-=length}
                }
            }
        }
        return result
    }
}
private val loaders=java.util.WeakHashMap<Context,ImageLoader>()
val Context.imageLoader:ImageLoader get()=synchronized(loaders){loaders.getOrPut(applicationContext){ImageLoader(applicationContext)}}
