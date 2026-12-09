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
        // The original Android parser validates all references before modifying a library.
        val parsed = com.groovio.app.data.LibraryBackup.parse(text)
        val tracks = parsed.tracks.mapNotNull { t ->
            val id=t.mediaId.removePrefix("yt:")
            if (!t.mediaId.startsWith("yt:") || !id.matches(Regex("[A-Za-z0-9_-]{11}"))) null
            else t.mediaId to Song(id,t.title,t.artist.orEmpty(),artwork=t.artworkUri?.takeIf { it.startsWith("https://") })
        }.toMap()
        val likes=parsed.likes.mapNotNull { tracks[it.mediaId] }
        val history=parsed.history.sortedBy { it.playedAt }.mapNotNull { row -> tracks[row.mediaId]?.copy(playedAt=row.playedAt) }
        val lists=parsed.playlists.map { playlist ->
            playlist.name to parsed.entries.filter { it.playlistId==playlist.id }.sortedBy { it.position }.mapNotNull { tracks[it.mediaId] }
        }
        return ImportedLibrary(likes,lists,history)
    }
}
