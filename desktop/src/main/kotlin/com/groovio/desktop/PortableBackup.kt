package com.groovio.desktop

import org.json.JSONArray
import org.json.JSONObject

internal data class ImportedLibrary(val likes: List<Song>, val playlists: List<Pair<String, List<Song>>>, val history: List<Song>)

internal object PortableBackup {
    private fun valid(s: Song) = s.id.matches(Regex("[A-Za-z0-9_-]{11}"))
    fun encode(likes: List<Song>, lists: Map<String, List<Song>>, history: List<Song>): String {
        val now = System.currentTimeMillis()
        val all = (likes + lists.values.flatten() + history).filter(::valid).distinctBy { it.id }
        val tracks = JSONArray()
        all.forEach { s -> tracks.put(JSONObject().put("id", "yt:${s.id}").put("title", s.title).put("artist", s.artist).put("art", s.artwork.orEmpty())) }
        val favorites = JSONArray()
        likes.filter(::valid).distinctBy { it.id }.forEach { favorites.put(JSONObject().put("id", "yt:${it.id}").put("at", now)) }
        val playlists = JSONArray()
        val entries = JSONArray()
        lists.entries.forEachIndexed { i, (name, songs) ->
            val id = i + 1L
            playlists.put(JSONObject().put("id", id).put("name", name).put("at", now))
            songs.filter(::valid).forEachIndexed { position, s -> entries.put(JSONObject().put("playlist", id).put("position", position).put("id", "yt:${s.id}")) }
        }
        val past = JSONArray()
        history.filter { valid(it) && it.playedAt != null }.forEach { s -> past.put(JSONObject().put("id", "yt:${s.id}").put("at", s.playedAt)) }
        return JSONObject().put("format", "groovio").put("version", 1).put("tracks", tracks).put("likes", favorites).put("playlists", playlists).put("entries", entries).put("history", past).toString(2)
    }
    fun decode(text: String): ImportedLibrary {
        require(text.length <= 8 * 1024 * 1024)
        val root = JSONObject(text)
        require(root.getString("format") == "groovio" && root.getInt("version") == 1)
        fun items(key: String): List<JSONObject> {
            val arr = root.optJSONArray(key) ?: JSONArray()
            require(arr.length() <= 50000) { "Too many backup entries" }
            return (0 until arr.length()).map(arr::getJSONObject)
        }
        val tracks = items("tracks").mapNotNull {
            val id = it.getString("id")
            if (!id.startsWith("yt:")) null else {
                val video = id.removePrefix("yt:")
                require(video.matches(Regex("[A-Za-z0-9_-]{11}"))) { "Invalid track ID" }
                Song(video, it.getString("title").take(2000), it.optString("artist").take(2000), artwork = it.optString("art").takeIf { a -> a.startsWith("https://") })
            }
        }.associateBy { "yt:${it.id}" }
        val likes = items("likes").mapNotNull { tracks[it.getString("id")] }
        val history = items("history").sortedBy { it.optLong("at") }.mapNotNull { row -> tracks[row.getString("id")]?.copy(playedAt = row.getLong("at")) }
        val entries = items("entries").groupBy { it.getLong("playlist") }
        val lists = items("playlists").map { p ->
            p.getString("name").take(200) to entries[p.getLong("id")].orEmpty().sortedBy { it.getInt("position") }.mapNotNull { tracks[it.getString("id")] }
        }
        return ImportedLibrary(likes, lists, history)
    }
}
