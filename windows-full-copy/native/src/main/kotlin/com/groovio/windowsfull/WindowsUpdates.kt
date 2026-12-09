package com.groovio.windowsfull

import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

internal data class WindowsUpdate(val run: Long, val attempt: Int, val url: String, val sha256: String, val bytes: Long)

internal class WindowsUpdates(private val http: OkHttpClient) {
    companion object {
        private const val api = "https://api.github.com/repos/billyke2000s/Groovio/releases?per_page=100"
        private const val name = "Groovio-Native-Windows-x64-update.zip"
        private val tag = Regex("windows-native-([0-9]+)-([0-9]+)")
        private val checksum = Regex("[a-f0-9]{64}")
        internal fun parse(json: String, currentRun: Long, currentAttempt: Int): WindowsUpdate? {
            val releases = JSONArray(json)
            return (0 until releases.length()).mapNotNull { i ->
                val release = releases.getJSONObject(i)
                if (release.optBoolean("draft")) return@mapNotNull null
                val label = release.optString("tag_name")
                val match = tag.matchEntire(label) ?: return@mapNotNull null
                val run = match.groupValues[1].toLongOrNull() ?: return@mapNotNull null
                val attempt = match.groupValues[2].toIntOrNull() ?: return@mapNotNull null
                if (run < currentRun || (run == currentRun && attempt <= currentAttempt)) return@mapNotNull null
                val assets = release.optJSONArray("assets") ?: return@mapNotNull null
                for (n in 0 until assets.length()) {
                    val asset = assets.getJSONObject(n)
                    if (asset.optString("name") != name) continue
                    val url = "https://github.com/billyke2000s/Groovio/releases/download/$label/$name"
                    if (asset.optString("browser_download_url") != url) continue
                    val hash = asset.optString("digest").removePrefix("sha256:")
                    val size = asset.optLong("size")
                    if (!checksum.matches(hash) || size !in 1L..(512L * 1024 * 1024)) continue
                    return@mapNotNull WindowsUpdate(run, attempt, url, hash, size)
                }
                null
            }.maxWithOrNull(compareBy<WindowsUpdate> { it.run }.thenBy { it.attempt })
        }
    }
    fun latest(): WindowsUpdate? {
        val version = javaClass.getResourceAsStream("/windows-build.txt")?.bufferedReader()?.use { it.readText().trim() }?.split(":")
        val run = version?.getOrNull(0)?.toLongOrNull() ?: 0L
        val attempt = version?.getOrNull(1)?.toIntOrNull() ?: 0
        return http.newCall(Request.Builder().url(api).header("Accept", "application/vnd.github+json").build()).execute().use { r ->
            check(r.isSuccessful) { "HTTP ${r.code}" }
            parse(r.body?.string() ?: "[]", run, attempt)
        }
    }
    fun download(update: WindowsUpdate, dir: File, progress: (Int) -> Unit): File {
        dir.mkdirs()
        val temp = File.createTempFile("groovio-update-", ".part", dir)
        val target = File(dir, "Groovio-${update.run}-${update.attempt}.zip")
        try {
            val sha = MessageDigest.getInstance("SHA-256")
            var size = 0L
            http.newCall(Request.Builder().url(update.url).build()).execute().use { r ->
                check(r.isSuccessful && r.request.url.isHttps) { "Update download failed" }
                val body = r.body ?: error("Empty response")
                body.byteStream().use { source -> temp.outputStream().use { out ->
                    val buffer = ByteArray(65536)
                    var last = -1
                    while (true) {
                        val count = source.read(buffer)
                        if (count < 0) break
                        size += count
                        check(size <= update.bytes) { "Archive exceeds declared size" }
                        sha.update(buffer, 0, count); out.write(buffer, 0, count)
                        val percent = (size * 100 / update.bytes).toInt()
                        if (percent != last) { last = percent; progress(percent) }
                    }
                } }
            }
            check(size == update.bytes) { "Incomplete update archive" }
            val actual = sha.digest().joinToString("") { "%02x".format(it) }
            check(actual == update.sha256) { "Update archive checksum mismatch" }
            temp.inputStream().use { check(it.read() == 80 && it.read() == 75 && it.read() == 3 && it.read() == 4) { "Not a ZIP archive" } }
            Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
            return target
        } finally { temp.delete() }
    }
}
