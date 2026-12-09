package android.content

import android.net.ConnectivityManager
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.concurrent.ConcurrentHashMap
import org.json.JSONArray
import org.json.JSONObject

/**
 * Narrow Windows implementation of the original application's private-storage APIs.
 * This is not an Android runtime; unsupported services are reported, not fabricated.
 */
open class Context(
    val privateRoot: File = System.getProperty("groovio.smokeRoot")?.let { File(it,"private") } ?: File(System.getenv("LOCALAPPDATA") ?: System.getProperty("user.home"), "Groovio/reference-experimental"),
    val musicRoot: File = System.getProperty("groovio.smokeRoot")?.let { File(it,"music") } ?: File(System.getProperty("user.home"), "Music/Groovio Experimental"),
    val backupRoot: File = System.getProperty("groovio.smokeRoot")?.let { File(it,"downloads") } ?: File(System.getProperty("user.home"), "Downloads/Groovio Experimental")
) : AutoCloseable {
    val filesDir = File(privateRoot, "files").apply { mkdirs() }
    val cacheDir = File(privateRoot, "cache").apply { mkdirs() }
    open val applicationContext: Context get() = this
    open val contentResolver: ContentResolver by lazy { ContentResolver(this) }
    val packageManager = android.content.pm.PackageManager()
    val packageName = "com.groovio.app"
    fun startActivity(intent: Intent) { intent.open(this) }
    private val network = lazy { ConnectivityManager() }
    fun getSharedPreferences(name: String, mode: Int): SharedPreferences {
        require(mode == MODE_PRIVATE)
        require(name.matches(Regex("[a-zA-Z0-9_-]{1,100}")))
        val file = File(privateRoot, "preferences/$name.json").canonicalFile
        return stores.computeIfAbsent(file.path) { SharedPreferences(file) }
    }
    fun getDatabasePath(name: String): File {
        require(name.matches(Regex("[a-zA-Z0-9_.-]{1,100}")) && name != "." && name != "..")
        return File(File(privateRoot, "databases").apply { mkdirs() }, name)
    }
    fun <T> getSystemService(type: Class<T>): T {
        if (type == ConnectivityManager::class.java) return type.cast(network.value)
        if (type == android.media.MediaRouter2::class.java) return type.cast(android.media.MediaRouter2.getInstance(this))
        throw UnsupportedOperationException("Windows platform service unavailable: ${type.name}")
    }
    override fun close() { androidx.work.WorkManager.closeFor(this); if (network.isInitialized()) network.value.close() }
    companion object {
        const val MODE_PRIVATE = 0
        private val stores = ConcurrentHashMap<String, SharedPreferences>()
    }
}

/** Persistent typed preferences. Updates are atomic and concurrent editors merge changes. */
class SharedPreferences internal constructor(private val file: File) {
    private var data = if (file.isFile) JSONObject(file.readText()) else JSONObject()
    @Synchronized fun getBoolean(key: String, default: Boolean) = data.optBoolean(key, default)
    @Synchronized fun getInt(key: String, default: Int) = data.optInt(key, default)
    @Synchronized fun getLong(key: String, default: Long) = data.optLong(key, default)
    @Synchronized fun getFloat(key: String, default: Float) = data.optDouble(key, default.toDouble()).toFloat()
    @Synchronized fun getString(key: String, default: String?): String? =
        if (!data.has(key) || data.isNull(key)) default else data.getString(key)
    @Synchronized fun getStringSet(key: String, default: Set<String>?): Set<String>? {
        val array = data.optJSONArray(key) ?: return default?.toSet()
        return (0 until array.length()).map { array.getString(it) }.toSet()
    }
    fun edit() = Editor(this)
    @Synchronized private fun write(clear: Boolean, changes: Map<String, Any?>): Boolean {
        return try {
            val next = if (clear) JSONObject() else JSONObject(data.toString())
            changes.forEach { (key, value) -> if (value == null) next.remove(key) else next.put(key, value) }
            file.parentFile.mkdirs()
            val tmp = Files.createTempFile(file.parentFile.toPath(), "prefs-", ".tmp")
            try {
                Files.writeString(tmp, next.toString())
                try { Files.move(tmp, file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE) }
                catch (_: java.nio.file.AtomicMoveNotSupportedException) { Files.move(tmp, file.toPath(), StandardCopyOption.REPLACE_EXISTING) }
            } finally { Files.deleteIfExists(tmp) }
            data = next
            true
        } catch (_: java.io.IOException) { false }
    }
    class Editor internal constructor(private val prefs: SharedPreferences) {
        private var clear = false
        private val changes = linkedMapOf<String, Any?>()
        fun putBoolean(key: String, value: Boolean) = apply { changes[key] = value }
        fun putInt(key: String, value: Int) = apply { changes[key] = value }
        fun putLong(key: String, value: Long) = apply { changes[key] = value }
        fun putFloat(key: String, value: Float) = apply { require(value.isFinite()); changes[key] = value.toDouble() }
        fun putString(key: String, value: String?) = apply { changes[key] = value }
        fun putStringSet(key: String, value: Set<String>?) = apply { changes[key] = value?.let { JSONArray(it.toList()) } }
        fun remove(key: String) = apply { changes[key] = null }
        fun clear() = apply { clear = true }
        fun commit() = prefs.write(clear, changes)
        fun apply() { check(commit()) { "Could not save Groovio preferences" } }
    }
}
