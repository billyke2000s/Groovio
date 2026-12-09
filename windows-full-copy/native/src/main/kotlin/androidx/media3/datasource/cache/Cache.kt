package androidx.media3.datasource.cache

import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import java.io.File

class LeastRecentlyUsedCacheEvictor(val maximumBytes:Long)
/** Existing cache management calls operate on this dedicated directory.
 * Actual HTTP range caching is not implemented by the current VLC adapter.
 */
class SimpleCache(private val directory:File,private val eviction:LeastRecentlyUsedCacheEvictor,provider:StandaloneDatabaseProvider) {
    init{directory.mkdirs()}
    private fun entries()=directory.listFiles().orEmpty().filter{it.isFile && !java.nio.file.Files.isSymbolicLink(it.toPath()) && it.canonicalFile.parentFile==directory.canonicalFile}
    val keys get()=entries().map{it.name}.toSet()
    val cacheSpace get()=entries().sumOf{it.length()}
    fun removeResource(key:String){entries().firstOrNull{it.name==key}?.delete()}
}
class CacheDataSource {
    class Factory:DataSource.Factory {
        private lateinit var upstream:DataSource.Factory
        fun setCache(cache:SimpleCache)=this
        fun setUpstreamDataSourceFactory(factory:DataSource.Factory)=apply{upstream=factory}
        fun setFlags(flags:Int)=this
        override fun resolve(spec:DataSpec)=upstream.resolve(spec)
    }
    companion object { const val FLAG_IGNORE_CACHE_ON_ERROR=2 }
}
