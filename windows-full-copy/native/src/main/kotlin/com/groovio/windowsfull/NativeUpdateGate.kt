package com.groovio.windowsfull

import com.groovio.app.update.AvailableUpdate
import okhttp3.OkHttpClient
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

/** Only dedicated, checksum-declared native Windows releases are offered to the original UI.
 * Android packages and the older rewritten Windows preview are never offered here.
 */
object NativeUpdateGate {
    val enabled:Boolean get()=true
    private val candidates=ConcurrentHashMap<String,WindowsUpdate>()
    private val downloaded=ConcurrentHashMap<String,WindowsUpdate>()
    private val prepared=ConcurrentHashMap.newKeySet<String>()
    @Volatile internal var exitApplication:(()->Unit)?=null
    fun check(http:OkHttpClient):AvailableUpdate? {
        // Experimental UI has no automatic release channel yet.
        return null
        /*
        val update=WindowsUpdates(http).latest()?:return null
        candidates[update.url]=update
        val tag="windows-native-${update.run}-${update.attempt}"
        return AvailableUpdate(tag,update.url,"https://github.com/billyke2000s/Groovio/releases/tag/$tag")
        */
    }
    fun download(update:AvailableUpdate,http:OkHttpClient,dir:File,onProgress:(Float)->Unit):File {
        val verified=candidates[update.apkUrl]?:throw IOException("Windows release metadata must be checked first")
        val target=WindowsUpdates(http).download(verified,dir){onProgress(it/100f)}
        downloaded[target.canonicalPath]=verified
        return target
    }
    fun verifyDownloaded(file:File) {
        val canonical=file.canonicalFile
        val update=downloaded[canonical.path]?:throw IOException("Unknown Windows update")
        require(canonical.isFile && canonical.length()==update.bytes){"Incomplete Windows update"}
        val sha=MessageDigest.getInstance("SHA-256")
        canonical.inputStream().use{source->
            val buffer=ByteArray(65536)
            while(true){val n=source.read(buffer);if(n<0)break;sha.update(buffer,0,n)}
        }
        require(sha.digest().joinToString(""){"%02x".format(it)}==update.sha256){"Windows update checksum mismatch"}
    }
    fun backupCompleted(file:File){prepared.add(file.canonicalPath)}
    fun install(file:File) {
        val canonical=file.canonicalFile
        check(canonical.path in prepared){"A recoverable library backup is required"}
        val update=downloaded[canonical.path]?:error("Unknown Windows update")
        val exit=exitApplication?:error("Windows application host unavailable")
        // The helper independently rechecks the archive and waits for this process to exit.
        WindowsUpdateInstaller.launch(canonical,update)
        exit()
    }
}
internal object NativeUpdateLog {
    private val file get()=File(System.getenv("LOCALAPPDATA")?:System.getProperty("user.home"),"Groovio/native/logs/update.log")
    @Synchronized fun note(value:String){file.parentFile.mkdirs();file.appendText(value+"\n")}
    fun error(value:Throwable)=note(value.stackTraceToString())
}
