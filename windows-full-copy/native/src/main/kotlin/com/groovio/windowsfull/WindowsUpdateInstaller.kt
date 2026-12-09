package com.groovio.windowsfull

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream

/**
 * A separate copy of the existing launcher stages a verified app image in a new user-writable
 * directory. Neither MSI nor Windows Update is involved. The previous image is left intact
 * until the new one has actually opened its interface. No system reboot or elevation.
 */
internal object WindowsUpdateInstaller {
    private val base get() = File(System.getenv("LOCALAPPDATA") ?: System.getProperty("user.home"),"Groovio/native")
    private val versions get() = File(base,"versions")
    private val active get() = File(base,"active-version.txt")
    private val launcher get() = System.getProperty("jpackage.app-path")?.let(::File)?.canonicalFile
    private val versionPattern = Regex("[0-9]+-[0-9]+-[a-f0-9-]+")
    private fun build(): Pair<Long,Int> {
        val value=javaClass.getResourceAsStream("/windows-build.txt")?.bufferedReader()?.use { it.readText().trim() }?.split(":")
        return (value?.getOrNull(0)?.toLongOrNull() ?: 0L) to (value?.getOrNull(1)?.toIntOrNull() ?: 0)
    }
    private fun start(exe: File,vararg args: String)=ProcessBuilder(listOf(exe.absolutePath)+args).directory(exe.parentFile).start()
    fun redirect(): Boolean {
        val current=launcher ?: return false
        val name=runCatching { active.readText().trim() }.getOrNull()?.takeIf { versionPattern.matches(it) } ?: return false
        val parts=name.split("-"); val run=parts[0].toLongOrNull()?:return false; val attempt=parts[1].toIntOrNull()?:return false
        val (oldRun,oldAttempt)=build()
        if(run<oldRun || run==oldRun && attempt<=oldAttempt) return false
        val folder=File(versions,name).canonicalFile
        if(folder.parentFile!=versions.canonicalFile) return false
        val next=File(folder,"Groovio.exe")
        if(!next.isFile || next.canonicalFile==current) return false
        return runCatching { start(next,"--no-redirect"); true }.getOrDefault(false)
    }
    fun launch(archive: File, update: WindowsUpdate) {
        val exe=launcher?.takeIf { it.isFile } ?: error("Use the packaged Windows application to update")
        start(exe,"--apply-update",ProcessHandle.current().pid().toString(),archive.canonicalPath,update.run.toString(),update.attempt.toString(),update.sha256,update.bytes.toString())
    }
    private fun verify(archive: File,sha: String,size: Long) {
        require(sha.matches(Regex("[a-f0-9]{64}")) && size in 1L..512L*1024*1024 && archive.length()==size) { "Invalid update size or digest" }
        val md=MessageDigest.getInstance("SHA-256")
        archive.inputStream().use { input ->
            val buf=ByteArray(65536)
            while(true) { val n=input.read(buf); if(n<0) break; md.update(buf,0,n) }
        }
        check(md.digest().joinToString("") { "%02x".format(it) }==sha) { "Update digest mismatch" }
    }
    internal fun extract(archive: File,destination: File) {
        val root=destination.canonicalFile.toPath()
        var expanded=0L; var entries=0
        ZipInputStream(archive.inputStream().buffered()).use { zip ->
            while(true) {
                val entry=zip.nextEntry ?: break
                require(++entries<=30000) { "Too many files" }
                val name=entry.name.replace('\\','/')
                require(name.startsWith("Groovio/") && !name.contains(':')) { "Unexpected archive path" }
                val relative=name.removePrefix("Groovio/")
                if(relative.isEmpty()) { require(entry.isDirectory); zip.closeEntry(); continue }
                require(relative.split('/').none { it==".." || it=="." }) { "Unsafe archive path" }
                val target=root.resolve(relative).normalize()
                require(target.startsWith(root) && target!=root) { "Unsafe archive path" }
                if(entry.isDirectory) Files.createDirectories(target)
                else {
                    Files.createDirectories(target.parent)
                    Files.newOutputStream(target,java.nio.file.StandardOpenOption.CREATE_NEW,java.nio.file.StandardOpenOption.WRITE).use { out ->
                        val buf=ByteArray(65536)
                        while(true) {
                            val n=zip.read(buf); if(n<0) break
                            expanded+=n; require(expanded<=2L*1024*1024*1024) { "Expanded archive too large" }
                            out.write(buf,0,n)
                        }
                    }
                }
                zip.closeEntry()
            }
        }
        require(File(destination,"Groovio.exe").isFile && File(destination,"app/groovio-original-native.jar").isFile &&
            File(destination,"runtime/bin/server/jvm.dll").isFile && File(destination,"app/vlc/libvlc.dll").isFile) { "Incomplete Groovio package" }
    }
    fun apply(args: List<String>) {
        require(args.size==6)
        val parent=args[0].toLong(); val archive=File(args[1]).canonicalFile
        val run=args[2].toLong(); val attempt=args[3].toInt()
        val (currentRun,currentAttempt)=build()
        require(run>currentRun || run==currentRun && attempt>currentAttempt) { "Not a newer update" }
        val downloadRoot=File(System.getenv("LOCALAPPDATA") ?: System.getProperty("user.home"),"Groovio/native/cache/updates").canonicalFile
        require(archive.parentFile==downloadRoot && archive.isFile)
        val previous=launcher ?: error("Packaged launcher missing")
        ProcessHandle.of(parent).ifPresent { p -> if(p.isAlive) p.onExit().get(45,TimeUnit.SECONDS) }
        var staged: File?=null
        var child: Process?=null
        try {
            verify(archive,args[4],args[5].toLong())
            versions.mkdirs()
            val folder=Files.createTempDirectory(versions.toPath(),"$run-$attempt-").toFile()
            // Rename random suffix to a restricted UUID so a pointer cannot escape the versions directory.
            val target=File(versions,"$run-$attempt-${java.util.UUID.randomUUID()}")
            staged=folder
            extract(archive,folder)
            Files.move(folder.toPath(),target.toPath()); staged=target
            val ready=File(target,".groovio-ready")
            ready.delete()
            child=start(File(target,"Groovio.exe"),"--post-update")
            val deadline=System.nanoTime()+40_000_000_000L
            while(!ready.isFile && child.isAlive && System.nanoTime()<deadline) Thread.sleep(200)
            check(ready.isFile && child.isAlive) { "New version did not open; keeping previous version" }
            val marker=File.createTempFile("active-",".txt",base)
            marker.writeText(target.name)
            try { Files.move(marker.toPath(),active.toPath(),StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE) }
            catch(_:java.nio.file.AtomicMoveNotSupportedException) { Files.move(marker.toPath(),active.toPath(),StandardCopyOption.REPLACE_EXISTING) }
            archive.delete()
            NativeUpdateLog.note("Application updated to $run:$attempt; Windows was not restarted")
        } catch(e:Throwable) {
            NativeUpdateLog.error(e)
            child?.let { if(it.isAlive) { it.destroyForcibly(); it.waitFor(10,TimeUnit.SECONDS) } }
            staged?.deleteRecursively()
            runCatching { start(previous,"--no-redirect") }
            throw e
        }
    }
    fun signalReady() { launcher?.parentFile?.let { File(it,".groovio-ready").writeText("ready") } }
}
