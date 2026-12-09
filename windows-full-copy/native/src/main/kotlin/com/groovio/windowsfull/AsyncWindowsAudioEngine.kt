package com.groovio.windowsfull

import java.awt.Canvas
import java.io.File
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/**
 * All native VLC calls run on one serial worker per player. The original Media3-compatible
 * queue and listener dispatch remain on the UI thread. Closing one output is ordered before
 * opening its successor, so changing tracks cannot leave multiple audible outputs.
 */
internal class AsyncWindowsAudioEngine(
    private val worker:ScheduledExecutorService,
    dummyOutput:Boolean,
    canvas:Canvas?
):AutoCloseable {
    private val closed=AtomicBoolean()
    private var native:WindowsAudioEngine?=null // worker-confined
    private var lastGain:Int?=null
    private val desiredGain=AtomicReference<Int?>(null)
    private val gainScheduled=AtomicBoolean()
    @Volatile private var latest=WindowsAudioEngine.Snapshot(false,0,null,false)
    @Volatile var failure:Throwable?=null;private set
    @Volatile var ended=false;private set
    val failed get()=failure!=null

    init{
        worker.execute{
            if(!closed.get())try{native=WindowsAudioEngine(dummyOutput,canvas)}
            catch(e:Exception){failure=e}
            catch(e:LinkageError){failure=e}
        }
    }
    private val polling:ScheduledFuture<*> = worker.scheduleWithFixedDelay({
        if(!closed.get() && failure==null){
            try{
                native?.let{engine->
                    if(engine.failed)failure=java.io.IOException("VLC could not decode recording")
                    ended=engine.ended
                    latest=engine.snapshot()
                }
            }catch(e:Exception){failure=e}
        }
    },0,100,TimeUnit.MILLISECONDS)

    private fun submit(action:(WindowsAudioEngine)->Unit){
        if(closed.get())return
        worker.execute{
            if(!closed.get() && failure==null){
                try{native?.let(action)}catch(e:Exception){failure=e}
                catch(e:LinkageError){failure=e}
            }
        }
    }
    fun openFile(file:File,normalise:Boolean=false)=submit{it.openFile(file,normalise)}
    fun openStream(url:String,normalise:Boolean=false,headers:Map<String,String> = emptyMap())=submit{it.openStream(url,normalise,headers)}
    fun snapshot()=latest
    fun pause()=submit{it.pause()}
    fun resume()=submit{it.resume()}
    fun seek(ms:Long)=submit{it.seek(ms)}
    fun speed(rate:Float)=submit{it.speed(rate)}
    fun equalizer(enabled:Boolean,bands:List<Int>)=submit{it.equalizer(enabled,bands)}
    fun gain(volume:Int){
        desiredGain.set(volume)
        scheduleGain()
    }
    private fun scheduleGain(){
        if(closed.get() || !gainScheduled.compareAndSet(false,true))return
        worker.execute{
            try{
                val target=desiredGain.get()
                if(!closed.get() && failure==null && target!=null && target!=lastGain){
                    native?.gain(target);lastGain=target
                }
            }catch(e:Exception){failure=e}
            finally{
                gainScheduled.set(false)
                if(!closed.get() && failure==null && desiredGain.get()!=lastGain)scheduleGain()
            }
        }
    }
    override fun close(){
        if(!closed.compareAndSet(false,true))return
        polling.cancel(false)
        worker.execute{
            try{native?.close()}finally{native=null}
        }
    }
}
