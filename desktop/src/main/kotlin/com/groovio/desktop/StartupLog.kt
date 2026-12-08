package com.groovio.desktop

import java.io.File
import java.io.PrintWriter
import java.time.Instant
import java.util.concurrent.atomic.AtomicReference

internal object StartupLog {
    private val directory = File(System.getenv("LOCALAPPDATA") ?: System.getProperty("user.home"),"Groovio/logs")
    val file = File(directory,"startup.log")
    private val marker = File(directory,"starting")
    val failure = AtomicReference<Throwable?>()
    fun init() {
        runCatching {
            directory.mkdirs()
            if(file.length()>2*1024*1024) {
                File(directory,"startup.previous.log").delete()
                file.renameTo(File(directory,"startup.previous.log"))
            }
        }
        Thread.setDefaultUncaughtExceptionHandler { _,e -> error(e) }
        note("Process ${ProcessHandle.current().pid()}, Java ${System.getProperty("java.version")}, Windows ${System.getProperty("os.version")}")
    }
    @Synchronized fun note(message: String) { runCatching { directory.mkdirs(); file.appendText("${Instant.now()} $message\n") } }
    @Synchronized fun error(e: Throwable) {
        failure.compareAndSet(null,e)
        runCatching { directory.mkdirs(); file.appendText("${Instant.now()} Error:\n"); file.appendText(java.io.StringWriter().also { e.printStackTrace(PrintWriter(it)) }.toString()) }
    }
    fun previousStartupFailed()=marker.isFile
    fun beginStartup() { runCatching { directory.mkdirs(); marker.writeText("starting") } }
    fun ready() { runCatching { marker.delete() }; note("Application interface ready") }
}
