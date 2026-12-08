package com.groovio.windowsfull
import android.content.Context
import android.net.Uri
import com.groovio.app.offline.PublicMusicFolder
import com.groovio.app.data.TrackEntity
import java.nio.file.Files
import kotlin.test.*

class WindowsFilesTest {
    @Test fun originalMusicImportExportAndBackupFileGrants() {
        val root=Files.createTempDirectory("groovio-files").toFile()
        try {
            val music=root.resolve("Music/Groovio")
            val source=root.resolve("selected.wav").apply{writeBytes("RIFFtestAudio".toByteArray())}
            Context(root.resolve("private"),music).use { ctx ->
                val picker=ctx.contentResolver.grantSelectedFile(source)
                assertNull(ctx.contentResolver.openInputStream(Uri.fromFile(source)))
                val library=PublicMusicFolder(ctx)
                val imported=library.importAudio(picker)
                assertContentEquals(source.readBytes(),ctx.contentResolver.openInputStream(imported)!!.use{it.readBytes()})
                assertEquals(imported.toString(),library.tracks().single().mediaId)
                library.importAudio(picker)
                assertEquals(2,library.tracks().size)
                val track=TrackEntity("yt:test","Song","Artist",null)
                val exported=assertNotNull(library.publish(track,source))
                assertEquals(exported,library.publish(track,source))
                assertEquals(setOf(exported.toString()),library.publishedCopyUris(listOf(track)))
                val backup=root.resolve("backup.json")
                val save=ctx.contentResolver.grantSelectedFile(backup,true)
                ctx.contentResolver.openOutputStream(save)!!.use{it.write("{}".toByteArray())}
                assertEquals("{}",backup.readText())
            }
            Context(root.resolve("private"),music).use { ctx ->
                assertEquals(3,PublicMusicFolder(ctx).tracks().size)
            }
        } finally {root.deleteRecursively()}
    }
}
