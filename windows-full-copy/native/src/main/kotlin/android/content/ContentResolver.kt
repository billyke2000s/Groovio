package android.content

import android.net.Uri
import android.provider.MediaStore
import java.io.*
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.UUID

class ContentValues {
    internal val values=mutableMapOf<String,Any>()
    fun put(key:String,value:String){values[key]=value}
    fun put(key:String,value:Int){values[key]=value}
}
object ContentUris {
    fun withAppendedId(uri:Uri,id:Long)=Uri.parse("$uri/$id")
}
class Cursor(private val columns:Array<String>,private val rows:List<Map<String,Any?>>):AutoCloseable {
    private var position=-1
    fun moveToFirst():Boolean {position=0;return rows.isNotEmpty()}
    fun moveToNext():Boolean {position++;return position in rows.indices}
    fun getColumnIndexOrThrow(key:String)=columns.indexOf(key).also {require(it>=0)}
    fun getString(index:Int):String?=rows[position][columns[index]]?.toString()
    fun getLong(index:Int):Long=(rows[position][columns[index]] as? Number)?.toLong() ?: 0L
    override fun close() {}
}

/** MediaStore's scoped music operations and explicit picker grants, backed by Windows files.
 * No arbitrary file URI is trusted; external files must be selected by the user.
 */
