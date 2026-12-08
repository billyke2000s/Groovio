package androidx.work

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID
import java.util.concurrent.CompletableFuture

/** Narrow, persistent Windows implementation of the one-time work APIs used by Groovio.
 * Original workers still perform their own download/import logic. No fake success results.
 * Jobs run only while Groovio is running and resume on its next launch.
 */
class Data internal constructor(internal val json: JSONObject = JSONObject()) {
    fun getString(key:String):String? = if(json.isNull(key)) null else json.optString(key,null)
    fun getLong(key:String,default:Long):Long = json.optLong(key,default)
    fun getInt(key:String,default:Int):Int = json.optInt(key,default)
    fun getBoolean(key:String,default:Boolean):Boolean = json.optBoolean(key,default)
}
fun workDataOf(vararg pairs:Pair<String,Any?>):Data = Data(JSONObject().apply {
    pairs.forEach { (key,value) -> require(value == null || value is String || value is Number || value is Boolean); put(key,value ?: JSONObject.NULL) }
})
enum class NetworkType { NOT_REQUIRED, CONNECTED, UNMETERED }
enum class ExistingWorkPolicy { KEEP }
data class Constraints(val network:NetworkType=NetworkType.NOT_REQUIRED,val storageNotLow:Boolean=false) {
    class Builder {
        private var network=NetworkType.NOT_REQUIRED
        private var storage=false
        fun setRequiredNetworkType(value:NetworkType)=apply { network=value }
        fun setRequiresStorageNotLow(value:Boolean)=apply { storage=value }
        fun build()=Constraints(network,storage)
    }
}
data class OneTimeWorkRequest(val worker:String,val input:Data,val constraints:Constraints,val tags:Set<String>,val id:UUID=UUID.randomUUID())
class OneTimeWorkRequestBuilder<W:CoroutineWorker>(private val type:Class<W>) {
    private var input=Data()
    private var constraints=Constraints()
    private val tags=linkedSetOf<String>()
    fun setInputData(value:Data)=apply { input=value }
    fun setConstraints(value:Constraints)=apply { constraints=value }
    fun addTag(value:String)=apply { tags.add(value) }
    fun build()=OneTimeWorkRequest(type.name,input,constraints,tags.toSet())
}
inline fun <reified W:CoroutineWorker> OneTimeWorkRequestBuilder() = OneTimeWorkRequestBuilder(W::class.java)
data class WorkInfo(val id:UUID,val tags:Set<String>,val state:State,val progress:Data=Data(),val outputData:Data=Data()) {
    enum class State { ENQUEUED,RUNNING,SUCCEEDED,FAILED,CANCELLED;
        val isFinished get()=this in setOf(SUCCEEDED,FAILED,CANCELLED)
    }
}
class WorkerParameters internal constructor(val id:UUID,val inputData:Data,val runAttemptCount:Int,
    internal val stopped:()->Boolean,internal val progress:(Data)->Unit)
abstract class CoroutineWorker(context:Context,private val params:WorkerParameters) {
    val applicationContext=context.applicationContext
    val id get()=params.id
    val inputData get()=params.inputData
    val runAttemptCount get()=params.runAttemptCount
    val isStopped get()=params.stopped()
    suspend fun setProgress(data:Data) { currentCoroutineContext().ensureActive();params.progress(data) }
    abstract suspend fun doWork():Result
    class Result private constructor(internal val state:WorkInfo.State,internal val data:Data) {
        companion object {
            fun success(data:Data=Data())=Result(WorkInfo.State.SUCCEEDED,data)
            fun failure(data:Data=Data())=Result(WorkInfo.State.FAILED,data)
            fun retry()=Result(WorkInfo.State.ENQUEUED,Data())
        }
    }
}
class Operation internal constructor(val result:CompletableFuture<Unit> = CompletableFuture.completedFuture(Unit))

