package com.groovio.windowsfull

import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.*

class WindowsUpdateInstallerTest {
    private fun archive(file: File, names: List<String>) {
        ZipOutputStream(file.outputStream()).use { zip ->
            names.forEach { name -> zip.putNextEntry(ZipEntry(name)); zip.write(byteArrayOf(1,2,3)); zip.closeEntry() }
        }
    }
    @Test fun extractsOnlyCompletePackage() {
        val root=Files.createTempDirectory("groovio-update-test").toFile()
        try {
            val file=File(root,"test.zip")
            val dest=File(root,"stage").apply { mkdirs() }
            archive(file,listOf("Groovio/Groovio.exe","Groovio/app/groovio-original-native.jar","Groovio/runtime/bin/server/jvm.dll","Groovio/app/vlc/libvlc.dll"))
            WindowsUpdateInstaller.extract(file,dest)
            assertTrue(File(dest,"Groovio.exe").isFile)
            assertTrue(File(dest,"app/vlc/libvlc.dll").isFile)
        } finally { root.deleteRecursively() }
    }
    @Test fun rejectsTraversalAndIncompletePackages() {
        val root=Files.createTempDirectory("groovio-update-test").toFile()
        try {
            val file=File(root,"test.zip")
            val dest=File(root,"stage").apply { mkdirs() }
            archive(file,listOf("Groovio/../escaped.txt"))
            assertFails { WindowsUpdateInstaller.extract(file,dest) }
            assertFalse(File(root,"escaped.txt").exists())
            archive(file,listOf("Groovio/Groovio.exe"))
            assertFails { WindowsUpdateInstaller.extract(file,dest) }
        } finally { root.deleteRecursively() }
    }
}
