package com.groovio.desktop

import java.io.File
import java.util.concurrent.atomic.AtomicReference
import org.json.JSONObject

/** Optional local helper: only this application's metadata and transport commands cross pipes. */
internal class WindowsMediaSession private constructor(private val process: Process, onAction: (String)->Unit) : AutoCloseable {
    private val pending = AtomicReference<String?>(null)
    @Volatile private var closed = false
    private var previous = ""
    init {
        Thread({
            runCatching { process.inputStream.bufferedReader(Charsets.UTF_8).useLines { lines ->
                lines.forEach { if (!closed) onAction(it.take(80)) }
            } }
        },"groovio-media-events").apply { isDaemon = true; start() }
        Thread({
            runCatching { process.outputStream.bufferedWriter(Charsets.UTF_8).use { out ->
                while (!closed && process.isAlive) {
                    val value = pending.getAndSet(null)
                    if (value != null) { out.write(value); out.newLine(); out.flush() }
                    Thread.sleep(150)
                }
            } }
        },"groovio-media-state").apply { isDaemon = true; start() }
    }
    fun update(title: String, artist: String, state: String, position: Long, duration: Long) {
        if (closed || !process.isAlive) return
        val json = JSONObject().put("title",title).put("artist",artist).put("state",state)
            .put("position",position.coerceAtLeast(0)/1000*1000).put("duration",duration.coerceAtLeast(0)).toString()
        if (previous != json) { previous = json; pending.set(json) }
    }
    override fun close() { closed = true; process.destroy() }
    companion object {
        fun start(onAction: (String)->Unit): WindowsMediaSession? = runCatching {
            val packaged = System.getProperty("jpackage.app-path")?.let { File(it).parentFile }?.resolve("app/media-session/Groovio.MediaSession.exe")
            val candidate = System.getenv("GROOVIO_MEDIA_SESSION")?.let(::File) ?: packaged ?: return null
            if (!candidate.isFile) return null
            WindowsMediaSession(ProcessBuilder(candidate.absolutePath).redirectError(ProcessBuilder.Redirect.DISCARD).start(),onAction)
        }.getOrNull()
    }
}
