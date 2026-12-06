package com.groovio.app

import android.app.Application
import com.groovio.app.data.GroovioSettings
import com.groovio.app.data.LibraryDatabase
import com.groovio.app.data.LibraryRepository
import com.groovio.app.online.NewPipeDownloader
import com.groovio.app.online.SpotifyImporter
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import com.groovio.app.online.YouTubeMusic
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.Localization
import java.util.Locale

/** App-wide singletons (manual DI). The playback service runs in this same process. */
class GroovioApplication : Application() {

    val connectivity by lazy { com.groovio.app.data.Connectivity(this) }
    val collectionHistory by lazy { com.groovio.app.data.CollectionHistory(this) }
    val collectionImports by lazy { com.groovio.app.offline.CollectionImports(this) }
    val downloads by lazy { com.groovio.app.offline.OfflineStore(this) }
    val effectStatus = MutableStateFlow<String?>(null)
    val playbackNotice = MutableStateFlow<String?>(null)

    /** Enforced by the playback service so it works with the app closed. */
    val sleepTimer = com.groovio.app.playback.SleepTimerController()

    /** A followed show/book to open directly when its spoken feed is shown (Library shortcut). */
    val spokenOpenRequest = MutableStateFlow<String?>(null)

    val spoken by lazy { com.groovio.app.spoken.SpokenStore(this) }

    val settings: GroovioSettings by lazy { GroovioSettings(this) }
    /** Optional YouTube sign-in (cookies stay on this phone, excluded from backups). */
    val youtubeAccount by lazy { com.groovio.app.online.YouTubeAccount.create(this) }
    val youtube: YouTubeMusic by lazy {
        YouTubeMusic(
            dataSaver = { settings.dataSaver.value },
            onlineAllowed = { !settings.offlineOnly.value },
            auth = { origin -> youtubeAccount.authHeaders(origin) },
        )
    }

    /** The player's audio session, for the system equalizer (set by the playback service). */
    @Volatile var audioSessionId: Int = 0
    val spotify: SpotifyImporter by lazy { SpotifyImporter() }

    /** Text shared to Groovio (e.g. a Spotify link), waiting for the UI to pick it up. */
    val sharedText = MutableStateFlow<String?>(null)
    val library: LibraryRepository by lazy { LibraryRepository(LibraryDatabase.create(this).dao()) }

    /** Outlives screens and the service, for short writes that must finish (e.g. saving the queue). */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        val locale = Locale.getDefault()
        NewPipe.init(
            NewPipeDownloader(),
            Localization.fromLocale(locale),
            ContentCountry(locale.country.ifBlank { "GB" }),
        )
    }
}
