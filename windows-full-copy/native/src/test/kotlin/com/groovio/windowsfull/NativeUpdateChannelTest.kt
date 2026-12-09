package com.groovio.windowsfull
import android.content.Context
import android.content.ContentValues
import android.provider.MediaStore
import java.nio.file.Files
import kotlin.test.*

class NativeUpdateChannelTest {
    @Test fun onlyNativeWindowsPackagesAreSelected(){
        val sha="a".repeat(64)
        fun release(tag:String,name:String)="""{"draft":false,"tag_name":"$tag","assets":[{"name":"$name","browser_download_url":"https://github.com/billyke2000s/Groovio/releases/download/$tag/$name","digest":"sha256:$sha","size":1234}]}"""
        val target="Groovio-Native-Windows-x64-update.zip"
        val json="["+listOf(release("v0.1.999","app.apk"),release("windows-preview-999-1","Groovio-Windows-x64-portable.zip"),release("windows-native-100-1",target),release("windows-native-101-1",target)).joinToString(",")+"]"
        val update=assertNotNull(WindowsUpdates.parse(json,100,1))
        assertEquals(101L,update.run)
        assertNull(WindowsUpdates.parse(json,101,1))
    }
    @Test fun originalUpdateBackupUsesScopedDownloadsFolder(){
        val root=Files.createTempDirectory("groovio-backup").toFile()
        try{
            Context(root.resolve("private"),root.resolve("music"),root.resolve("backup")).use{ctx->
                val values=ContentValues().apply{
                    put(MediaStore.MediaColumns.RELATIVE_PATH,"Downloads/Groovio/")
                    put(MediaStore.MediaColumns.DISPLAY_NAME,"groovio-library-20261209-000000-000.json")
                    put(MediaStore.MediaColumns.MIME_TYPE,"application/json")
                    put(MediaStore.MediaColumns.IS_PENDING,1)
                }
                val resolver=ctx.contentResolver
                val uri=assertNotNull(resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,values))
                resolver.openOutputStream(uri)!!.use{it.write("{}".toByteArray())}
                assertEquals(1,resolver.update(uri,ContentValues().apply{put(MediaStore.MediaColumns.IS_PENDING,0)},null,null))
                assertEquals("{}",root.resolve("backup/groovio-library-20261209-000000-000.json").readText())
            }
        }finally{root.deleteRecursively()}
    }
}
