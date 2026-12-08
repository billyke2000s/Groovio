package com.groovio.windowsfull

import javax.sound.sampled.*
import java.nio.file.Files
import kotlin.test.*

class WindowsAudioEngineTest {
    @Test fun localAudioActuallyPlaysAndSeeks() {
        // CI supplies a verified native VLC runtime; this is not a simulated playback test.
        val file=Files.createTempFile("groovio-native-audio",".wav").toFile()
        try {
            val rate=16000
            val bytes=ByteArray(rate*2*12)
            AudioInputStream(bytes.inputStream(),AudioFormat(rate.toFloat(),16,1,true,false),(bytes.size/2).toLong()).use {
                AudioSystem.write(it,AudioFileFormat.Type.WAVE,file)
            }
            WindowsAudioEngine(dummyOutput=true).use { engine ->
                engine.openFile(file)
                waitFor { engine.snapshot().playing && engine.snapshot().positionMs>=200 }
                assertTrue(engine.snapshot().durationMs!!>=11000L)
                engine.equalizer(true,listOf(1,0,-1,0,1))
                engine.pause()
                waitFor { !engine.snapshot().playing }
                engine.seek(5000)
                engine.resume()
                waitFor { engine.snapshot().playing && engine.snapshot().positionMs>=4900 }
                engine.stop()
                waitFor { !engine.snapshot().playing }
            }
        } finally { file.delete() }
    }
    private fun waitFor(predicate:()->Boolean) {
        val until=System.nanoTime()+12_000_000_000L
        while(!predicate() && System.nanoTime()<until)Thread.sleep(50)
        assertTrue(predicate(),"Native audio did not reach requested state")
    }
}
