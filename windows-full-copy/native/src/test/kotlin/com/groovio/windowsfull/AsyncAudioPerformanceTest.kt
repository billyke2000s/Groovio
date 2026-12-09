package com.groovio.windowsfull

import java.nio.file.Files
import java.util.concurrent.ScheduledThreadPoolExecutor
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import javax.sound.sampled.*
import javax.swing.SwingUtilities
import kotlin.test.*

class AsyncAudioPerformanceTest{
    @Test fun busyAudioWorkerDoesNotBlockUiCommands(){
        val root=Files.createTempDirectory("groovio-audio-perf").toFile()
        val worker=ScheduledThreadPoolExecutor(1).apply{removeOnCancelPolicy=true}
        val gate=CountDownLatch(1)
        val blocked=CountDownLatch(1)
        var output:AsyncWindowsAudioEngine?=null
        try{
            val file=root.resolve("test.wav")
            val pcm=ByteArray(16000*2*8)
            AudioInputStream(pcm.inputStream(),AudioFormat(16000f,16,1,true,false),pcm.size/2L).use{
                AudioSystem.write(it,AudioFileFormat.Type.WAVE,file)
            }
            worker.execute{blocked.countDown();gate.await(5,TimeUnit.SECONDS)}
            assertTrue(blocked.await(3,TimeUnit.SECONDS))
            val returned=CountDownLatch(1)
            SwingUtilities.invokeLater{
                output=AsyncWindowsAudioEngine(worker,true,null)
                output!!.openFile(file)
                output!!.gain(70)
                output!!.snapshot()
                returned.countDown()
            }
            assertTrue(returned.await(2,TimeUnit.SECONDS),"Native initialization blocked the UI event loop")
            gate.countDown()
            val deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(12)
            while(System.nanoTime()<deadline && output!!.snapshot().positionMs<200 && !output!!.failed)Thread.sleep(50)
            assertFalse(output!!.failed,output!!.failure?.message)
            assertTrue(output!!.snapshot().positionMs>=200,"Queued native playback did not start")
        }finally{
            gate.countDown()
            SwingUtilities.invokeAndWait{output?.close()}
            worker.shutdown()
            worker.awaitTermination(10,TimeUnit.SECONDS)
            root.deleteRecursively()
        }
    }
}