class WorkManager internal constructor(private val context:Context,
    private val permits:(Constraints)->Boolean={c->available(context,c)},
    private val makeWorker:(String,Context,WorkerParameters)->CoroutineWorker={name,ctx,params ->
        // Only original Groovio worker classes are instantiated from durable requests.
        require(name in setOf("com.groovio.app.offline.AudioDownloadWorker","com.groovio.app.offline.CollectionImportWorker")) { "Unknown Groovio worker" }
        Class.forName(name).asSubclass(CoroutineWorker::class.java)
            .getConstructor(Context::class.java,WorkerParameters::class.java).newInstance(ctx,params)
    },
    private val retryDelayMs:Long=15_000L
) : AutoCloseable {
    private data class Record(val name:String,val request:OneTimeWorkRequest,
        var state:WorkInfo.State=WorkInfo.State.ENQUEUED,var progress:Data=Data(),var output:Data=Data(),
        var attempts:Int=0,var due:Long=0)
    private val disk=File(context.filesDir,"windows-work.json")
    private val records=linkedMapOf<String,Record>()
    private val running=mutableMapOf<UUID,Job>()
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.IO)
    private val snapshots=MutableStateFlow<List<WorkInfo>>(emptyList())
    @Volatile private var closed=false
    init {
        load()
        publish()
        scope.launch { while(isActive) { schedule();delay(500) } }
    }
    fun getWorkInfosByTagFlow(tag:String):Flow<List<WorkInfo>> = snapshots.map { rows->rows.filter { tag in it.tags } }
    @Synchronized fun enqueueUniqueWork(name:String,policy:ExistingWorkPolicy,request:OneTimeWorkRequest):Operation {
        check(!closed);require(policy==ExistingWorkPolicy.KEEP)
        if(records[name]?.state?.isFinished==false) return Operation()
        records[name]=Record(name,request);publish();return Operation()
    }
    @Synchronized private fun schedule() {
        if(closed)return
        val ready=records.values.filter { it.state==WorkInfo.State.ENQUEUED && it.due<=System.currentTimeMillis() && permits(it.request.constraints) }
        for(r in ready.take((3-running.size).coerceAtLeast(0))) {
            // A cancelled worker may still be unwinding; don't run the same id twice.
            if(r.request.id in running)continue
            r.state=WorkInfo.State.RUNNING
            val job=scope.launch(start=CoroutineStart.LAZY) { execute(r) }
            running[r.request.id]=job
            publish()
            job.start()
        }
    }
    private suspend fun execute(r:Record) {
        val id=r.request.id
        try {
            val params=WorkerParameters(id,r.request.input,r.attempts,
                { synchronized(this){closed || r.state!=WorkInfo.State.RUNNING} },
                { data->synchronized(this){if(!closed && r.state==WorkInfo.State.RUNNING){r.progress=data;publish()}} })
            val result=makeWorker(r.request.worker,context,params).doWork()
            synchronized(this) {
                if(!closed && r.state==WorkInfo.State.RUNNING) {
                    r.state=result.state;r.output=result.data
                    if(result.state==WorkInfo.State.ENQUEUED) {r.attempts++;r.due=System.currentTimeMillis()+retryDelayMs}
                    publish()
                }
            }
        } catch(e:CancellationException) { throw e }
        catch(e:Exception) {
            synchronized(this) { if(!closed && r.state==WorkInfo.State.RUNNING) {
                r.state=WorkInfo.State.FAILED;r.output=workDataOf("error" to (e.message ?: e.javaClass.simpleName));publish()
            } }
        } finally { synchronized(this){running.remove(id)} }
    }
    @Synchronized fun cancelUniqueWork(name:String):Operation=cancel { it.name==name }
    @Synchronized fun cancelAllWorkByTag(tag:String):Operation=cancel { tag in it.request.tags }
    private fun cancel(predicate:(Record)->Boolean):Operation {
        val jobs=records.values.filter { !it.state.isFinished && predicate(it) }.mapNotNull {
            it.state=WorkInfo.State.CANCELLED
            running[it.request.id]?.also { job->job.cancel() }
        }
        publish()
        val done=CompletableFuture<Unit>()
        if(jobs.isEmpty()) done.complete(Unit) else scope.launch {
            try { jobs.joinAll();done.complete(Unit) } catch(e:Throwable){done.completeExceptionally(e)}
        }
        return Operation(done)
    }
    @Synchronized private fun publish() {
        val json=JSONArray()
        records.values.forEach { r ->
            json.put(JSONObject().put("name",r.name).put("id",r.request.id.toString()).put("worker",r.request.worker)
                .put("input",r.request.input.json).put("network",r.request.constraints.network.name)
                .put("storage",r.request.constraints.storageNotLow).put("tags",JSONArray(r.request.tags.toList()))
                .put("state",r.state.name).put("progress",r.progress.json).put("output",r.output.json)
                .put("attempts",r.attempts).put("due",r.due))
        }
        val tmp=Files.createTempFile(disk.parentFile.toPath(),"work-",".json")
        try {
            Files.writeString(tmp,json.toString())
            try { Files.move(tmp,disk.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING) }
            catch(_:java.nio.file.AtomicMoveNotSupportedException){ Files.move(tmp,disk.toPath(),StandardCopyOption.REPLACE_EXISTING) }
        } finally { Files.deleteIfExists(tmp) }
        snapshots.value=records.values.map { WorkInfo(it.request.id,it.request.tags,it.state,it.progress,it.output) }
    }
    private fun load() {
        if(!disk.isFile)return
        val rows=JSONArray(disk.readText())
        for(i in 0 until rows.length()) {
            val j=rows.getJSONObject(i);val tags=j.getJSONArray("tags")
            val request=OneTimeWorkRequest(j.getString("worker"),Data(j.getJSONObject("input")),
                Constraints(NetworkType.valueOf(j.getString("network")),j.getBoolean("storage")),
                (0 until tags.length()).map { tags.getString(it) }.toSet(),UUID.fromString(j.getString("id")))
            val state=WorkInfo.State.valueOf(j.getString("state"))
            val r=Record(j.getString("name"),request,if(state==WorkInfo.State.RUNNING)WorkInfo.State.ENQUEUED else state,
                Data(j.getJSONObject("progress")),Data(j.getJSONObject("output")),j.getInt("attempts"),j.getLong("due"))
            records[r.name]=r
        }
    }
    override fun close() {
        synchronized(this) {
            if(closed)return
            closed=true
            records.values.filter { it.state==WorkInfo.State.RUNNING }.forEach { it.state=WorkInfo.State.ENQUEUED }
            publish()
        }
        scope.cancel()
    }
    companion object {
        private val instances=mutableMapOf<String,WorkManager>()
        @Synchronized fun getInstance(context:Context):WorkManager {
            val app=context.applicationContext
            return instances.getOrPut(app.privateRoot.canonicalPath){WorkManager(app)}
        }
        @Synchronized internal fun closeFor(context:Context) { instances.remove(context.privateRoot.canonicalPath)?.close() }
        private fun available(context:Context,c:Constraints):Boolean {
            if(c.storageNotLow && context.filesDir.usableSpace<128L*1024*1024)return false
            if(c.network==NetworkType.NOT_REQUIRED)return true
            val network=context.getSystemService(ConnectivityManager::class.java)
            val caps=network.activeNetwork?.let(network::getNetworkCapabilities)?:return false
            return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                (c.network!=NetworkType.UNMETERED || caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED))
        }
    }
}
