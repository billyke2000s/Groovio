package androidx.media3.common.audio
import java.nio.ByteBuffer
import java.nio.ByteOrder

interface AudioProcessor {
    data class AudioFormat(val sampleRate:Int,val channelCount:Int,val encoding:Int) {
        companion object {val NOT_SET=AudioFormat(-1,-1,-1)}
    }
    fun queueInput(inputBuffer:ByteBuffer)
}
abstract class BaseAudioProcessor:AudioProcessor {
    private var output=ByteBuffer.allocate(0)
    protected fun replaceOutputBuffer(size:Int):ByteBuffer {
        output=ByteBuffer.allocateDirect(size).order(ByteOrder.nativeOrder())
        return output
    }
    abstract fun onConfigure(inputAudioFormat:AudioProcessor.AudioFormat):AudioProcessor.AudioFormat
    open fun onFlush(){}
    open fun onReset(){}
    fun getOutput():ByteBuffer=output.also{output=ByteBuffer.allocate(0)}
}