class ContentResolver(private val context:Context) {
    private val base=MediaStore.Audio.Media.EXTERNAL_CONTENT_URI.toString()
    private val grants=context.getSharedPreferences("desktop_file_grants",Context.MODE_PRIVATE)
    private val metadata=context.getSharedPreferences("desktop_music_metadata",Context.MODE_PRIVATE)
    private data class Selection(val file:File,val writable:Boolean)
    private val selections=mutableMapOf<String,Selection>()
    private data class Pending(val file:File,val target:File,val values:Map<String,Any>)
    private val pending=mutableMapOf<Long,Pending>()
    private val pendingBackups=mutableMapOf<String,Pending>()
    private val backupBase=MediaStore.Downloads.EXTERNAL_CONTENT_URI.toString()
    private val root get()=context.musicRoot.canonicalFile
    private val extensions=setOf("mp3","m4a","aac","ogg","opus","flac","wav","webm","mp4")
    @Synchronized fun grantSelectedFile(file:File,writable:Boolean=false):Uri {
        val path=file.canonicalFile
        require(if(writable)path.parentFile?.isDirectory==true else path.isFile)
        val uri=Uri.parse("content://groovio.windows.selected/${UUID.randomUUID()}")
        selections[uri.toString()]=Selection(path,writable)
        return uri
    }
    @Synchronized fun takePersistableUriPermission(uri:Uri,flags:Int) {
        val selection=selections[uri.toString()] ?: return
        if(!selection.writable && selection.file.isFile && flags==Intent.FLAG_GRANT_READ_URI_PERMISSION)
            grants.edit().putString(uri.toString(),selection.file.absolutePath).apply()
    }
    private fun id(file:File):Long {
        val bytes=MessageDigest.getInstance("SHA-256").digest(file.name.lowercase(java.util.Locale.ROOT).toByteArray(Charsets.UTF_8))
        return java.nio.ByteBuffer.wrap(bytes).long and Long.MAX_VALUE
    }
    private fun managed():List<File> = root.listFiles().orEmpty().filter {
        it.isFile && !Files.isSymbolicLink(it.toPath()) && it.canonicalFile.parentFile==root && it.extension.lowercase() in extensions
    }.sortedBy { it.name.lowercase() }
    private fun lookup(uri:Uri):File? {
        val raw=uri.toString()
        if(raw.startsWith("$base/")) {
            val key=raw.removePrefix("$base/").toLongOrNull() ?: return null
            return managed().singleOrNull { id(it)==key }
        }
        if(!raw.startsWith("content://groovio.windows.selected/"))return null
        return selections[raw]?.file ?: grants.getString(raw,null)?.let(::File)?.takeIf { it.isFile }
    }
    /** Readable paths are resolved only after the picker or managed-folder check. */
    @Synchronized fun readableFile(uri:Uri):File?=lookup(uri)?.takeIf {it.isFile}
    private fun row(file:File):Map<String,Any?> {
        val key=id(file).toString()
        return mapOf("_id" to id(file),"_display_name" to file.name,"_size" to file.length(),
            "title" to metadata.getString("$key:title",file.nameWithoutExtension),
            "artist" to metadata.getString("$key:artist",null))
    }
    @Synchronized fun query(uri:Uri,projection:Array<String>,selection:String?,selectionArgs:Array<String>?,sortOrder:String?):Cursor? {
        if(uri.toString()==base) {
            if(selectionArgs?.singleOrNull()!="Music/Groovio/")return Cursor(projection,emptyList())
            return Cursor(projection,managed().map(::row))
        }
        val file=lookup(uri) ?: return null
        return Cursor(projection,listOf(row(file)))
    }
    @Synchronized fun openInputStream(uri:Uri):InputStream?=readableFile(uri)?.inputStream()
    @Synchronized fun openOutputStream(uri:Uri,mode:String="w"):OutputStream? {
        require(mode=="w")
        pendingBackups[uri.toString()]?.let{return it.file.outputStream()}
        val key=uri.toString().takeIf {it.startsWith("$base/")}?.removePrefix("$base/")?.toLongOrNull()
        if(key!=null)return pending[key]?.file?.outputStream()
        return selections[uri.toString()]?.takeIf{it.writable}?.file?.outputStream()
    }
    @Synchronized fun insert(uri:Uri,values:ContentValues):Uri? {
        if(uri.toString()==backupBase) {
            if(values.values["relative_path"]!="Downloads/Groovio/" || values.values["mime_type"]!="application/json" || values.values["is_pending"]!=1)return null
            val name=values.values["_display_name"] as? String ?: return null
            require(name.matches(Regex("groovio-library-[0-9-]+[.]json")))
            val folder=context.backupRoot.canonicalFile.apply{mkdirs()}
            val target=File(folder,name)
            require(!target.exists() && pendingBackups.values.none{it.target==target}){"Backup filename already exists"}
            val temp=Files.createTempFile(folder.toPath(),".groovio-",".part").toFile()
            val key="$backupBase/${UUID.randomUUID()}"
            pendingBackups[key]=Pending(temp,target,values.values.toMap())
            return Uri.parse(key)
        }
        if(uri.toString()!=base || values.values["relative_path"]!="Music/Groovio/" || values.values["is_pending"]!=1)return null
        val raw=values.values["_display_name"] as? String ?: return null
        // Windows reserved names and path syntax must never become a file outside Music/Groovio.
        require(raw.isNotBlank() && raw.none {it in "\\/:*?\"<>|" || it.isISOControl()} && !raw.endsWith(".") && !raw.endsWith(" "))
        require(raw.substringBefore('.').uppercase() !in setOf("CON","PRN","AUX","NUL","COM1","COM2","COM3","COM4","COM5","COM6","COM7","COM8","COM9","LPT1","LPT2","LPT3","LPT4","LPT5","LPT6","LPT7","LPT8","LPT9"))
        require(raw.substringAfterLast('.').lowercase() in extensions)
        root.mkdirs()
        var target=File(root,raw)
        var n=1
        while(target.exists() || pending.values.any {it.target.name.equals(target.name,true)} || managed().any {id(it)==id(target)}) {
            target=File(root,raw.substringBeforeLast('.')+" ($n)."+raw.substringAfterLast('.'));n++
        }
        val key=id(target)
        val temp=Files.createTempFile(root.toPath(),".groovio-",".part").toFile()
        pending[key]=Pending(temp,target,values.values.toMap())
        return ContentUris.withAppendedId(uri,key)
    }
    @Synchronized fun update(uri:Uri,values:ContentValues,selection:String?,args:Array<String>?):Int {
        pendingBackups[uri.toString()]?.let{item->
            if(values.values["is_pending"]!=0 || item.file.length()==0L)return 0
            Files.move(item.file.toPath(),item.target.toPath())
            pendingBackups.remove(uri.toString())
            return 1
        }
        val key=uri.toString().takeIf{it.startsWith("$base/")}?.removePrefix("$base/")?.toLongOrNull() ?: return 0
        val item=pending[key] ?: return 0
        if(values.values["is_pending"]!=0 || item.file.length()==0L)return 0
        // No REPLACE_EXISTING: imported files and user-created files are never overwritten.
        Files.move(item.file.toPath(),item.target.toPath())
        pending.remove(key)
        metadata.edit().putString("$key:title",item.values["title"] as? String)
            .putString("$key:artist",item.values["artist"] as? String).apply()
        return 1
    }
    @Synchronized fun delete(uri:Uri,selection:String?,args:Array<String>?):Int {
        pendingBackups.remove(uri.toString())?.let{return if(it.file.delete())1 else 0}
        // Only rollback of our own pending import/export is implemented, not general deletion.
        val key=uri.toString().takeIf{it.startsWith("$base/")}?.removePrefix("$base/")?.toLongOrNull() ?: return 0
        val item=pending.remove(key) ?: return 0
        return if(item.file.delete())1 else 0
    }
}
