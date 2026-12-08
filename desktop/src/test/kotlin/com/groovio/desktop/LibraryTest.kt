package com.groovio.desktop

import java.nio.file.Files
import kotlin.test.*

class LibraryTest {
    @Test fun libraryRoundTrip() {
        val dir = Files.createTempDirectory("groovio-library").toFile()
        try {
            val file = dir.resolve("library.properties")
            val song = Song("test-id", "A song — with accents", "Artist")
            Library(file).toggle(song)
            assertEquals(listOf(song), Library(file).saved)
            Library(file).toggle(song)
            assertTrue(Library(file).saved.isEmpty())
        } finally { dir.deleteRecursively() }
    }
}
