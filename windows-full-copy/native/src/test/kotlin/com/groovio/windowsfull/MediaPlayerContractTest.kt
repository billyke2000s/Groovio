package com.groovio.windowsfull

import android.content.Context
import android.net.Uri
import androidx.media3.common.*
import androidx.media3.exoplayer.ExoPlayer
import com.groovio.app.playback.QueueOrder
import java.nio.file.Files
import javax.sound.sampled.*
import javax.swing.SwingUtilities
import kotlin.test.*

class MediaPlayerContractTest {
    @Test fun originalQueueOrderAndNativeOutputSharePlayerContract() {
        val root=Files.createTempDirectory("groovio-player-contract").toFile()
        try {
            Context(root).use{ctx->
                val file=root.resolve("audio.wav")
                val data=ByteArray(16000*2*8)
                AudioInputStream(data.inputStream(),AudioFormat(16000f,16,1,true,false),data.size/2L).use{AudioSystem.write(it,AudioFileFormat.Type.WAVE,file)}
                lateinit var player:ExoPlayer
                val resolutions=java.util.concurrent.atomic.AtomicInteger()
                val list=(0..2).map { MediaItem.Builder().setMediaId("track-$it").setUri(Uri.parse("groovio://test/track-$it")).build() }
                SwingUtilities.invokeAndWait {
                    player=ExoPlayer.direct(ctx,dummyOutput=true){
                        check(!SwingUtilities.isEventDispatchThread()){"Resolver ran on UI thread"}
                        resolutions.incrementAndGet()
                        ResolvedRecording(file.toURI().toASCIIString())
                    }
                    player.setMediaItems(list,0,0)
                    assertEquals(listOf(1,2),QueueOrder.upcoming(player.currentTimeline,0,false))
                    player.moveMediaItem(2,1)
                    assertEquals("track-2",player.getMediaItemAt(1).mediaId)
                    assertFalse(player.isPlaying)
                    player.prepare();player.play()
                }
                try{
                    val until=System.nanoTime()+12_000_000_000L
                    var playing=false
                    while(!playing && System.nanoTime()<until) {
                        SwingUtilities.invokeAndWait{playing=player.isPlaying && player.currentPosition>=200}
                        Thread.sleep(50)
                    }
                    assertTrue(playing)
                    assertEquals(1,resolutions.get())
                    SwingUtilities.invokeAndWait{
                        player.pause();assertFalse(player.isPlaying)
                        player.seekToNextMediaItem();assertEquals("track-2",player.currentMediaItem?.mediaId)
                        assertFalse(player.playWhenReady)
                    }
                }finally{SwingUtilities.invokeAndWait{player.release()}}
            }
        }finally{root.deleteRecursively()}
    }
}
