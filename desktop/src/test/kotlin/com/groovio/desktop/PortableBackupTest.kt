package com.groovio.desktop

import kotlin.test.*

class PortableBackupTest {
    @Test fun onlineMetadataRoundTrip() {
        val song = Song("abcdefghijk", "Title", "Artist")
        val local = Song.local(java.io.File("local.mp3"))
        val result = PortableBackup.decode(PortableBackup.encode(listOf(song, local), mapOf("Mix" to listOf(song)), listOf(song.copy(playedAt = 123456L))))
        assertEquals(listOf(song), result.likes)
        assertEquals(listOf("Mix" to listOf(song)), result.playlists)
        assertEquals(listOf(song.copy(playedAt = 123456L)), result.history)
    }
}
