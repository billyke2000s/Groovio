package com.groovio.app.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AutoBrowseTreeTest {
    @Test fun `playlist nodes round-trip`() {
        assertEquals(42L, AutoBrowseTree.playlistId(AutoBrowseTree.playlistNode(42)))
        assertNull(AutoBrowseTree.playlistId(AutoBrowseTree.LIKED))
        assertNull(AutoBrowseTree.playlistId("groovio:playlist:x"))
    }

    @Test fun `paging`() {
        val items = (1..5).toList()
        assertEquals(listOf(1, 2), AutoBrowseTree.page(items, 0, 2))
        assertEquals(listOf(5), AutoBrowseTree.page(items, 2, 2))
        assertEquals(emptyList<Int>(), AutoBrowseTree.page(items, 3, 2))
        assertEquals(items, AutoBrowseTree.page(items, 0, Int.MAX_VALUE))
    }
}
