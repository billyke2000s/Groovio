package com.groovio.windowsfull

import android.content.Context
import androidx.work.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import java.nio.file.Files
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.*

class WindowsWorkTest {
    private suspend fun WorkManager.await(state:WorkInfo.State):WorkInfo =
        withTimeout(8000) { getWorkInfosByTagFlow("test").first { rows->rows.any { it.state==state } }.first { it.state==state } }
    @Test fun constraintsAndPersistentQueueRunOriginalWorkerContract():Unit=runBlocking {
        val root=Files.createTempDirectory("groovio-worker").toFile()
        val calls=AtomicInteger()
        try {
            Context(root).use { ctx ->
                val request=OneTimeWorkRequestBuilder<TestWorker>().setInputData(workDataOf("value" to 7))
                    .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.UNMETERED).build()).addTag("test").build()
                WorkManager(ctx,{false},{_,_,_->error("Blocked work must not run")}).use { manager ->
                    manager.enqueueUniqueWork("track",ExistingWorkPolicy.KEEP,request)
                    manager.enqueueUniqueWork("track",ExistingWorkPolicy.KEEP,request.copy(id=java.util.UUID.randomUUID()))
                    assertEquals(request.id,manager.await(WorkInfo.State.ENQUEUED).id)
                }
                WorkManager(ctx,{true},{_,c,p->TestWorker(c,p,calls)},retryDelayMs=5).use { manager ->
                    val result=manager.await(WorkInfo.State.SUCCEEDED)
                    assertEquals(7,result.outputData.getInt("value",0))
                    assertEquals(2,calls.get())
                    assertEquals(request.id,result.id)
                }
                WorkManager(ctx,{true},{_,_,_->error("Completed work must not run again")}).use { manager ->
                    assertEquals(request.id,manager.await(WorkInfo.State.SUCCEEDED).id)
                }
            }
        } finally { root.deleteRecursively() }
    }
    @Test fun cancellationWaitsForWorkerCleanup():Unit=runBlocking {
        val root=Files.createTempDirectory("groovio-cancel").toFile()
        val started=CompletableDeferred<Unit>()
        val finished=CompletableDeferred<Unit>()
        try {
            Context(root).use { ctx ->
                WorkManager(ctx,{true},{_,c,p->object:CoroutineWorker(c,p){
                    override suspend fun doWork():Result {
                        started.complete(Unit)
                        try { awaitCancellation() } finally { finished.complete(Unit) }
                    }
                }}).use { manager ->
                    manager.enqueueUniqueWork("track",ExistingWorkPolicy.KEEP,OneTimeWorkRequestBuilder<TestWorker>().addTag("test").build())
                    withTimeout(8000){started.await()}
                    withContext(Dispatchers.IO){manager.cancelUniqueWork("track").result.get(5,TimeUnit.SECONDS)}
                    assertTrue(finished.isCompleted)
                    manager.await(WorkInfo.State.CANCELLED)
                    Unit
                }
            }
        } finally { root.deleteRecursively() }
    }
    private class TestWorker(c:Context,p:WorkerParameters,private val calls:AtomicInteger=AtomicInteger()):CoroutineWorker(c,p){
        override suspend fun doWork():Result {
            calls.incrementAndGet()
            if(runAttemptCount==0)return Result.retry()
            setProgress(workDataOf("percent" to 100))
            return Result.success(workDataOf("value" to inputData.getInt("value",0)))
        }
    }
}
