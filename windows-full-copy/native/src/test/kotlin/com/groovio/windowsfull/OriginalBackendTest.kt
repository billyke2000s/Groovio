package com.groovio.windowsfull

import android.content.Context
import android.net.ConnectivityManager
import com.groovio.app.data.*
import com.groovio.app.online.*
import com.groovio.app.spoken.SpokenStore
import com.groovio.app.ui.home.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import java.nio.file.Files
import kotlin.test.*

class OriginalBackendTest {
    @Test fun originalSettingsAndCollectionStoresUseWindowsStorage() {
        val root=Files.createTempDirectory("groovio-prefs").toFile()
        try {
            Context(root).use { ctx ->
                val settings=GroovioSettings(ctx)
                settings.setDataSaver(true)
                settings.setEqualizerBands(listOf(1,2,3,4,5))
                settings.setSpokenSpeed(1.4f)
                val again=GroovioSettings(ctx)
                assertTrue(again.dataSaver.value)
                assertEquals(listOf(1,2,3,4,5),again.equalizerBands.value)
                assertEquals(1.4f,again.spokenSpeed.value)
                val card=HomeCardVisibility(ctx)
                card.hide("mixes","daily-1")
                assertFalse(HomeCardVisibility.visible(HomeCardVisibility(ctx).hidden.value,"mixes","daily-1"))
                val song=OnlineTrack("abcdefghijk","Test song","Artist",10000,null)
                val track=onlineTrackEntity(song)
                val history=CollectionHistory(ctx)
                history.record(RecentCollection("test","Test album","Album",null,listOf(track)))
                assertEquals("Test album",CollectionHistory(ctx).recent.value.single().title)
                val mix=PersonalMix("m","Mix","Reason",listOf(song))
                PersonalMixStore(ctx).write("2026-12-08",listOf(mix))
                assertEquals(listOf(mix),PersonalMixStore(ctx).read("2026-12-08"))
                SpokenStore(ctx).save(song,"Podcasts")
                assertTrue(SpokenStore(ctx).saved.value.any { it.track.id == song.id })
                assertTrue(root.resolve("preferences/groovio_settings.json").isFile)
            }
        } finally { root.deleteRecursively() }
    }

    @Test fun originalRoomDaoAndRepositoryPersistLibraryAndQueue() = runBlocking {
        val root=Files.createTempDirectory("groovio-room").toFile()
        try {
            Context(root).use { ctx ->
                val track=TrackEntity("yt:abcdefghijk","Original test track","Artist",null)
                val item=TrackMapping.toMediaItem(track)
                var db=LibraryDatabase.create(ctx)
                try {
                    val library=LibraryRepository(db.dao())
                    library.setFavourite(track,true)
                    library.recordPlay(track)
                    library.recordPlay(track)
                    val playlist=library.createPlaylist("My playlist")
                    library.addToPlaylist(playlist,track)
                    library.saveQueue(listOf(item),0,4500,true,2)
                    assertEquals(listOf(track),library.favourites.first())
                    assertEquals(listOf(track),library.onRepeat().first())
                    assertEquals(track,library.playlistItems(playlist).first().single().track)
                    assertTrue(LibraryBackup.parse(library.exportBackup()).tracks.contains(track))
                } finally { db.close() }
                db=LibraryDatabase.create(ctx)
                try {
                    val library=LibraryRepository(db.dao())
                    assertEquals(listOf(track),library.favourites.first())
                    val queue=assertNotNull(library.loadQueue())
                    assertEquals(item,queue.items.single())
                    assertEquals(4500L,queue.positionMs)
                    assertEquals(true,queue.shuffle)
                    assertEquals(2,queue.repeatMode)
                } finally { db.close() }
            }
        } finally { root.deleteRecursively() }
    }
    @Test fun windowsNetworkAdapterReportsActualTransitions() {
        var state=false to false
        ConnectivityManager({ state },autoPoll=false).use { manager ->
            val events=mutableListOf<String>()
            manager.registerDefaultNetworkCallback(object:ConnectivityManager.NetworkCallback(){
                override fun onAvailable(network: android.net.Network){events.add("online")}
                override fun onCapabilitiesChanged(network:android.net.Network,caps:android.net.NetworkCapabilities){
                    events.add(if(caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_NOT_METERED)) "unmetered" else "metered")
                }
                override fun onLost(network:android.net.Network){events.add("offline")}
            })
            state=true to false; manager.poll()
            state=true to true; manager.poll()
            state=false to false; manager.poll()
            assertEquals(listOf("online","metered","unmetered","offline"),events)
            assertNull(manager.activeNetwork)
        }
    }
}
