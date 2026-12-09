package com.groovio.windowsfull

import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import javax.swing.SwingUtilities

/** Low-overhead event-loop watchdog. No media URLs, credentials or user content are logged. */
internal class UiResponsiveness(private val file:File):AutoCloseable {
    private val worker=Executors.newSingleThreadScheduledExecutor{task->Thread(task,"groovio-ui-latency").apply{isDaemon=true}}
    private val pending=AtomicBoolean()
    @Volatile private var started=0L
    @Volatile private var thread:Thread?=null
    private var reported=false
    init{
        file.parentFile.mkdirs()
        file.writeText("UI event-loop watchdog; delays over 250 ms only\n")
        worker.scheduleWithFixedDelay({
            val now=System.nanoTime()
            if(pending.compareAndSet(false,true)){
                started=now;reported=false
                SwingUtilities.invokeLater{
                    thread=Thread.currentThread()
                    val delay=TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-started)
                    pending.set(false)
                    if(delay>=250)runCatching{worker.execute{note("Event-loop delay: ${delay} ms")}}
                }
            }else if(!reported && TimeUnit.NANOSECONDS.toMillis(now-started)>=500){
                reported=true
                val stack=thread?.stackTrace?.take(20)?.joinToString("\n"){"  at $it"}.orEmpty()
                note("Long UI stall (at least 500 ms)\n$stack")
            }
        },0,100,TimeUnit.MILLISECONDS)
    }
    private fun note(text:String){
        runCatching{
            if(file.length()>256*1024)file.writeText("UI latency log rotated\n")
            file.appendText(text+"\n")
        }
    }
    override fun close(){worker.shutdownNow()}
}
