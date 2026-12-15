package com.groovio.desktop

import com.groovio.app.online.*
import com.groovio.app.playback.PlayerUiState
import com.groovio.app.playback.QueueEntry
import com.groovio.app.playback.SleepTimerController
import com.groovio.app.data.PlaylistSummary
import com.groovio.app.data.TrackEntity
import com.groovio.app.data.RecentCollection
import com.groovio.app.ui.home.HomeScreen
import com.groovio.app.ui.GroovioBottomBar
import com.groovio.app.ui.Tab
import com.groovio.app.ui.library.*
import com.groovio.app.ui.browse.CollectionDetailScreen
import com.groovio.app.data.PlaylistItem
import com.groovio.app.spoken.SpokenCollection
import com.groovio.app.spoken.SpokenItem
import kotlinx.coroutines.flow.Flow
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import com.groovio.app.ui.home.HomeCardPolicy
import com.groovio.app.ui.home.PersonalMix
import com.groovio.app.ui.home.RelatedShelf
import com.groovio.app.ui.home.DiscoverShelf
import com.groovio.app.ui.search.SearchController
import com.groovio.app.ui.search.SearchState
import com.groovio.app.ui.search.SharedSearchScreen
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import com.groovio.app.ui.player.*
import com.groovio.app.ui.theme.GroovioTheme
import androidx.compose.ui.awt.ComposePanel
import androidx.compose.runtime.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Box as ComposeBox
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.Modifier
import com.groovio.app.ui.theme.GroovioColors
import com.groovio.app.lyrics.*
import com.groovio.app.playback.EqualizerPresets
import com.groovio.app.offline.AudioTransfer
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.Localization
import uk.co.caprica.vlcj.factory.MediaPlayerFactory
import uk.co.caprica.vlcj.player.base.MediaPlayer
import uk.co.caprica.vlcj.player.base.MediaPlayerEventAdapter
import java.awt.*
import java.awt.event.*
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Locale
import java.util.Properties
import java.util.concurrent.Executors
import javax.swing.*
import javax.swing.border.EmptyBorder
import javax.sound.sampled.*
import kotlin.math.*

internal data class Song(val id: String, val title: String, val artist: String = "", val file: String = "", val duration: Long? = null, val artwork: String? = null, val spoken: Boolean = false, val playedAt: Long? = null, val spokenType: String? = null) {
    override fun toString() = if (artist.isBlank()) title else "$title  —  $artist"
    companion object {
        fun online(t: OnlineTrack) = Song(t.id, t.title, t.artist.orEmpty(), duration = t.durationMs, artwork = t.thumbnailUrl)
        fun local(f: File) = Song(f.absolutePath, f.nameWithoutExtension, file = f.absolutePath)
    }
}

internal class Library(private val file: File) {
    val saved = mutableListOf<Song>()
    init {
        if (file.isFile) runCatching {
            val p = Properties().apply { file.inputStream().use { load(it) } }
            val count = p.getProperty("count", "0").toInt().coerceIn(0, 100000)
            repeat(count) { i ->
                val id = p.getProperty("$i.id") ?: return@repeat
                saved += Song(id, p.getProperty("$i.title", id), p.getProperty("$i.artist", ""), p.getProperty("$i.file", ""), p.getProperty("$i.duration")?.toLongOrNull(), p.getProperty("$i.artwork")?.takeIf { it.isNotBlank() }, p.getProperty("$i.spoken") == "true", p.getProperty("$i.playedAt")?.toLongOrNull(), p.getProperty("$i.spokenType")?.takeIf { it in listOf("Podcasts","Audiobooks") })
            }
        }
    }
    fun toggle(song: Song) {
        val next = saved.toMutableList()
        if (!next.removeAll { it.id == song.id && it.file == song.file }) next += song
        replace(next)
    }
    fun add(song: Song) {
        replace(saved.filterNot { it.id == song.id && it.file == song.file } + song)
    }
    fun recordPlay(song: Song) {
        val time = System.currentTimeMillis()
        replace((saved.filter { (it.playedAt ?: time) >= time - 180L * 24 * 60 * 60 * 1000 } + song.copy(playedAt = time)).takeLast(10000))
    }
    fun replace(next: List<Song>) {
        file.parentFile.mkdirs()
        val p = Properties()
        p["count"] = next.size.toString()
        next.forEachIndexed { i, s ->
            p["$i.id"] = s.id; p["$i.title"] = s.title; p["$i.artist"] = s.artist; p["$i.file"] = s.file; p["$i.duration"] = s.duration?.toString().orEmpty(); p["$i.artwork"] = s.artwork.orEmpty(); p["$i.spoken"] = s.spoken.toString(); p["$i.playedAt"] = s.playedAt?.toString().orEmpty(); p["$i.spokenType"] = s.spokenType.orEmpty()
        }
        val temp = File.createTempFile("library-", ".tmp", file.parentFile)
        try {
            temp.outputStream().use { p.store(it, "Groovio desktop library") }
            try { Files.move(temp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE) }
            catch (_: java.nio.file.AtomicMoveNotSupportedException) {
                Files.move(temp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
            saved.clear(); saved.addAll(next)
        } finally { temp.delete() }
    }
}

private fun setupVlc() {
    val packaged = System.getProperty("jpackage.app-path")?.let { File(it).parentFile }?.resolve("app/vlc")
    val candidates = listOfNotNull(System.getenv("GROOVIO_VLC_DIR")?.let(::File), packaged)
    val vlc = candidates.firstOrNull { File(it, "libvlc.dll").isFile && File(it, "plugins").isDirectory }
    if (vlc != null) System.setProperty("jna.library.path", vlc.absolutePath)
}

private val bg = Color(18, 18, 21)
private val panel = Color(31, 31, 37)
private val textColor = Color(242, 242, 245)
private val coral = Color(255, 116, 112)
private fun uiDefaults() {
    UIManager.setLookAndFeel(UIManager.getCrossPlatformLookAndFeelClassName())
    for (key in listOf("Panel.background", "Viewport.background", "List.background", "TextField.background", "Button.background", "Slider.background", "ScrollPane.background"))
        UIManager.put(key, panel)
    for (key in listOf("Label.foreground", "List.foreground", "TextField.foreground", "Button.foreground", "Slider.foreground"))
        UIManager.put(key, textColor)
    UIManager.put("List.selectionBackground", Color(100, 54, 59))
    UIManager.put("List.selectionForeground", textColor)
    UIManager.put("TextField.caretForeground", textColor)
    UIManager.put("Button.font", Font("SansSerif", Font.PLAIN, 14))
    UIManager.put("Label.font", Font("SansSerif", Font.PLAIN, 14))
    UIManager.put("List.font", Font("SansSerif", Font.PLAIN, 16))
    UIManager.put("TextField.font", Font("SansSerif", Font.PLAIN, 16))
}

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
private class Desktop(private val factory: MediaPlayerFactory, private val testMode: Boolean = false, private val safeMode: Boolean = false) : JFrame("Groovio") {
    private val nativeSettingsRevision = mutableIntStateOf(0)
    private val libraryComposed = java.util.concurrent.atomic.AtomicBoolean(false)
    private val settingsComposed = java.util.concurrent.atomic.AtomicBoolean(false)
    private val nativePage = mutableStateOf("home")
    private var priorPage = "home"
    private val nativeLibraryView = mutableStateOf(LibraryView.ROOT)
    private val nativeTracks = mutableStateOf<List<Song>>(emptyList())
    private val nativeTitle = mutableStateOf("Music")
    private val nativeStatus = mutableStateOf("")
    private var nativePanel: ComposePanel? = null
    private val libraryLikes = MutableStateFlow<List<TrackEntity>>(emptyList())
    private val libraryRecent = MutableStateFlow<List<TrackEntity>>(emptyList())
    private val libraryLists = MutableStateFlow<List<PlaylistSummary>>(emptyList())
    private val libraryRepeat = MutableStateFlow<List<TrackEntity>>(emptyList())
    private val libraryForgotten = MutableStateFlow<List<TrackEntity>>(emptyList())
    private val libraryCollections = MutableStateFlow<List<RecentCollection>>(emptyList())
    private val libraryFollowed = MutableStateFlow<List<SpokenCollection>>(emptyList())
    private val librarySavedSpoken = MutableStateFlow<List<SpokenItem>>(emptyList())
    private val playlistRows = MutableStateFlow<Map<Long,List<PlaylistItem>>>(emptyMap())
    private val collectionDownloads = mutableStateOf(CollectionDownloadState())
    private val homeComposed = java.util.concurrent.atomic.AtomicBoolean(false)
    private val searchComposed = java.util.concurrent.atomic.AtomicBoolean(false)
    private val miniComposed = java.util.concurrent.atomic.AtomicBoolean(false)
    fun uiReady() = safeMode || homeComposed.get() && miniComposed.get()
    private val player = factory.mediaPlayers().newMediaPlayer()
    @Volatile private var offline = false
    @Volatile private var dataSaver = false
    private val music = YouTubeMusic(dataSaver = { dataSaver }, onlineAllowed = { !offline })
    private val spotify = SpotifyImporter()
    private val dataDir = if (testMode) Files.createTempDirectory("groovio-ui-test").toFile() else File(System.getenv("APPDATA") ?: System.getProperty("user.home"), "Groovio/desktop")
    private val lyricsRepository = LyricsRepository(File(dataDir, "lyrics"))
    private val downloadLibrary = Library(File(dataDir, "downloads.properties"))
    private val history = Library(File(dataDir, "history.properties"))
    private val playlists = File(dataDir, "playlists").apply { mkdirs() }
    private val http = OkHttpClient.Builder().connectTimeout(15, java.util.concurrent.TimeUnit.SECONDS).readTimeout(30, java.util.concurrent.TimeUnit.SECONDS).build()
    private val art = JLabel().apply { preferredSize = Dimension(152, 152); horizontalAlignment = SwingConstants.CENTER }
    private val eq = factory.equalizer().newEqualizer()
    private var sleepAt = 0L
    private val mode = JComboBox(arrayOf("Songs", "Albums", "Playlists", "Podcasts / audiobooks", "Artist"))
    private var lyricDialog: JDialog? = null
    private var lyricTimer: Timer? = null
    private var artGeneration = 0
    private var currentPlaylist: Library? = null
    private var playlistFile: File? = null
    private val preferences = java.util.prefs.Preferences.userRoot().node(if (testMode) "com/groovio/test-${java.util.UUID.randomUUID()}" else "com/groovio/desktop")
    private val queueStore = Library(File(dataDir, "queue.properties"))
    private val followed = Library(File(dataDir, "spoken.properties"))
    private val spokenCollections = Library(File(dataDir, "spoken-collections.properties"))
    private val spokenProgress = Library(File(dataDir, "spoken-progress.properties"))
    private var activeSpokenCollection: Song? = null
    private var spokenKind = "Podcasts"
    private var mediaSession: WindowsMediaSession? = null
    private var lastProgressSave = 0L
    private var pendingSeek = -1L
    private var normalise = false
    private var autoplay = true
    private var skipFailed = false
    private var prepareNext = false
    private var downloadsEnabled = true
    private var spokenSpeed = 1f
    private var eqEnabled = false
    @Volatile private var unmeteredOnly = true
    @Volatile private var highResolutionArt = false
    @Volatile private var networkUnmetered = false
    private var networkCheckedAt = 0L
    private var landscapeMode = "off"
    private var fullPlayer: JDialog? = null
    private var fullArt: JLabel? = null
    private var fullImage: java.awt.image.BufferedImage? = null
    private var fullTimer: Timer? = null
    private var visualPlayer: uk.co.caprica.vlcj.player.embedded.EmbeddedMediaPlayer? = null
    private var visualCanvas: Canvas? = null
    private var visualCards: JPanel? = null
    private var visualRequest = 0
    private var visualSong: String? = null
    private var consecutiveFailures = 0
    private var playbackRetries = 0
    private var acceptPlaybackErrors = false
    private var prefetchId: String? = null
    private var fadeIn = false
    private var playbackStarted = false
    private var currentDownloadView = false
    private var queueView = false
    private val localLibrary by lazy { Library(File(dataDir, "local-files.properties")) }
    private val searchHistory by lazy { Library(File(dataDir, "searches.properties")) }
    private val recentCollections by lazy { Library(File(dataDir, "collections.properties")) }
    private val downloadJobs = java.util.concurrent.ConcurrentHashMap<String, DownloadTask>()
    private val downloadExecutor = Executors.newSingleThreadExecutor { r -> Thread(r, "groovio-download").apply { isDaemon = true } }
    private data class DownloadTask(val song: Song, val playAfter: Boolean, @Volatile var progress: Int = 0, @Volatile var state: String = "Queued", @Volatile var cancelled: Boolean = false, @Volatile var future: java.util.concurrent.Future<*>? = null)
    private var trayIcon: TrayIcon? = null
    private var closeToTray = true
    private var chosenOutput: String? = null
    private var fadeSeconds = 0
    private var videoWindow: JDialog? = null
    private var videoPlayer: uk.co.caprica.vlcj.player.embedded.EmbeddedMediaPlayer? = null
    private var videoGeneration = 0
    private var cachedMixDay = ""
    private var cachedMixes = emptyList<Pair<String, List<Song>>>()
    private val io = Executors.newFixedThreadPool(3) { r -> Thread(r, "groovio-network").apply { isDaemon = true } }
    private val library = Library(File(dataDir, "library.properties"))
    private val songs = DefaultListModel<Song>()
    private val mainCards = JPanel(CardLayout())
    private val home = JPanel(BorderLayout())
    private var homePanel: ComposePanel? = null
    private var searchPanel: ComposePanel? = null
    private val searchScope = CoroutineScope(SupervisorJob()+Dispatchers.Main)
    private val searchRefresh = MutableStateFlow(0L)
    private val searchOffline = mutableStateOf(false)
    private val searchController by lazy { SearchController(
        music,spotify,searchScope,searchRefresh.map { Unit },
        isOffline={ offline },signedIn={ false },
        offlineSearch={ q ->
            val downloaded=downloadLibrary.saved.filter { File(it.file).isFile && (it.title+" "+it.artist).contains(q,true) }
            val local=localLibrary.saved.filter { File(it.file).isFile && (it.title+" "+it.artist).contains(q,true) }
            SearchState(query=q,results=downloaded.map { OnlineTrack(it.id,it.title,it.artist,it.duration,it.artwork) },phone=local.map(::trackModel))
        }
    ) }
    private val homeRecent = mutableStateOf<List<Song>>(emptyList())
    private val homeLikes = mutableIntStateOf(0)
    private val homeCollections = mutableStateOf<List<RecentCollection>>(emptyList())
    private val homeMixes = mutableStateOf<List<PersonalMix>>(emptyList())
    private val homeRelated = mutableStateOf<RelatedShelf?>(null)
    private val homeDiscover = mutableStateOf<List<DiscoverShelf>>(emptyList())
    private val homeChart = mutableStateOf<SpotifyCollection?>(null)
    private val homeHidden = mutableStateOf<Set<String>>(emptySet())
    private var homeLoadAt = 0L
    private var homeLoading = false
    private val pageTitle = JLabel("Home")
    private var homeVisible = false
    private val results = JList(songs)
    private val search = JTextField()
    private val status = JLabel("Search for music or open a local audio file.")
    private val title = JLabel("Nothing playing")
    private val info = JLabel(" ")
    private val play = JButton("Play")
    private val seek = JSlider(0, 1000, 0)
    private val volume = JSlider(0, 100, 80)
    private val clock = JLabel("0:00 / 0:00")
    private val repeat = JButton("Repeat off")
    private var repeatMode = 0
    private var shuffleOrder = emptyList<Int>()
    private var shuffleQueue = emptyList<Song>()
    private val shuffle = JCheckBox("Shuffle")
    private var queue = listOf<Song>()
    private var index = -1
    private var generation = 0
    private var searchGeneration = 0
    @Volatile private var closing = false
    private var resolving = false
    private var current: Song? = null
    private var adjusting = false
    private var seekWasDragging = false
    private val sharedState = mutableStateOf(PlayerUiState())
    private val sharedPosition = mutableLongStateOf(0L)
    private val sharedLiked = mutableStateOf(false)
    private val sharedPlaylists = mutableStateOf<List<PlaylistSummary>>(emptyList())
    private val sharedArtPolicy = mutableStateOf(DesktopArtPolicy(File(dataDir,"artwork"),true,false))
    private val sharedSleep = SleepTimerController()
    private var sharedWindow: JDialog? = null
    private var miniPanel: ComposePanel? = null
    private val timer = Timer(350) { updateProgress() }

    init {
        defaultCloseOperation = DO_NOTHING_ON_CLOSE
        minimumSize = Dimension(780, 520)
        size = Dimension(1120, 720)
        setLocationRelativeTo(null)
        val root = JPanel(BorderLayout(16, 16)).apply {
            background = bg; border = EmptyBorder(20, 20, 20, 20)
        }
        contentPane = root
        iconImage = WindowsBrand.image(64)
        val brand = JLabel("Groovio").apply { foreground = coral; font = Font("SansSerif", Font.BOLD, 32) }
        val nav = JPanel().apply {
            layout = BoxLayout(this, BoxLayout.Y_AXIS)
            border = EmptyBorder(16, 12, 16, 12)
            minimumSize = Dimension(185, 0)
            add(brand); add(Box.createVerticalStrut(24))
            add(button("Home") { showHome() }); add(Box.createVerticalStrut(8))
            add(button("Search") { openSharedSearch() }); add(Box.createVerticalStrut(8))
            add(button("Last Groove") { recentSearches() }); add(Box.createVerticalStrut(8))
            add(button("Recent collections") { collectionHistory() }); add(Box.createVerticalStrut(8))
            add(button("Jump back in") { currentPlaylist = null; searchGeneration++; show(history.saved.asReversed().filterNot { it.spoken }.distinctBy { it.id }.take(50)); status.text = "Jump back in" }); add(Box.createVerticalStrut(8))
            add(button("Daily Mixes") { mixes() }); add(Box.createVerticalStrut(8))
            add(button("On Repeat") { onRepeat() }); add(Box.createVerticalStrut(8))
            add(button("Forgotten favourites") { forgotten() }); add(Box.createVerticalStrut(8))
            add(button("More like this") { related() }); add(Box.createVerticalStrut(8))
            add(button("Discover") { discover() }); add(Box.createVerticalStrut(8))
            add(button("Podcasts") { spokenBrowse("Podcasts") }); add(Box.createVerticalStrut(8))
            add(button("Audiobooks") { spokenBrowse("Audiobooks") }); add(Box.createVerticalStrut(8))
            add(button("Followed shows") { showFollowed() }); add(Box.createVerticalStrut(8))
            add(button("Your Library") { showLibrary() }); add(Box.createVerticalStrut(8))
            add(button("Open audio files") { openFiles() }); add(Box.createVerticalStrut(8))
            add(button("Local files") { currentPlaylist = null; searchGeneration++; show(localLibrary.saved.filter { File(it.file).isFile }); status.text = "Imported local audio" }); add(Box.createVerticalStrut(8))
            add(button("Playlists") { choosePlaylist() }); add(Box.createVerticalStrut(8))
            add(button("Downloads") { currentPlaylist = null; searchGeneration++; show(downloadLibrary.saved.filter { File(it.file).isFile }); currentDownloadView = true; status.text = "Offline downloads" }); add(Box.createVerticalStrut(8))
            add(button("Download activity") { downloadActivity() }); add(Box.createVerticalStrut(8))
            add(button("History") { currentPlaylist = null; searchGeneration++; show(history.saved.asReversed().filterNot { it.spoken }.distinctBy { it.id }); status.text = "Recently played" }); add(Box.createVerticalStrut(8))
            add(button("UK charts") { chart() }); add(Box.createVerticalStrut(8))
            add(button("Settings") { settings() }); add(Box.createVerticalStrut(8))
            add(button("Library backup") { backupMenu() }); add(Box.createVerticalStrut(8))
            add(button("Check updates") { checkUpdates() }); add(Box.createVerticalStrut(8))
            add(art); add(Box.createVerticalGlue())
            add(JLabel("Windows preview"))
        }
        root.add(JScrollPane(nav, JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED, JScrollPane.HORIZONTAL_SCROLLBAR_NEVER).apply {
            preferredSize = Dimension(205, 0); border = null
        }, BorderLayout.WEST)
        val center = JPanel(BorderLayout(8, 12)).apply { border = EmptyBorder(14, 14, 14, 14) }
        val searchRow = JPanel(BorderLayout(8, 0)).apply {
            add(mode, BorderLayout.WEST); add(search, BorderLayout.CENTER); add(button("Search music") { runSearch() }, BorderLayout.EAST)
        }
        search.toolTipText = "Song, artist or YouTube video link"
        search.addActionListener { runSearch() }
        center.add(JPanel(BorderLayout(0, 8)).apply { pageTitle.font = Font("SansSerif", Font.BOLD, 24); add(pageTitle, BorderLayout.NORTH); add(searchRow, BorderLayout.CENTER) }, BorderLayout.NORTH)
        results.selectionMode = ListSelectionModel.SINGLE_SELECTION
        val songMenu = JPopupMenu()
        fun menu(label: String, action: (Song) -> Unit) {
            songMenu.add(JMenuItem(label).apply { addActionListener { results.selectedValue?.let(action) } })
        }
        menu("Play") { playSelected() }
        menu("Play next") { song ->
            val next = queue.toMutableList()
            next.add((index + 1).coerceIn(0, next.size), song)
            queue = next
            if (queueView) showQueue()
            status.text = "Playing next: ${song.title}"
        }
        menu("Add to queue") { song -> queue = queue + song; if (queueView) showQueue(); status.text = "Added to queue" }
        menu("Save / unsave") { toggleSave(it) }
        menu("Add to playlist") { choosePlaylist(it) }
        menu("Download") { download(it) }
        menu("Download & play") { download(it, true) }
        menu("Go to artist") { song ->
            if (song.artist.isNotBlank()) { search.text = song.artist.substringBefore(',').trim(); mode.selectedIndex = 4; runSearch() }
        }
        menu("Copy song link") { song ->
            if (song.id.matches(Regex("[A-Za-z0-9_-]{11}"))) {
                runCatching { Toolkit.getDefaultToolkit().systemClipboard.setContents(java.awt.datatransfer.StringSelection("https://www.youtube.com/watch?v=${song.id}"), null) }
                    .onSuccess { status.text = "Song link copied" }.onFailure { status.text = "Clipboard unavailable" }
            } else status.text = "Local files have no public link."
        }
        results.componentPopupMenu = songMenu
        results.addMouseListener(object : MouseAdapter() {
            override fun mousePressed(e: MouseEvent) { if (e.isPopupTrigger) selectRow(e) }
            override fun mouseReleased(e: MouseEvent) { if (e.isPopupTrigger) selectRow(e) }
            private fun selectRow(e: MouseEvent) {
                val row = results.locationToIndex(e.point)
                if (row >= 0 && results.getCellBounds(row, row)?.contains(e.point) == true) results.selectedIndex = row
            }
        })
        results.fixedCellHeight = 48
        results.addMouseListener(object : MouseAdapter() {
            override fun mouseClicked(e: MouseEvent) { if (e.clickCount == 2 && results.selectedIndex >= 0) playSelected() }
        })
        results.inputMap.put(KeyStroke.getKeyStroke("ENTER"), "play")
        results.actionMap.put("play", object : AbstractAction() {
            override fun actionPerformed(e: ActionEvent) = playSelected()
        })
        results.fixedCellHeight = 58
        results.cellRenderer = ListCellRenderer<Song> { _, song, _, selected, _ ->
            JPanel(BorderLayout(12,0)).apply {
                isOpaque = true; background = if (selected) Color(100,54,59) else panel
                border = EmptyBorder(8,14,8,14)
                val playing = current?.id == song.id
                val icon = JLabel(if (playing) "▶" else "♪",SwingConstants.CENTER).apply {
                    preferredSize = Dimension(32,32); foreground = coral; font = Font("SansSerif",Font.BOLD,22)
                }
                add(icon,BorderLayout.WEST)
                add(JPanel(GridLayout(2,1)).apply {
                    isOpaque = false
                    add(JLabel(song.title).apply { foreground = if (playing) coral else textColor; font = Font("SansSerif",Font.BOLD,15) })
                    add(JLabel(song.artist.ifBlank { if (song.file.isNotBlank()) "Local file" else "Online track" }).apply { foreground = Color(175,175,185); font = Font("SansSerif",Font.PLAIN,12) })
                },BorderLayout.CENTER)
                val saved = song.file.isNotBlank() || downloadLibrary.saved.any { it.id == song.id }
                add(JLabel(listOfNotNull(if (saved) "Offline" else null, song.duration?.let { time(it) }).joinToString(" · ")).apply { foreground = Color(175,175,185) },BorderLayout.EAST)
            }
        }
        if (safeMode) {
            home.add(JPanel(GridLayout(0,2,8,8)).apply {
                add(button("Search music") { search.requestFocusInWindow() })
                add(button("Liked songs") { showLibrary() })
                add(button("Local music") { showLocalHome() })
                add(button("Playlists") { choosePlaylist() })
                add(button("Daily mixes") { mixes() })
                add(button("Related music") { related() })
                add(button("Listening history") { currentPlaylist=null; show(history.saved.asReversed()) })
                add(button("Settings") { settings() })
                add(button("Check updates") { checkUpdates() })
                add(button("Podcasts") { spokenBrowse("Podcasts") })
                add(button("Audiobooks") { spokenBrowse("Audiobooks") })
            },BorderLayout.NORTH)
        }
        mainCards.add(home,"home")
        mainCards.add(JScrollPane(results),"tracks")
        center.add(mainCards, BorderLayout.CENTER)
        center.add(JPanel(BorderLayout(8, 4)).apply {
            add(status, BorderLayout.NORTH)
            add(JPanel(GridLayout(0,3,6,6)).apply {
                add(button("Play selected") { playSelected() })
                add(button("Save / remove selected") { results.selectedValue?.let(::toggleSave) })
                add(button("Add to playlist") { results.selectedValue?.let { choosePlaylist(it) } })
                add(button("Download") { results.selectedValue?.let { download(it) } })
                add(button("Collection actions") { if (queueView) editQueue() else if (currentDownloadView) removeDownload() else collectionActions() })
                add(button("Follow / unfollow") {
                    val collection = activeSpokenCollection
                    if (collection != null) toggleSpokenCollection(collection)
                    else results.selectedValue?.takeIf { it.spoken }?.let { runCatching { followed.toggle(it) }.onSuccess { status.text = "Updated saved recordings" }.onFailure { status.text = "Could not save recording" } } ?: run { status.text = "Select a podcast or audiobook first" }
                })
                add(button("Add to queue") {
                    results.selectedValue?.let { queue = queue + it; status.text = "Queued: " + it.title }
                })
            }, BorderLayout.SOUTH)
        }, BorderLayout.SOUTH)
        root.add(center, BorderLayout.CENTER)
        title.font = Font("SansSerif", Font.BOLD, 20)
        val controls = JPanel(BorderLayout(10, 6)).apply {
            border = EmptyBorder(12, 16, 12, 16)
            add(JPanel(GridLayout(2, 1)).apply { add(title); add(info) }, BorderLayout.NORTH)
            add(JPanel(BorderLayout(8, 0)).apply { add(seek, BorderLayout.CENTER); add(clock, BorderLayout.EAST) }, BorderLayout.CENTER)
            add(JPanel(GridLayout(0,7,6,6)).apply {
                add(button("Previous") { move(-1) }); add(play); add(button("Next") { move(1) })
                add(button("Stop") { stop() }); add(button("Video") { openVideo() }); add(button("Now playing") { showFullPlayer() }); add(button("Lyrics") { lyrics() }); add(button("Queue") { showQueue() })
                add(button("Save") { current?.let(::toggleSave) }); add(button("Output") { selectOutput() })
                add(shuffle); add(repeat); add(JLabel("Volume")); add(volume)
            }, BorderLayout.SOUTH)
        }
        for (check in listOf(shuffle)) { check.foreground = textColor; check.background = panel }
        root.add(controls,BorderLayout.SOUTH)
        play.addActionListener {
            if (resolving) { stop() }
            else if (player.status().isPlaying) player.controls().pause()
            else if (current != null && player.status().time() >= 0L) player.controls().play()
            else if (current != null) start(current!!, pendingSeek.takeIf { it >= 0 } ?: 0L) else playSelected()
        }
        volume.preferredSize = Dimension(100, 26)
        volume.addChangeListener { player.audio().setVolume(volume.value) }
        seek.addChangeListener {
            if (!adjusting) {
                if (seek.valueIsAdjusting) seekWasDragging = true
                else if (player.status().isSeekable) {
                    player.controls().setPosition(seek.value / 1000f); seekWasDragging = false
                }
            }
        }
        player.events().addMediaPlayerEventListener(object : MediaPlayerEventAdapter() {
            override fun finished(mediaPlayer: MediaPlayer) { SwingUtilities.invokeLater {
                if (!closing && !resolving) {
                    if (sharedSleep.consumeEndOfTrack()) { stop(); status.text = "Sleep timer finished." } else if (repeatMode == 1) current?.let { start(it, 0) } else move(1, true)
                }
            } }
            override fun error(mediaPlayer: MediaPlayer) { SwingUtilities.invokeLater {
                if (!closing && !resolving && acceptPlaybackErrors) playbackFailed("Playback failed. Select the song to retry.")
            } }
        })
        addWindowListener(object : WindowAdapter() {
            override fun windowClosing(e: WindowEvent) {
                if (closeToTray && trayIcon != null) { isVisible = false; return }
                shutdown()
            }
        })
        offline = preferences.getBoolean("offline", false)
        dataSaver = preferences.getBoolean("dataSaver", false)
        normalise = preferences.getBoolean("normalise", false)
        autoplay = preferences.getBoolean("autoplay", true)
        skipFailed = preferences.getBoolean("skipFailed", false)
        prepareNext = preferences.getBoolean("prepareNext", false)
        downloadsEnabled = preferences.getBoolean("downloadsEnabled", true)
        spokenSpeed = preferences.getFloat("spokenSpeed", 1f).coerceIn(0.5f, 2f)
        eqEnabled = preferences.getBoolean("eqEnabled", false)
        unmeteredOnly = preferences.getBoolean("unmeteredOnly", true)
        highResolutionArt = preferences.getBoolean("highResolutionArt", false)
        landscapeMode = preferences.get("landscapeMode", "off").takeIf { it in listOf("off","wifi","always") } ?: "off"
        if (!testMode) refreshNetwork()
        closeToTray = preferences.getBoolean("closeToTray", true)
        chosenOutput = preferences.get("audioOutput", "").ifBlank { null }
        if (!testMode) { installTray(); mediaSession = WindowsMediaSession.start { action -> SwingUtilities.invokeLater { if (!closing) handleMediaAction(action) } } }
        fadeSeconds = preferences.getInt("fadeSeconds", 0).coerceIn(0, 12)
        volume.value = preferences.getInt("volume", 80).coerceIn(0,100)
        shuffle.isSelected = preferences.getBoolean("shuffle", false)
        repeatMode = preferences.getInt("repeatMode", if (preferences.getBoolean("repeat", false)) 1 else 0).coerceIn(0,2)
        updateRepeat()
        repeat.addActionListener { repeatMode = (repeatMode + 1) % 3; updateRepeat(); persistPlayback() }
        shuffle.addActionListener { shuffleQueue = emptyList(); shuffleOrder = emptyList(); rebuildShuffle(); persistPlayback() }
        applyEq(List(5) { preferences.getInt("eq$it", 0).coerceIn(-10,10) })
        queue = queueStore.saved.toList()
        shuffleOrder = preferences.get("shuffleOrder", "").split(",").mapNotNull { it.toIntOrNull() }
        shuffleQueue = queue.toList()
        index = preferences.getInt("queueIndex", -1).takeIf { it in queue.indices } ?: -1
        if (index >= 0) {
            current = queue[index]
            title.text = current!!.title
            info.text = current!!.artist
            pendingSeek = preferences.getLong("position", 0L)
            show(queue)
            results.selectedIndex = index
            loadArt(current!!)
        }
        val shortcutKeys = mapOf("ESCAPE" to { nativeBack() }, "ctrl SPACE" to { play.doClick() }, "ctrl RIGHT" to { move(1) }, "ctrl LEFT" to { move(-1) }, "ctrl F" to { search.requestFocusInWindow(); Unit }, "ctrl L" to { lyrics() })
        shortcutKeys.forEach { (key, action) ->
            rootPane.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke(key), key)
            rootPane.actionMap.put(key, object : AbstractAction() { override fun actionPerformed(e: ActionEvent) { action() } })
        }
        if (!safeMode) {
            // Only one visible host. Existing Swing fields remain private platform adapters;
            // the previous navigation, toolbar and transport panel are not attached to the window.
            val host=ComposePanel()
            nativePanel=host
            contentPane=host
            pageTitle.addPropertyChangeListener("text") { nativeTitle.value=pageTitle.text }
            status.addPropertyChangeListener("text") { nativeStatus.value=status.text }
            host.setContent {
                GroovioTheme {
                    CompositionLocalProvider(LocalDesktopArt provides sharedArtPolicy.value,
                        LocalCollectionDownloads provides collectionDownloads.value) {
                        NativeApp()
                    }
                }
            }
        }
        showHome()
        if (!testMode) timer.start()
    }

    private fun button(label: String, action: () -> Unit) = JButton(label).apply {
        isFocusPainted = false; addActionListener { action() }
    }
    private fun show(items: List<Song>) {
        homeVisible = false; pageTitle.text = "Music"; nativePage.value="tracks"; nativeTracks.value=items.toList(); (mainCards.layout as CardLayout).show(mainCards,"tracks")
        activeSpokenCollection = null
        currentDownloadView = false; queueView = false
        songs.clear(); items.forEach(songs::addElement)
        if (songs.size() > 0) results.selectedIndex = 0
    }
    private fun showLibrary() { currentPlaylist = null; searchGeneration++; if(!safeMode) { refreshLibraryUi(); nativeLibraryView.value=LibraryView.LIKED; nativePage.value="library" } else show(library.saved.toList()); status.text = "${library.saved.size} saved songs" }
    private fun toggleSave(song: Song) {
        runCatching { library.toggle(song) }.onSuccess {
            refreshLibraryUi()
            status.text = if (library.saved.any { it.id == song.id && it.file == song.file }) "Saved: ${song.title}" else "Removed: ${song.title}"
        }.onFailure { status.text = "Could not save library: " + (it.message ?: "I/O error") }
    }
    private fun openFiles() {
        val chooser = JFileChooser().apply {
            isMultiSelectionEnabled = true
            fileFilter = javax.swing.filechooser.FileNameExtensionFilter("Audio files", "mp3","flac","wav","m4a","aac","ogg","opus","wma","aiff","webm")
        }
        if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            searchGeneration++
            val files = chooser.selectedFiles.filter { it.isFile }
            val req = searchGeneration
            status.text = "Reading local audio metadata…"
            io.submit {
                val items = files.map { file -> readLocalMetadata(file) }
                SwingUtilities.invokeLater {
                    if (!closing) {
                        runCatching { localLibrary.replace((localLibrary.saved.filterNot { old -> items.any { it.id == old.id } } + items).distinctBy { it.id }) }
                        if (req == searchGeneration && items.isNotEmpty()) { currentPlaylist = null; show(items); playSelected() }
                    }
                }
            }
        }
    }
    private fun runSearch() {
        val q = search.text.trim(); if (q.isEmpty()) { recentSearches(); return }
        runCatching { searchHistory.replace((searchHistory.saved.filterNot { it.id.equals(q, true) } + Song(q, q)).takeLast(40)) }
        val request = ++searchGeneration
        currentPlaylist = null
        val available = (downloadLibrary.saved + localLibrary.saved).filter { it.file.isNotBlank() && File(it.file).isFile }.distinctBy { it.id }
        val matches = available.filter { it.title.contains(q, true) || it.artist.contains(q, true) }
        if (offline) { show(matches); status.text = "${matches.size} offline results"; return }
        val category = mode.selectedIndex
        if (category in 1..2 && YouTubeLinks.videoId(q) == null && YouTubeLinks.playlistId(q) == null && SpotifyLinks.findLink(q) == null && SpotifyLinks.parse(q) == null) {
            browseCollections(q, category == 2, request); return
        }
        status.text = "Searching…"
        io.submit {
            val answer = runCatching {
                val id = YouTubeLinks.videoId(q)
                val playlistId = YouTubeLinks.playlistId(q)
                when {
                    id != null -> listOf(Song.online(music.trackById(id)))
                    playlistId != null -> music.albumTracks(music.playlistById(playlistId)).map(Song::online)
                    SpotifyLinks.findLink(q) != null || SpotifyLinks.parse(q) != null -> spotify.load(SpotifyLinks.findLink(q) ?: q).tracks.mapNotNull { spotify.match(it)?.let(Song::online) }
                    category == 1 -> music.searchAlbums(q).firstOrNull()?.let { music.albumTracks(it).map(Song::online) }.orEmpty()
                    category == 2 -> music.searchPlaylists(q).firstOrNull()?.let { music.albumTracks(it).map(Song::online) }.orEmpty()
                    category == 3 -> music.searchSpoken("$q $spokenKind").map { Song.online(it).copy(spoken = true, spokenType = spokenKind) }
                    category == 4 -> music.artist(q).songs.map(Song::online)
                    else -> music.searchSongs(q).map(Song::online)
                }
            }
            SwingUtilities.invokeLater {
                if (!closing && request == searchGeneration) answer.onSuccess {
                    val combined = (matches + it).distinctBy { song -> song.id }
                    show(combined); status.text = if (combined.isEmpty()) "No songs found." else "${combined.size} results"
                }.onFailure { status.text = "Search failed: " + (it.message ?: it.javaClass.simpleName) }
            }
        }
    }
    private fun playSelected() {
        if (homeVisible || results.selectedIndex < 0) return
        if (!queueView) { queue = (0 until songs.size()).map { songs.getElementAt(it) }; shuffleQueue = emptyList(); shuffleOrder = emptyList() }
        index = results.selectedIndex
        rebuildShuffle()
        if (index in queue.indices) start(queue[index])
    }
    private fun stop() { generation++; resolving = false; acceptPlaybackErrors = false; player.controls().stop(); play.text = "Play" }
    private fun move(delta: Int, auto: Boolean = false) {
        if (queue.isEmpty()) return
        rebuildShuffle()
        val order = if (shuffle.isSelected) shuffleOrder else queue.indices.toList()
        val next = QueueTraversal.next(order, index, delta, repeatMode == 2) ?: -1
        if (next !in queue.indices) {
            if (auto) {
                if (autoplay && !offline && current?.spoken != true && current?.id?.matches(Regex("[A-Za-z0-9_-]{11}")) == true) extendQueue(current!!)
                else { stop(); status.text = "Queue finished." }
            }
            return
        }
        index = next; start(queue[index])
    }
    private fun start(song: Song, resume: Long = if (song.spoken) preferences.getLong("spoken.${song.id}", 0L) else 0L, recovering: Boolean = false) {
        if (!recovering) playbackRetries = 0
        closeVideo(false); closeVisual()
        playbackStarted = false; fadeIn = resume == 0L; prefetchId = null
        persistSpoken()
        pendingSeek = resume
        stop()
        val request = ++generation
        val downloaded = downloadLibrary.saved.firstOrNull { it.id == song.id && File(it.file).isFile }
        current = song; title.text = song.title; info.text = song.artist; results.repaint(); loadArt(song); lyricDialog?.dispose(); lyricTimer?.stop()
        resolving = true; play.text = "Cancel"; status.text = "Opening audio…"
        io.submit {
            val answer = runCatching {
                val local = song.file.ifBlank { downloaded?.file.orEmpty() }
                if (local.isNotBlank()) {
                    val file = File(local); check(file.isFile) { "Local file no longer exists" }
                    ResolvedAudio(file.absolutePath, null, 0, emptyMap(), System.currentTimeMillis())
                } else {
                    check(!offline) { "This song is not downloaded" }; music.resolve(song.id, song.spoken)
                }
            }
            SwingUtilities.invokeLater {
                if (!closing && request == generation) {
                    resolving = false; play.text = "Play"
                    answer.onSuccess { source ->
                        val opts = source.headers.entries.mapNotNull { (key, value) ->
                            when (key.lowercase(Locale.ROOT)) {
                                "user-agent" -> ":http-user-agent=$value"
                                "referer" -> ":http-referrer=$value"
                                else -> null
                            }
                        }.plus(if (normalise) listOf(":audio-filter=normvol") else emptyList()).plus(":no-video").toTypedArray()
                        val details = listOfNotNull(source.codec?.uppercase(Locale.ROOT), source.bitrate.takeIf { it > 0 }?.let { "${it / 1000} kbps" })
                        info.text = (listOf(song.artist) + details).filter { it.isNotBlank() }.joinToString(" · ")
                        acceptPlaybackErrors = true
                        if (player.media().play(source.url, *opts)) {
                            player.audio().setVolume(if (fadeSeconds > 0 && fadeIn) 0 else volume.value); status.text = "Opening: ${song.title}"
                        } else playbackFailed("Could not open audio.")
                    }.onFailure { playbackFailed("Playback unavailable: " + (it.message ?: it.javaClass.simpleName), it) }
                }
            }
        }
    }
    private fun readLocalMetadata(file: File): Song {
        val fallback = Song.local(file)
        return runCatching {
            val media = factory.media().newMedia(file.absolutePath)
            try {
                if (!media.parsing().parse(2500, uk.co.caprica.vlcj.media.ParseFlag.PARSE_LOCAL, uk.co.caprica.vlcj.media.ParseFlag.FETCH_LOCAL)) return@runCatching fallback
                val deadline = System.nanoTime() + 3_000_000_000L
                while (media.parsing().status() != uk.co.caprica.vlcj.media.MediaParsedStatus.DONE && System.nanoTime() < deadline) Thread.sleep(50)
                val meta = media.meta()
                val title = meta.get(uk.co.caprica.vlcj.media.Meta.TITLE)?.takeIf { it.isNotBlank() } ?: fallback.title
                val artist = meta.get(uk.co.caprica.vlcj.media.Meta.ARTIST).orEmpty()
                val art = meta.get(uk.co.caprica.vlcj.media.Meta.ARTWORK_URL)?.takeIf { it.startsWith("file:") }
                fallback.copy(title = title, artist = artist, duration = media.info().duration().takeIf { it > 0 }, artwork = art)
            } finally { media.release() }
        }.getOrDefault(fallback)
    }
    private fun loadArt(song: Song) {
        art.icon = null; fullImage = null; fullArt?.icon = null
        val req = ++artGeneration
        val url = song.artwork ?: return
        val local = song.file.isNotBlank() && url.startsWith("file:")
        val offlineRequest = offline
        val hiRes = networkUnmetered || highResolutionArt
        io.submit {
            val image = runCatching {
                val directory = File(dataDir, "artwork").apply { mkdirs() }
                val key = java.security.MessageDigest.getInstance("SHA-256").digest(url.toByteArray()).joinToString("") { "%02x".format(it) }
                val cache = File(directory, "$key.png")
                val cached = if (cache.isFile) javax.imageio.ImageIO.read(cache) else null
                if (cached != null) cached
                else if (local) {
                    val f = File(java.net.URI(url))
                    if (!f.isFile || f.length() > 16L * 1024 * 1024) null else javax.imageio.ImageIO.read(f)
                } else if (!offlineRequest && url.startsWith("https://")) {
                    val requested = if (hiRes) YouTubeMusic.largeArtwork(url, 900) else YouTubeMusic.largeArtwork(url, 240)
                    http.newCall(okhttp3.Request.Builder().url(requested).build()).execute().use { response ->
                        if (!response.isSuccessful) return@use null
                        val body = response.body ?: return@use null
                        if (body.contentLength() > 16L * 1024 * 1024) return@use null
                        val bytes = body.byteStream().use { it.readNBytes(16 * 1024 * 1024 + 1) }
                        if (bytes.size > 16 * 1024 * 1024) return@use null
                        javax.imageio.ImageIO.read(bytes.inputStream())?.also { runCatching { javax.imageio.ImageIO.write(it, "png", cache) } }
                    }
                } else null
            }.getOrNull()
            SwingUtilities.invokeLater { if (!closing && req == artGeneration && image != null) {
                fullImage = image
                art.icon = ImageIcon(image.getScaledInstance(145, 145, Image.SCALE_SMOOTH))
                refreshFullArt()
            } }
        }
    }
    private fun choosePlaylist(song: Song? = null) {
        val options = playlists.listFiles { f -> f.isFile && f.extension == "properties" }?.map { it.nameWithoutExtension }?.sorted().orEmpty()
        val selected = JOptionPane.showInputDialog(this, if (song == null) "Open a playlist or create one" else "Add to playlist", "Playlists", JOptionPane.PLAIN_MESSAGE, null, (listOf("Create new…") + options).toTypedArray(), "Create new…") as? String ?: return
        val name = if (selected == "Create new…") JOptionPane.showInputDialog(this, "Playlist name")?.trim() ?: return else selected
        if (!name.matches(Regex("[a-zA-Z0-9 _-]{1,80}"))) { status.text = "Use letters, numbers, spaces, hyphens or underscores."; return }
        val target = File(playlists, "$name.properties")
        val list = Library(target)
        runCatching { if (song != null) list.add(song) else if (selected == "Create new…") list.replace(emptyList()) }.onFailure { status.text = "Playlist could not be saved"; return }
        if (song != null) status.text = "Added to $name"
        else { searchGeneration++; currentPlaylist = list; playlistFile = target; show(list.saved); status.text = "Playlist: $name" }
    }
    private fun chart() {
        if (offline) { status.text = "Offline mode"; return }
        val req = ++searchGeneration
        currentPlaylist = null; status.text = "Loading UK chart…"
        io.submit {
            val response = runCatching { ChartDiscovery().ukChart().tracks.mapNotNull { spotify.match(it)?.let(Song::online) } }
            SwingUtilities.invokeLater { if (!closing && req == searchGeneration) response.onSuccess { show(it); status.text = "${it.size} matched chart songs" }.onFailure { status.text = "Chart failed: ${it.message}" } }
        }
    }
    private fun download(song: Song, playAfter: Boolean = false) {
        if (!downloadsEnabled || offline || song.file.isNotBlank()) { status.text = "Download requires an online track and downloads enabled."; return }
        if (downloadLibrary.saved.any { it.id == song.id && File(it.file).isFile }) { status.text = "Already downloaded."; if (playAfter) start(song); return }
        if (JOptionPane.showConfirmDialog(this, "Save a local copy only if you have permission to download this recording.", "Download", JOptionPane.OK_CANCEL_OPTION) != JOptionPane.OK_OPTION) return
        enqueueDownload(song, playAfter)
    }
    private fun enqueueDownload(song: Song, playAfter: Boolean = false) {
        if (!song.id.matches(Regex("[A-Za-z0-9_-]{11}")) || song.file.isNotBlank()) return
        if (downloadLibrary.saved.any { it.id == song.id && File(it.file).isFile }) return
        val previous = downloadJobs[song.id]
        if (previous != null && previous.state in listOf("Queued", "Downloading")) return
        val job = DownloadTask(song, playAfter)
        downloadJobs[song.id] = job
        job.future = downloadExecutor.submit {
            if (job.cancelled) return@submit
            if (unmeteredOnly && !WindowsNetwork.isUnmetered()) {
                job.state = "Waiting for unmetered network"
                return@submit
            }
            job.state = "Downloading"
            val result = runCatching { transfer(song, { job.cancelled || closing || offline || !downloadsEnabled }) { job.progress = it } }
            SwingUtilities.invokeLater {
                if (job.cancelled || closing) { job.state = "Cancelled"; return@invokeLater }
                result.onSuccess {
                    runCatching { downloadLibrary.add(it) }.onSuccess {
                        job.progress = 100; job.state = "Complete"; searchRefresh.value++; status.text = "Downloaded: ${song.title}"
                        if (job.playAfter) { queue = listOf(song); index = 0; start(song) }
                    }.onFailure { job.state = "Failed: ${it.message}" }
                }.onFailure { job.state = "Failed: ${it.message}"; status.text = "Download failed: ${song.title}" }
            }
        }
        status.text = "Queued: ${song.title}"
    }
    private fun downloadActivity() {
        val dialog = JDialog(this, "Download activity", false)
        val model = DefaultListModel<DownloadTask>()
        val list = JList(model)
        list.cellRenderer = ListCellRenderer { _, value, _, selected, _ ->
            JLabel("${value.song.title}  ·  ${value.state}  ·  ${value.progress}%").apply {
                isOpaque = true; background = if (selected) Color(100,54,59) else panel; foreground = textColor
                border = EmptyBorder(10,12,10,12)
            }
        }
        fun refresh() {
            val selected = list.selectedValue?.song?.id
            val jobs = downloadJobs.values.sortedBy { it.song.title }
            model.clear(); jobs.forEach(model::addElement)
            jobs.indexOfFirst { it.song.id == selected }.takeIf { it >= 0 }?.let { list.selectedIndex = it }
        }
        val poll = Timer(500) { refresh() }
        dialog.add(JScrollPane(list))
        dialog.add(JPanel(FlowLayout()).apply {
            add(button("Cancel selected") {
                list.selectedValue?.takeIf { it.state in listOf("Queued","Downloading") || it.state.startsWith("Waiting") }?.let {
                    it.cancelled = true; it.state = "Cancelled"; it.future?.cancel(true); refresh()
                }
            })
            add(button("Retry selected") {
                list.selectedValue?.takeIf { it.state == "Cancelled" || it.state.startsWith("Failed") || it.state.startsWith("Waiting") }?.let { enqueueDownload(it.song, it.playAfter); refresh() }
            })
        }, BorderLayout.SOUTH)
        dialog.addWindowListener(object : WindowAdapter() { override fun windowClosed(e: WindowEvent) { poll.stop() } })
        dialog.defaultCloseOperation = JDialog.DISPOSE_ON_CLOSE
        dialog.setSize(650,420); dialog.setLocationRelativeTo(this); refresh(); poll.start(); dialog.isVisible = true
    }
    private fun lyrics() {
        val song = current ?: return
        lyricDialog?.dispose(); lyricTimer?.stop()
        val dialog = JDialog(this, "Lyrics — ${song.title}", false)
        lyricDialog = dialog
        val model = DefaultListModel<String>()
        val lines = JList(model)
        model.addElement("Loading lyrics…")
        dialog.add(JScrollPane(lines)); dialog.setSize(520, 600); dialog.setLocationRelativeTo(this); dialog.isVisible = true
        val offlineLookup = offline
        io.submit {
            val result = runCatching {
                val track = LyricsTrack(song.id, song.title, song.artist, song.duration)
                if (!offlineLookup) runBlocking { lyricsRepository.load(track) }
                else {
                    val identity = listOf(track.mediaId, track.title, track.artist, track.durationMs ?: 0L).joinToString("|")
                    val digest = java.security.MessageDigest.getInstance("SHA-256").digest(identity.toByteArray()).joinToString("") { "%02x".format(it) }
                    val cache = File(dataDir, "lyrics/$digest.json")
                    val doc = if (cache.isFile) lyricsRepository.decode(cache.readText(), track) else null
                    if (doc == null) LyricsLookup.Missing else LyricsLookup.Found(doc)
                }
            }
            SwingUtilities.invokeLater {
                if (!closing && dialog.isDisplayable && current == song) {
                    model.clear()
                    when (val found = result.getOrNull()) {
                        is LyricsLookup.Found -> {
                            val doc = found.document
                            if (doc.synced.isNotEmpty()) {
                                doc.synced.forEach { model.addElement(it.text) }
                                lines.addMouseListener(object : MouseAdapter() {
                                    override fun mouseClicked(e: MouseEvent) { doc.synced.getOrNull(lines.selectedIndex)?.let { if (player.status().isSeekable) player.controls().setTime(it.timeMs) } }
                                })
                                lyricTimer = Timer(300) {
                                    if (!dialog.isDisplayable || current != song) lyricTimer?.stop()
                                    else { val i = LrcLyrics.activeIndex(doc.synced, player.status().time()); if (i >= 0 && lines.selectedIndex != i) { lines.selectedIndex = i; lines.ensureIndexIsVisible(i) } }
                                }.apply { start() }
                            } else (doc.plain ?: "Instrumental").lines().forEach(model::addElement)
                        }
                        is LyricsLookup.Failed -> model.addElement(found.message)
                        else -> model.addElement("No matching lyrics available.")
                    }
                }
            }
        }
    }
    private fun settings() {
        val off = JCheckBox("Offline only", offline)
        val saver = JCheckBox("Data saver", dataSaver)
        val norm = JCheckBox("Volume normalisation (next track)", normalise)
        val auto = JCheckBox("Autoplay related songs when queue ends", autoplay)
        val skip = JCheckBox("Skip unavailable songs", skipFailed)
        val prep = JCheckBox("Prepare next track", prepareNext)
        val dl = JCheckBox("Enable downloads", downloadsEnabled)
        val eqOn = JCheckBox("Enable equaliser", eqEnabled)
        val wifi = JCheckBox("Downloads only on unmetered network", unmeteredOnly)
        val highArt = JCheckBox("High-resolution artwork on metered networks", highResolutionArt)
        val landscape = JComboBox(arrayOf("Off", "Unmetered only", "Always")).apply { selectedIndex = listOf("off","wifi","always").indexOf(landscapeMode).coerceAtLeast(0) }
        val speed = JSpinner(SpinnerNumberModel(spokenSpeed.toDouble(), 0.5, 2.0, 0.1))
        val tray = JCheckBox("Keep playing when window closes", closeToTray)
        val fade = JSpinner(SpinnerNumberModel(fadeSeconds, 0, 12, 1))
        val presets = JComboBox(EqualizerPresets.all.map { it.name }.toTypedArray())
        val sliders = List(5) { JSlider(-10, 10, preferences.getInt("eq$it", 0).coerceIn(-10, 10)).apply { majorTickSpacing = 5; paintTicks = true; paintLabels = true } }
        presets.addActionListener { EqualizerPresets.all[presets.selectedIndex].bands.forEachIndexed { i, v -> sliders[i].value = v } }
        val sleep = JSpinner(SpinnerNumberModel(0, 0, 720, 5))
        val controls = JPanel().apply {
            layout = BoxLayout(this, BoxLayout.Y_AXIS)
            add(off); add(saver); add(norm); add(auto); add(skip); add(prep); add(dl); add(eqOn); add(tray); add(wifi); add(highArt)
            add(JLabel("Landscape music videos")); add(landscape)
            add(button("Clear artwork cache") { File(dataDir, "artwork").listFiles()?.filter { it.isFile }?.forEach { it.delete() }; status.text = "Artwork cache cleared." })
            add(JLabel("Podcast / audiobook speed")); add(speed)
            add(JLabel("Track fade out/in (seconds; 0 off)")); add(fade)
            add(button("Windows sound output") { runCatching { java.awt.Desktop.getDesktop().browse(java.net.URI("ms-settings:sound")) }.onFailure { status.text = "Open Windows Settings → System → Sound." } })
            add(JLabel("Equaliser preset")); add(presets)
            listOf("Bass","Low mid","Mid","High mid","Treble").forEachIndexed { i, label -> add(JLabel(label)); add(sliders[i]) }
            add(JLabel("Sleep timer (minutes; 0 disables)")); add(sleep)
            add(button("Clear history") { clearHistory() }); add(button("Remove all downloads") { removeAllDownloads() })
        }
        if (JOptionPane.showConfirmDialog(this, JScrollPane(controls).apply { preferredSize = Dimension(440, 620) }, "Settings", JOptionPane.OK_CANCEL_OPTION) == JOptionPane.OK_OPTION) {
            offline = off.isSelected; dataSaver = saver.isSelected; music.clearCache()
            normalise = norm.isSelected; fadeSeconds = fade.value as Int
            autoplay = auto.isSelected; skipFailed = skip.isSelected; prepareNext = prep.isSelected
            downloadsEnabled = dl.isSelected; eqEnabled = eqOn.isSelected; spokenSpeed = (speed.value as Double).toFloat()
            closeToTray = tray.isSelected; preferences.putBoolean("closeToTray", closeToTray)
            unmeteredOnly = wifi.isSelected; highResolutionArt = highArt.isSelected; landscapeMode = listOf("off","wifi","always")[landscape.selectedIndex]
            preferences.putBoolean("unmeteredOnly", unmeteredOnly); preferences.putBoolean("highResolutionArt", highResolutionArt); preferences.put("landscapeMode", landscapeMode)
            closeVisual(); current?.let(::loadArt)
            preferences.putBoolean("autoplay", autoplay); preferences.putBoolean("skipFailed", skipFailed)
            preferences.putBoolean("prepareNext", prepareNext); preferences.putBoolean("downloadsEnabled", downloadsEnabled)
            preferences.putBoolean("eqEnabled", eqEnabled); preferences.putFloat("spokenSpeed", spokenSpeed)
            if (current?.spoken == true) player.controls().setRate(spokenSpeed)
            preferences.putBoolean("normalise", normalise); preferences.putInt("fadeSeconds", fadeSeconds)
            applyEq(sliders.map { it.value })
            sliders.forEachIndexed { i, slider -> preferences.putInt("eq$i", slider.value) }
            preferences.putBoolean("offline", offline); preferences.putBoolean("dataSaver", dataSaver)
            val minutes = sleep.value as Int; sleepAt = if (minutes > 0) System.currentTimeMillis() + minutes * 60_000L else 0L
            if (offline && current?.file.isNullOrBlank()) stop()
            status.text = "Settings applied."
        }
    }
    private fun applyEq(bands: List<Int>) {
        for (i in 0 until 10) eq.setAmp(i, bands[i / 2].toFloat())
        eq.setPreamp(-bands.maxOrNull()!!.coerceAtLeast(0).toFloat())
        player.audio().setEqualizer(if (eqEnabled) eq else null)
    }
    private fun persistSpoken() {
        val song = current ?: return
        if (song.spoken && player.status().time() > 0) {
            val elapsed = player.status().time(); val duration = player.status().length()
            val finished = duration > 0 && elapsed >= duration - minOf(5000L,duration/100)
            preferences.putLong("spoken.${song.id}", if (finished) 0L else elapsed)
        }
    }
    private fun persistPlayback() {
        runCatching {
            persistSpoken()
            if (queueStore.saved != queue) queueStore.replace(queue)
            preferences.putInt("queueIndex", index)
            preferences.putLong("position", if (pendingSeek >= 0) pendingSeek else player.status().time().coerceAtLeast(0))
            preferences.putInt("volume", volume.value); preferences.putBoolean("shuffle", shuffle.isSelected); preferences.putInt("repeatMode", repeatMode); preferences.put("shuffleOrder", shuffleOrder.joinToString(","))
        }
    }
    private fun collectionActions() {
        val active = currentPlaylist
        val target = playlistFile
        val options = if (active != null && target != null) arrayOf("Remove selected", "Move selected up", "Move selected down", "Rename playlist", "Delete playlist", "Download collection", "Save collection as playlist") else arrayOf("Save collection as playlist", "Download collection")
        when (JOptionPane.showInputDialog(this, "Collection actions", "Library", JOptionPane.PLAIN_MESSAGE, null, options, options[0]) as? String) {
            "Remove selected", "Move selected up", "Move selected down" -> {
                // Handled below by a second direct selector to avoid modifying a non-playlist.
                if (active == null) return
                val i = results.selectedIndex
                val next = active.saved.toMutableList()
                if (i !in next.indices) return
                val edit = JOptionPane.showInputDialog(this, "Edit selected track", "Playlist", JOptionPane.PLAIN_MESSAGE, null, arrayOf("Remove", "Move up", "Move down"), "Remove") as? String ?: return
                when (edit) {
                    "Remove" -> next.removeAt(i)
                    "Move up" -> if (i > 0) java.util.Collections.swap(next, i, i - 1)
                    "Move down" -> if (i < next.lastIndex) java.util.Collections.swap(next, i, i + 1)
                }
                runCatching { active.replace(next); show(next) }.onFailure { status.text = "Could not edit playlist" }
            }
            "Rename playlist" -> {
                if (target == null || active == null) return
                val name = JOptionPane.showInputDialog(this, "New name", target.nameWithoutExtension)?.trim() ?: return
                if (!name.matches(Regex("[a-zA-Z0-9 _-]{1,80}"))) return
                val dest = File(playlists, "$name.properties")
                if (dest.exists()) { status.text = "Playlist name already exists"; return }
                runCatching { Files.move(target.toPath(), dest.toPath()); currentPlaylist = Library(dest); playlistFile = dest; status.text = "Playlist: $name" }.onFailure { status.text = "Could not rename playlist" }
            }
            "Delete playlist" -> {
                if (target != null && JOptionPane.showConfirmDialog(this, "Delete ${target.nameWithoutExtension}?", "Confirm", JOptionPane.YES_NO_OPTION) == JOptionPane.YES_OPTION) {
                    if (target.delete()) showLibrary() else status.text = "Could not delete playlist"
                }
            }
            "Save collection as playlist" -> {
                val name = JOptionPane.showInputDialog(this, "Playlist name")?.trim() ?: return
                if (!name.matches(Regex("[a-zA-Z0-9 _-]{1,80}"))) return
                val dest = File(playlists, "$name.properties")
                if (dest.exists()) { status.text = "Playlist name already exists"; return }
                runCatching { Library(dest).replace((0 until songs.size()).map { songs.getElementAt(it) }); status.text = "Saved $name" }.onFailure { status.text = "Could not save collection" }
            }
            "Download collection" -> {
                val items = (0 until songs.size()).map { songs.getElementAt(it) }.filter { it.file.isBlank() }
                if (items.isEmpty()) return
                if (offline || !downloadsEnabled) { status.text = "Downloads disabled or offline"; return }
                if (JOptionPane.showConfirmDialog(this, "Download ${items.size} tracks? Only download recordings you have permission to save.", "Collection download", JOptionPane.OK_CANCEL_OPTION) != JOptionPane.OK_OPTION) return
                items.distinctBy { it.id }.forEach { enqueueDownload(it) }
                status.text = "Collection queued; see Download activity."
            }
        }
    }
    private fun transfer(song: Song, stopped: () -> Boolean, progress: (Int) -> Unit): Song {
        val dir = File(dataDir, "audio").apply { mkdirs() }
        val id = song.id.takeIf { it.matches(Regex("[A-Za-z0-9_-]{11}")) } ?: error("Invalid track ID")
        check(!stopped()) { "Cancelled" }
        val source = music.resolve(id, song.spoken)
        val dest = File(dir, "$id.media")
        val temp = File.createTempFile("$id-", ".part", dir)
        try {
            runBlocking { AudioTransfer(http).save(source, temp, { stopped() || Thread.currentThread().isInterrupted }) { percent -> progress(percent) } }
            check(!stopped()) { "Cancelled" }
            Files.move(temp.toPath(), dest.toPath(), StandardCopyOption.REPLACE_EXISTING)
            return song.copy(file = dest.absolutePath)
        } finally { temp.delete() }
    }
    private fun mixes() {
        currentPlaylist = null
        val req = ++searchGeneration
        val day = java.time.LocalDate.now().toString()
        fun display(mixes: List<Pair<String, List<Song>>>) {
            if (mixes.isEmpty()) { status.text = "No mixes yet. Listen to or save some online songs."; return }
            val options = mixes.map { it.first }.toTypedArray()
            val choice = JOptionPane.showInputDialog(this, "Choose a mix", "Daily Mixes", JOptionPane.PLAIN_MESSAGE, null, options, options[0]) as? String ?: return
            show(mixes.first { it.first == choice }.second); status.text = choice
        }
        if (cachedMixDay == day && cachedMixes.isNotEmpty()) { display(cachedMixes); return }
        if (offline) { status.text = "Offline mode: new mixes unavailable"; return }
        fun model(song: Song) = com.groovio.app.data.TrackEntity("yt:${song.id}",song.title,song.artist,song.artwork)
        fun valid(song: Song) = !song.spoken && song.id.matches(Regex("[A-Za-z0-9_-]{11}"))
        val seeds = com.groovio.app.ui.home.MixSelection.seeds(library.saved.filter(::valid).map(::model),history.saved.asReversed().filter(::valid).map(::model))
        status.text = "Making your mixes…"
        io.submit {
            val mixes = com.groovio.app.ui.home.MixSelection.diversify(seeds.mapIndexed { i,seed ->
                val tracks=runCatching { music.related(seed.mediaId.removePrefix("yt:")) }.getOrDefault(emptyList())
                com.groovio.app.ui.home.PersonalMix("daily-${i+1}","Daily Mix ${i+1} — ${seed.artist?.ifBlank { seed.title } ?: seed.title}",seed.title,tracks)
            }).map { it.title to it.tracks.map(Song::online) }
            SwingUtilities.invokeLater { if (!closing && req == searchGeneration) { cachedMixDay = day; cachedMixes = mixes; display(mixes) } }
        }
    }
    private fun backupMenu() {
        val action = JOptionPane.showInputDialog(this, "Library backup", "Groovio", JOptionPane.PLAIN_MESSAGE, null, arrayOf("Export Android-compatible JSON", "Import Android-compatible JSON"), "Export Android-compatible JSON") as? String ?: return
        val chooser = JFileChooser().apply { fileFilter = javax.swing.filechooser.FileNameExtensionFilter("JSON backup", "json") }
        if (action.startsWith("Export")) {
            chooser.selectedFile = File("groovio-backup.json")
            if (chooser.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) return
            val dest = chooser.selectedFile
            if (dest.exists() && JOptionPane.showConfirmDialog(this, "Replace existing backup?", "Backup", JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION) return
            runCatching {
                val lists = playlists.listFiles { f -> f.extension == "properties" }?.associate { it.nameWithoutExtension to Library(it).saved.toList() }.orEmpty()
                dest.writeText(org.json.JSONObject(PortableBackup.encode(library.saved, lists, history.saved)).put("settings", exportSettings()).put("spoken",exportSpoken()).put("spokenCollections",exportSpokenCollections()).toString(2))
                status.text = "Exported online library metadata. Local audio files are excluded."
            }.onFailure { status.text = "Backup failed: ${it.message}" }
        } else {
            if (chooser.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) return
            runCatching {
                require(chooser.selectedFile.length() <= 8L * 1024 * 1024) { "Backup too large" }
                val backupText = chooser.selectedFile.readText()
                val imported = PortableBackup.decode(backupText)
                val restore = org.json.JSONObject(backupText).optJSONObject("settings")
                if (JOptionPane.showConfirmDialog(this, "Merge this backup into your library and restore its supported settings?", "Restore", JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION) return
                library.replace((library.saved + imported.likes).distinctBy { it.id })
                history.replace((history.saved + imported.history).distinctBy { it.id to it.playedAt }.sortedBy { it.playedAt ?: 0 }.takeLast(10000))
                imported.playlists.forEach { (name, tracks) ->
                    val safe = name.replace(Regex("[^a-zA-Z0-9 _-]"), "_").take(70).ifBlank { "Imported playlist" }
                    var file = File(playlists, "$safe.properties")
                    var n = 2
                    while (file.exists()) file = File(playlists, "$safe ($n).properties".replace("(", "").replace(")", "")).also { n++ }
                    Library(file).replace(tracks)
                }
                restore?.let(::restoreSettings)
                importSpoken(org.json.JSONObject(backupText))
                showLibrary(); status.text = "Imported library and supported settings; local audio files are not transferred."
            }.onFailure { status.text = "Import failed: ${it.message}" }
        }
    }
    private fun checkUpdates() {
        if (offline) { status.text = "Offline mode"; return }
        status.text = "Checking Windows releases…"
        io.submit {
            val latest = runCatching { WindowsUpdates(http).latest() }
            SwingUtilities.invokeLater {
                if (!closing) latest.onSuccess { update ->
                    if (update == null) { status.text = "No newer Windows release available."; return@onSuccess }
                    status.text = "Windows update available."
                    if (JOptionPane.showConfirmDialog(this, "Download and verify the new Groovio version? Windows does not need to restart.", "Groovio update", JOptionPane.YES_NO_OPTION) == JOptionPane.YES_OPTION) {
                        io.submit {
                            val downloaded = runCatching { WindowsUpdates(http).download(update, File(dataDir, "updates")) { percent ->
                                SwingUtilities.invokeLater { if (!closing) status.text = "Update download: $percent%" }
                            } }
                            SwingUtilities.invokeLater {
                                if (!closing) downloaded.onSuccess { archive ->
                                    status.text = "Update verified."
                                    if (JOptionPane.showConfirmDialog(this, "Install and restart Groovio now? Windows stays running and your library is preserved.", "Install update", JOptionPane.YES_NO_OPTION) == JOptionPane.YES_OPTION) {
                                        runCatching {
                                            persistPlayback()
                                            WindowsUpdateInstaller.launch(archive,update)
                                            try { shutdown() } finally { kotlin.system.exitProcess(0) }
                                        }.onFailure { status.text = "Could not launch update: ${it.message}"; StartupLog.error(it) }
                                    }
                                }.onFailure { status.text = "Update rejected: ${it.message}" }
                            }
                        }
                    }
                }.onFailure { status.text = "Update check failed: ${it.message}" }
            }
        }
    }
    private fun browseCollections(q: String, playlist: Boolean, req: Int) {
        status.text = "Finding collections…"
        io.submit {
            val found = runCatching { if (playlist) music.searchPlaylists(q) else music.searchAlbums(q) }
            SwingUtilities.invokeLater {
                if (!closing && req == searchGeneration) found.onSuccess { albums ->
                    if (albums.isEmpty()) { status.text = "No collections found"; return@onSuccess }
                    val names = albums.mapIndexed { i, a -> "${i + 1}. ${a.title} — ${a.artist.orEmpty()}" }.toTypedArray()
                    val selected = JOptionPane.showInputDialog(this, "Choose a collection", "Discover", JOptionPane.PLAIN_MESSAGE, null, names, names[0]) as? String ?: return@onSuccess
                    val album = albums[names.indexOf(selected)]
                    runCatching { recentCollections.replace((recentCollections.saved.filterNot { it.id == album.url } + Song(album.url, album.title, album.artist.orEmpty(), artwork = album.thumbnailUrl)).takeLast(50)) }
                    status.text = "Loading ${album.title}…"
                    io.submit {
                        val tracks = runCatching { music.albumTracks(album).map(Song::online) }
                        SwingUtilities.invokeLater { if (!closing && req == searchGeneration) tracks.onSuccess { show(it); status.text = "${album.title}: ${it.size} tracks" }.onFailure { status.text = "Collection unavailable: ${it.message}" } }
                    }
                }.onFailure { status.text = "Search failed: ${it.message}" }
            }
        }
    }
    private fun related() {
        val seed = current?.takeUnless { it.spoken } ?: history.saved.lastOrNull { !it.spoken }
        if (seed == null || offline || !seed.id.matches(Regex("[A-Za-z0-9_-]{11}"))) { status.text = "Play an online song to get recommendations."; return }
        currentPlaylist = null; val req = ++searchGeneration; status.text = "Finding songs like ${seed.title}…"
        io.submit {
            val found = runCatching { music.related(seed.id).map(Song::online) }
            SwingUtilities.invokeLater { if (!closing && req == searchGeneration) found.onSuccess { show(it); status.text = "More like ${seed.title}" }.onFailure { status.text = "Recommendations failed: ${it.message}" } }
        }
    }
    private fun discover() {
        val genres = arrayOf("New music", "Pop", "Rock", "Electronic", "Hip-hop", "Indie", "Jazz", "Classical", "R&B", "Metal", "Dance", "Acoustic")
        val chosen = JOptionPane.showInputDialog(this, "Browse a genre", "Discover", JOptionPane.PLAIN_MESSAGE, null, genres, genres[0]) as? String ?: return
        search.text = chosen; mode.selectedIndex = 1; runSearch()
    }
    private fun closeVideo(resumeAudio: Boolean) {
        videoGeneration++
        val p = videoPlayer
        val position = p?.status()?.time() ?: -1L
        videoPlayer = null
        p?.release()
        videoWindow?.dispose(); videoWindow = null
        if (resumeAudio && current != null && position >= 0 && !closing) start(current!!, position)
    }
    private fun openVideo() {
        val song = current ?: results.selectedValue ?: return
        if (song.file.isBlank() && offline) { status.text = "Online video is unavailable in offline mode."; return }
        val position = player.status().time().coerceAtLeast(0)
        closeVideo(false); val request = ++videoGeneration
        status.text = "Looking for video…"
        io.submit {
            val result = runCatching {
                if (song.file.isNotBlank()) {
                    check(File(song.file).isFile) { "File no longer exists" }; song.file to emptyList<String>()
                } else {
                    val service = org.schabi.newpipe.extractor.ServiceList.YouTube
                    val stream = org.schabi.newpipe.extractor.stream.StreamInfo.getInfo(service, service.streamLHFactory.fromId(song.id).url)
                    val selected = stream.videoStreams.filter { it.isUrl && it.deliveryMethod == org.schabi.newpipe.extractor.stream.DeliveryMethod.PROGRESSIVE_HTTP }
                        .maxByOrNull { Regex("\\d+").find(it.resolution.orEmpty())?.value?.toIntOrNull() ?: 0 }
                        ?: error("No compatible combined video and audio source")
                    selected.content to listOfNotNull(StreamUserAgents.forNewPipeUrl(selected.content)?.let { ":http-user-agent=$it" })
                }
            }
            SwingUtilities.invokeLater {
                if (!closing && request == videoGeneration) result.onSuccess { (url, opts) ->
                    val videoFactory = factory
                    val embedded = videoFactory.mediaPlayers().newEmbeddedMediaPlayer()
                    videoPlayer = embedded
                    val canvas = Canvas().apply { background = Color.BLACK }
                    val dialog = JDialog(this, "Groovio video — ${song.title}", false)
                    videoWindow = dialog
                    dialog.defaultCloseOperation = JDialog.DO_NOTHING_ON_CLOSE
                    dialog.layout = BorderLayout()
                    dialog.add(canvas, BorderLayout.CENTER)
                    dialog.add(JPanel(FlowLayout()).apply {
                        add(button("Play / pause") { embedded.controls().pause() })
                        add(button("Back 10s") { embedded.controls().skipTime(-10000) })
                        add(button("Forward 10s") { embedded.controls().skipTime(10000) })
                        add(button("Back to music") { closeVideo(true) })
                    }, BorderLayout.SOUTH)
                    dialog.addWindowListener(object : WindowAdapter() { override fun windowClosing(e: WindowEvent) { closeVideo(true) } })
                    embedded.videoSurface().set(videoFactory.videoSurfaces().newVideoSurface(canvas))
                    dialog.setSize(900, 540); dialog.setLocationRelativeTo(this); dialog.isVisible = true
                    stop()
                    current = song
                    embedded.events().addMediaPlayerEventListener(object : MediaPlayerEventAdapter() {
                        override fun playing(mediaPlayer: MediaPlayer) {
                            if (position > 0) mediaPlayer.submit { mediaPlayer.controls().setTime(position) }
                        }
                        override fun error(mediaPlayer: MediaPlayer) { SwingUtilities.invokeLater { if (videoPlayer === embedded) { status.text = "Video playback failed"; closeVideo(false) } } }
                    })
                    if (!embedded.media().play(url, *opts.toTypedArray())) { closeVideo(false); status.text = "Video could not open" }
                    else { embedded.audio().setVolume(volume.value); status.text = "Video player open" }
                }.onFailure { status.text = "Video unavailable: ${it.message}" }
            }
        }
    }
    private fun playbackFailed(message: String, cause: Throwable? = null) {
        acceptPlaybackErrors = false
        val song = current
        val diagnosis = cause?.let(YouTubeErrors::diagnose)
        val unavailable = YouTubeErrors.unavailableForPlayback(diagnosis)
        val onlineTrack = song != null && song.file.isBlank() && !offline &&
            downloadLibrary.saved.none { it.id == song.id && File(it.file).isFile }
        if (onlineTrack && song != null && diagnosis == null && playbackRetries < 2) {
            playbackRetries++
            val resume = maxOf(0L, pendingSeek, player.status().time())
            music.invalidate(song.id)
            start(song, resume, recovering = true)
            status.text = "Retrying ($playbackRetries/2): ${song.title}"
            return
        }
        stop()
        status.text = message; play.text = "Play"
        if (unavailable && skipFailed && ++consecutiveFailures <= queue.size.coerceAtLeast(1)) {
            rebuildShuffle()
            val order = if (shuffle.isSelected) shuffleOrder else queue.indices.toList()
            if (QueueTraversal.next(order, index, 1, repeatMode == 2) != null) move(1)
        }
    }
    private fun extendQueue(seed: Song) {
        val request = ++generation
        val known = queue.map { it.id }.toSet()
        status.text = "Finding more music…"
        io.submit {
            val found = runCatching { music.related(seed.id).map(Song::online).filterNot { it.id in known } }
            SwingUtilities.invokeLater {
                if (!closing && request == generation) found.onSuccess {
                    if (it.isEmpty()) { stop(); status.text = "Queue finished." }
                    else { queue = queue + it; move(1) }
                }.onFailure { stop(); status.text = "Queue finished; recommendations unavailable." }
            }
        }
    }
    private fun clearHistory() {
        if (JOptionPane.showConfirmDialog(this, "Clear listening history? Your library stays.", "History", JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION) return
        runCatching { history.replace(emptyList()); recentCollections.replace(emptyList()); cachedMixes = emptyList(); cachedMixDay = ""; status.text = "Listening history cleared." }
            .onFailure { status.text = "Could not clear history." }
    }
    private fun removeDownload() {
        val song = results.selectedValue ?: return
        if (JOptionPane.showConfirmDialog(this, "Remove this downloaded copy?", "Downloads", JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION) return
        deleteDownloads(listOf(song))
    }
    private fun removeAllDownloads() {
        if (JOptionPane.showConfirmDialog(this, "Remove all downloaded copies? Saved songs and playlists stay.", "Downloads", JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION) return
        deleteDownloads(downloadLibrary.saved.toList())
    }
    private fun deleteDownloads(items: List<Song>) {
        val root = File(dataDir, "audio").canonicalFile
        val removed = mutableSetOf<String>()
        for (song in items) {
            val file = File(song.file).canonicalFile
            if (file.parentFile != root) continue
            if (!file.exists() || file.delete()) removed += song.id
        }
        runCatching { downloadLibrary.replace(downloadLibrary.saved.filterNot { it.id in removed }) }
        if (currentDownloadView) { show(downloadLibrary.saved); currentDownloadView = true }
        status.text = "Removed ${removed.size} downloaded copies."
    }
    private fun selectOutput() {
        val devices = runCatching { player.audio().outputDevices() }.getOrDefault(emptyList())
        if (devices.isEmpty()) { status.text = "Start playback to list audio outputs."; return }
        val names = listOf("System default") + devices.map { it.longName }
        val option = JOptionPane.showInputDialog(this, "Playback output", "Audio device", JOptionPane.PLAIN_MESSAGE, null, names.toTypedArray(), names[0]) as? String ?: return
        val idx = names.indexOf(option)
        val id = if (idx > 0) devices[idx - 1].deviceId else null
        runCatching {
            player.audio().setOutputDevice(null, id)
            chosenOutput = id; preferences.put("audioOutput", id.orEmpty())
            status.text = "Selected: $option"
        }.onFailure { status.text = "Audio output could not be changed: ${it.message}" }
    }
    private fun onRepeat() {
        currentPlaylist = null; searchGeneration++
        val after = System.currentTimeMillis() - 30L * 24 * 60 * 60 * 1000
        val repeated = history.saved.filter { !it.spoken && (it.playedAt ?: 0L) >= after }.groupBy { it.id }.values
            .sortedByDescending { it.size }.map { it.last() }.take(50)
        show(repeated); status.text = "On Repeat — last 30 days"
    }
    private fun forgotten() {
        currentPlaylist = null; searchGeneration++
        val after = System.currentTimeMillis() - 30L * 24 * 60 * 60 * 1000
        val recent = history.saved.filter { (it.playedAt ?: 0L) >= after }.map { it.id }.toSet()
        show(library.saved.filter { !it.spoken && it.id !in recent }.take(50)); status.text = "Forgotten favourites"
    }
    private fun installTray() {
        if (!SystemTray.isSupported()) return
        runCatching {
            val image = WindowsBrand.image(32)
            val menu = PopupMenu()
            fun item(label: String, action: () -> Unit) { menu.add(MenuItem(label).apply { addActionListener { SwingUtilities.invokeLater { if (!closing) action() } } }) }
            item("Open Groovio") { isVisible = true; toFront() }
            item("Play / pause") { play.doClick() }
            item("Previous") { move(-1) }
            item("Next") { move(1) }
            item("Stop") { stop() }
            menu.addSeparator()
            item("Quit") { shutdown() }
            val icon = TrayIcon(image, "Groovio", menu).apply {
                isImageAutoSize = true
                addActionListener { SwingUtilities.invokeLater { if (!closing) { isVisible = true; toFront() } } }
            }
            SystemTray.getSystemTray().add(icon); trayIcon = icon
        }
    }
    private fun shutdown() {
        if (closing) return
        persistPlayback(); closeVideo(false); closeVisual(); fullTimer?.stop(); fullPlayer?.dispose(); sharedWindow?.dispose(); miniPanel?.dispose(); homePanel?.dispose(); searchPanel?.dispose(); nativePanel?.dispose(); searchScope.cancel(); closing = true; generation++; searchGeneration++
        timer.stop(); lyricTimer?.stop(); lyricDialog?.dispose(); downloadJobs.values.forEach { it.cancelled = true; it.future?.cancel(true) }; downloadExecutor.shutdownNow(); io.shutdownNow()
        trayIcon?.let { SystemTray.getSystemTray().remove(it) }; trayIcon = null
        mediaSession?.close(); mediaSession = null
        player.release(); factory.release(); dispose()
        if (testMode) { runCatching { preferences.removeNode() }; dataDir.deleteRecursively() }
    }
    private fun openSharedSearch() {
        if(safeMode) { search.requestFocusInWindow(); return }
        homeVisible=true; currentPlaylist=null; pageTitle.text="Search"; results.clearSelection(); searchGeneration++
        searchOffline.value=offline; searchRefresh.value++
        nativePage.value="search"; (mainCards.layout as CardLayout).show(mainCards,"search")
    }
    @Composable
    private fun sharedSearchContent() {
        val input by searchController.input.collectAsState()
        val state by searchController.state.collectAsState()
        SharedSearchScreen(
            input,state,online=!searchOffline.value,offlineOnly=searchOffline.value,
            onQueryChange={ searchController.onQueryChange(it) },onRetry={ searchController.retry() },
            currentMediaId=sharedState.value.currentMediaId?.let { "yt:$it" },
            onPlay={ tracks,i -> playHomeTracks(tracks.map(Song::online),i) },
            onPlayStored={ tracks,i -> playHomeTracks(tracks.map(::songFromModel),i) },
            spotifyImport=null,onPlaySpotify={ playHomeChart(it,false) },
            onPlaySpotifyFrom={ collection,start ->
                val req=++searchGeneration
                io.submit {
                    val tracks=runCatching { collection.tracks.drop(start).mapNotNull { spotify.match(it)?.let(Song::online) } }
                    SwingUtilities.invokeLater { if(!closing && req==searchGeneration) tracks.onSuccess { if(it.isNotEmpty()) playHomeTracks(it,0) }.onFailure { status.text="Spotify matching failed" } }
                }
            },
            onOpenAlbum={ openHomeAlbum(it) },onMore={ homeTrackMenu(songFromModel(it)) },
            onDownload={ tracks,i -> tracks.getOrNull(i)?.let { download(Song.online(it),true) } },
            onDownloadSpotify={ playHomeChart(it,true) },downloadsEnabled=downloadsEnabled && !searchOffline.value,
            recentCollections=homeCollections.value,onOpenCollection={ c -> if(c.playlistId!=null) openHomePlaylist(c.playlistId) else if(c.tracks.isNotEmpty()) show(c.tracks.map(::songFromModel)) else c.source?.let { openHomeAlbum(OnlineAlbum(it,c.title,null,c.artworkUri,c.kind)) } },
            onLongPressCollection={ c -> status.text=c.title },onBack={ showHome() },modifier=Modifier.background(GroovioColors.Background)
        )
    }
    private fun trackModel(song: Song): TrackEntity = TrackEntity(
        if(song.id.matches(Regex("[A-Za-z0-9_-]{11}"))) "yt:${song.id}" else File(song.file.ifBlank { song.id }).toURI().toString(),
        song.title,song.artist.ifBlank { null },song.artwork)
    private fun songFromModel(track: TrackEntity): Song {
        val id=track.mediaId.removePrefix("yt:")
        if(track.mediaId.startsWith("yt:")) return (followed.saved + spokenProgress.saved + downloadLibrary.saved + history.saved).lastOrNull { it.id==id }?.copy(title=track.title,artist=track.artist.orEmpty(),artwork=track.artworkUri) ?: Song(id,track.title,track.artist.orEmpty(),artwork=track.artworkUri)
        val file=runCatching { File(java.net.URI(track.mediaId)).absolutePath }.getOrDefault(id)
        return Song(file,track.title,track.artist.orEmpty(),file=file,artwork=track.artworkUri)
    }
    @Composable
    private fun sharedHomeContent() {
        var filter by remember { mutableStateOf("All") }
        HomeScreen(
            recent=homeRecent.value.map(::trackModel),likedCount=homeLikes.intValue,playlists=sharedPlaylists.value,
            currentMediaId=sharedState.value.currentMediaId?.let { "yt:$it" },
            onPlayRecent={ tracks,i -> playHomeTracks(tracks.map(::songFromModel),i) },
            onOpenLiked={ showLibrary() },onOpenPlaylist={ id -> openHomePlaylist(id) },
            onSearch={ openSharedSearch() },onOpenFiles={ showLocalHome() },
            onMore={ track -> homeTrackMenu(songFromModel(track)) },
            chart=homeChart.value,onPlayChart={ chart -> playHomeChart(chart,false) },onDownloadChart={ chart -> playHomeChart(chart,true) },
            downloadsEnabled=downloadsEnabled && !offline,recentCollections=homeCollections.value,
            onOpenCollection={ c -> if(c.playlistId!=null) openHomePlaylist(c.playlistId) else if(c.tracks.isNotEmpty()) { currentPlaylist=null; show(c.tracks.map(::songFromModel)) } else c.source?.let { openHomeAlbum(OnlineAlbum(it,c.title,null,c.artworkUri,c.kind)) } },
            onOpenMix={ mix -> currentPlaylist=null; show(mix.tracks.map(Song::online)); pageTitle.text=mix.title },
            onPlaylistLongPress={ collection,section ->
                if(JOptionPane.showConfirmDialog(this,"Hide ${collection.title} from this Home shelf? Your library stays.","Home",JOptionPane.YES_NO_OPTION)==JOptionPane.YES_OPTION) {
                    homeHidden.value=homeHidden.value+HomeCardPolicy.key(section,collection.id)
                    preferences.put("hiddenHomeCards",org.json.JSONArray(homeHidden.value.toList()).toString())
                }
            },
            hiddenHomeCards=homeHidden.value,personalMixes=homeMixes.value,
            onSaveMix={ mix ->
                val name=mix.title.replace(Regex("[^a-zA-Z0-9 _-]"),"_").take(75)
                val dest=File(playlists,"$name.properties")
                if(!dest.exists()) Library(dest).replace(mix.tracks.map(Song::online))
                syncSharedPlaylists(); status.text="Saved $name"
            },
            related=homeRelated.value,discover=homeDiscover.value,onOpenAlbum={ openHomeAlbum(it) },
            onOpenSettings={ nativePage.value="settings" },onPlayRelated={ tracks,i -> playHomeTracks(tracks.map(Song::online),i) },
            filter=filter,onFilter={ label -> if(label=="Podcasts" || label=="Audiobooks") spokenBrowse(label) else filter=label },
            modifier=Modifier.background(GroovioColors.Background),localFilesLabel="PC files"
        )
    }
    private fun playHomeTracks(items: List<Song>, i: Int) {
        if(i !in items.indices) return
        queue=items; index=i; shuffleQueue=emptyList(); shuffleOrder=emptyList(); start(queue[index])
    }
    private fun openHomePlaylist(id: Long) {
        val file=playlistFiles().getOrNull(id.toInt()) ?: return
        val list=Library(file); searchGeneration++; currentPlaylist=list; playlistFile=file; show(list.saved); pageTitle.text=file.nameWithoutExtension
    }
    private fun showLocalHome() {
        val items=(downloadLibrary.saved+localLibrary.saved).filter { it.file.isNotBlank() && File(it.file).isFile }.distinctBy { it.id }
        if(items.isEmpty()) openFiles() else { currentPlaylist=null; searchGeneration++; show(items); pageTitle.text="Your music" }
    }
    private fun homeTrackMenu(song: Song) {
        val actions=arrayOf("Play","Save / remove","Add to queue","Add to playlist","Download")
        when(JOptionPane.showInputDialog(this,song.title,"Song",JOptionPane.PLAIN_MESSAGE,null,actions,actions[0]) as? String) {
            "Play" -> playHomeTracks(listOf(song),0)
            "Save / remove" -> { toggleSave(song); homeLikes.intValue=library.saved.size }
            "Add to queue" -> { queue=queue+song; status.text="Queued ${song.title}" }
            "Add to playlist" -> choosePlaylist(song)
            "Download" -> download(song)
        }
    }
    private fun openHomeAlbum(album: OnlineAlbum) {
        if(offline) { status.text="Collection unavailable offline"; return }
        currentPlaylist=null; val req=++searchGeneration
        io.submit {
            val found=runCatching { music.albumTracks(album).map(Song::online) }
            SwingUtilities.invokeLater { if(!closing && req==searchGeneration) found.onSuccess {
                recentCollections.replace((recentCollections.saved.filterNot { row -> row.id==album.url }+Song(album.url,album.title,album.artist.orEmpty(),artwork=album.thumbnailUrl)).takeLast(50))
                show(it); pageTitle.text=album.title
            }.onFailure { status.text="Collection unavailable: ${it.message}" } }
        }
    }
    private fun playHomeChart(chart: SpotifyCollection, save: Boolean) {
        if(offline) return
        if(save && JOptionPane.showConfirmDialog(this,"Download chart tracks you have permission to save?","Download",JOptionPane.YES_NO_OPTION)!=JOptionPane.YES_OPTION) return
        val req=++searchGeneration
        io.submit {
            val tracks=runCatching { chart.tracks.mapNotNull { spotify.match(it)?.let(Song::online) } }
            SwingUtilities.invokeLater { if(!closing && req==searchGeneration) tracks.onSuccess {
                if(save && downloadsEnabled) it.forEach { song -> enqueueDownload(song) }
                if(it.isNotEmpty()) playHomeTracks(it,0)
            }.onFailure { status.text="Chart unavailable: ${it.message}" } }
        }
    }
    private fun showHome() {
        searchGeneration++; currentPlaylist=null; activeSpokenCollection=null
        nativePage.value="home"; homeVisible=true; pageTitle.text="Home"; results.clearSelection()
        val available=(downloadLibrary.saved+localLibrary.saved).filter { it.file.isNotBlank() && File(it.file).isFile }.map { it.id }.toSet()
        homeRecent.value=history.saved.asReversed().filter { !it.spoken && (!offline || it.id in available) }.distinctBy { it.id }.take(50)
        homeLikes.intValue=library.saved.size
        syncSharedPlaylists(); updateSharedState()
        homeCollections.value=if(offline) emptyList() else recentCollections.saved.asReversed().take(20).map { RecentCollection(it.id,it.title,"Album",it.artwork,emptyList(),source=it.id) }
        homeHidden.value=runCatching { val a=org.json.JSONArray(preferences.get("hiddenHomeCards","[]")); (0 until a.length()).map { a.getString(it) }.toSet() }.getOrDefault(emptySet())
        refreshLibraryUi(); (mainCards.layout as CardLayout).show(mainCards,"home")
        status.text=if(safeMode) "Compatibility mode · use Check updates to recover. Your library is unchanged." else if(offline) "Offline mode · your local library" else "Discover music, podcasts and audiobooks."
        if(testMode || offline || safeMode) { homeMixes.value=emptyList(); homeChart.value=null; homeDiscover.value=emptyList(); homeRelated.value=null; return }
        if(homeLoading || System.currentTimeMillis()-homeLoadAt<600000) return
        homeLoading=true
        val seeds=com.groovio.app.ui.home.MixSelection.seeds(library.saved.filterNot { it.spoken }.map(::trackModel),homeRecent.value.map(::trackModel))
        io.submit {
            val personal=com.groovio.app.ui.home.MixSelection.diversify(seeds.mapIndexed { i,seed ->
                PersonalMix("daily-${i+1}","Daily Mix ${i+1} — ${seed.artist ?: seed.title}",seed.title,
                    runCatching { music.related(seed.mediaId.removePrefix("yt:")) }.getOrDefault(emptyList()))
            })
            val chart=runCatching { ChartDiscovery().ukChart() }.getOrNull()
            val discovery=listOf("New music","Popular albums").mapNotNull { label ->
                val albums=runCatching { music.searchAlbums(label).take(12) }.getOrDefault(emptyList())
                if(albums.isEmpty()) null else DiscoverShelf(label,albums=albums)
            }
            SwingUtilities.invokeLater { if(!closing) {
                homeLoading=false; homeLoadAt=System.currentTimeMillis()
                if(!offline) { homeMixes.value=personal; homeChart.value=chart; homeDiscover.value=discovery; homeRelated.value=personal.firstOrNull()?.let { RelatedShelf(it.reason,it.tracks) } }
            } }
        }
    }
    fun verifyStartup() {
        check(testMode)
        check(mainCards.componentCount == 2)
        check(safeMode || contentPane === nativePanel)
        check(homeVisible)
        val song = Song("abcdefghijk","UI smoke test","Groovio")
        show(listOf(song))
        check(songs.size() == 1 && results.selectedValue == song)
        showHome()
        check(homeVisible)
        // Force the actual shared mini-player to compose, without starting an online stream.
        sharedState.value = PlayerUiState(connected=true,hasItem=true,title=song.title,artist=song.artist)
        isVisible=true
    }
    fun verifySearch() { check(testMode); openSharedSearch() }
    fun searchReady() = searchComposed.get()
    fun verifyLibrary() { check(testMode); openNativeLibrary() }
    fun libraryReady() = libraryComposed.get()
    fun verifySettings() { check(testMode); nativePage.value="settings" }
    fun settingsReady() = settingsComposed.get()
    fun finishStartupTest() { check(testMode); shutdown() }
    private fun showQueue() {
        currentPlaylist = null; searchGeneration++
        show(queue); queueView = true
        if (index in queue.indices) results.selectedIndex = index
        status.text = "Queue — ${queue.size} tracks"
    }
    private fun editQueue() {
        if (shuffle.isSelected) { status.text = "Turn shuffle off to edit the fixed queue order."; return }
        val selected = results.selectedIndex
        if (selected !in queue.indices) return
        val options = arrayOf("Remove", "Move up", "Move down", "Play next")
        val action = JOptionPane.showInputDialog(this, "Edit queued track", "Queue", JOptionPane.PLAIN_MESSAGE, null, options, options[0]) as? String ?: return
        if (selected == index && action == "Remove") { status.text = "Cannot remove the currently playing track."; return }
        val items = queue.toMutableList()
        when (action) {
            "Remove" -> { items.removeAt(selected); if (selected < index) index-- }
            "Move up", "Move down" -> {
                val target = selected + if (action == "Move up") -1 else 1
                if (target !in items.indices) return
                java.util.Collections.swap(items, selected, target)
                index = when (index) { selected -> target; target -> selected; else -> index }
            }
            "Play next" -> {
                if (selected == index) return
                val song = items.removeAt(selected)
                if (selected < index) index--
                items.add((index + 1).coerceIn(0, items.size), song)
            }
        }
        queue = items; showQueue(); persistPlayback()
    }
    private fun recentSearches() {
        if (searchHistory.saved.isEmpty()) { status.text = "No recent searches"; return }
        val choices = searchHistory.saved.asReversed().map { it.title }.toTypedArray()
        val selected = JOptionPane.showInputDialog(this, "Recent searches", "Last Groove", JOptionPane.PLAIN_MESSAGE, null, choices, choices[0]) as? String ?: return
        search.text = selected; runSearch()
    }
    private fun collectionHistory() {
        val entries = recentCollections.saved.asReversed()
        if (entries.isEmpty()) { status.text = "No recent collections"; return }
        if (offline) { status.text = "Open saved playlists or downloaded files offline"; return }
        val choices = entries.mapIndexed { i, song -> "${i+1}. ${song.title}" }.toTypedArray()
        val selected = JOptionPane.showInputDialog(this, "Recently opened collections", "Last Groove", JOptionPane.PLAIN_MESSAGE, null, choices, choices[0]) as? String ?: return
        val chosen = entries[choices.indexOf(selected)]
        val req = ++searchGeneration; currentPlaylist = null
        io.submit {
            val found = runCatching { music.albumTracks(OnlineAlbum(chosen.id, chosen.title, chosen.artist, chosen.artwork)).map(Song::online) }
            SwingUtilities.invokeLater { if (!closing && req == searchGeneration) found.onSuccess { show(it); status.text = chosen.title }.onFailure { status.text = "Collection unavailable: ${it.message}" } }
        }
    }
    private fun handleMediaAction(action: String) {
        when (action) {
            "play" -> if (!player.status().isPlaying) play.doClick()
            "pause" -> if (player.status().isPlaying) player.controls().pause()
            "next" -> move(1)
            "previous" -> move(-1)
            "stop" -> stop()
            else -> if (action.startsWith("seek:")) action.removePrefix("seek:").toLongOrNull()?.let { ms ->
                if (ms >= 0 && player.status().isSeekable) player.controls().setTime(ms.coerceAtMost(player.status().length().coerceAtLeast(0)))
            }
        }
    }
    private fun spokenBrowse(kind: String) {
        spokenKind = kind
        val choices = arrayOf("Search recordings", "Search collections", "Saved recordings", "Continue listening", "Followed collections")
        when (JOptionPane.showInputDialog(this, kind, "Groovio", JOptionPane.PLAIN_MESSAGE, null, choices, choices[0]) as? String) {
            "Search recordings" -> { search.text = ""; mode.selectedIndex = 3; search.requestFocusInWindow(); status.text = "Search $kind" }
            "Search collections" -> {
                if (offline) { status.text = "Collection discovery unavailable offline"; return }
                val q = JOptionPane.showInputDialog(this, "Search $kind collections")?.trim()?.takeIf { it.isNotBlank() } ?: return
                val req = ++searchGeneration
                status.text = "Finding $kind collections…"
                io.submit {
                    val found = runCatching { music.searchSpokenCollections("$q $kind") }
                    SwingUtilities.invokeLater { if (!closing && req == searchGeneration) found.onSuccess { albums ->
                        if (albums.isEmpty()) { status.text = "No collections found"; return@onSuccess }
                        val names = albums.mapIndexed { i, a -> "${i+1}. ${a.title}" }.toTypedArray()
                        val selected = JOptionPane.showInputDialog(this, "Choose a collection", kind, JOptionPane.PLAIN_MESSAGE, null, names, names[0]) as? String ?: return@onSuccess
                        val album = albums[names.indexOf(selected)]
                        openSpokenCollection(Song(album.url, album.title, kind, artwork = album.thumbnailUrl, spoken = true, spokenType = kind))
                    }.onFailure { status.text = "Collection search failed: ${it.message}" } }
                }
            }
            "Saved recordings" -> { currentPlaylist = null; searchGeneration++; show(followed.saved.filter { it.spoken && (it.spokenType ?: "Podcasts") == kind && (!offline || downloadLibrary.saved.any { d -> d.id == it.id && File(d.file).isFile }) }); status.text = "Saved recordings" }
            "Continue listening" -> {
                currentPlaylist = null; searchGeneration++
                val items = (spokenProgress.saved + history.saved + followed.saved).filter { it.spoken && (it.spokenType ?: "Podcasts") == kind && preferences.getLong("spoken.${it.id}",0)>0 && (!offline || downloadLibrary.saved.any { d -> d.id == it.id && File(d.file).isFile }) }.distinctBy { it.id }
                show(items); status.text = "Continue listening"
            }
            "Followed collections" -> showFollowed()
        }
    }
    private fun spokenCache(collection: Song): Library {
        val key = java.security.MessageDigest.getInstance("SHA-256").digest(collection.id.toByteArray()).joinToString("") { "%02x".format(it) }
        return Library(File(dataDir,"spoken-collections/$key.properties"))
    }
    private fun showFollowed() {
        val entries = spokenCollections.saved
        if (entries.isEmpty()) { currentPlaylist = null; searchGeneration++; show(followed.saved); status.text = "Saved recordings; no followed collections yet"; return }
        val names = entries.mapIndexed { i, song -> "${i+1}. ${song.title} · ${song.artist}" }.toTypedArray()
        val choice = JOptionPane.showInputDialog(this, "Followed collections", "Podcasts and audiobooks", JOptionPane.PLAIN_MESSAGE,null,names,names[0]) as? String ?: return
        openSpokenCollection(entries[names.indexOf(choice)])
    }
    private fun openSpokenCollection(collection: Song) {
        currentPlaylist = null
        val req = ++searchGeneration
        val cached = spokenCache(collection)
        fun display(tracks: List<Song>) {
            val playable = if (offline) tracks.filter { song -> downloadLibrary.saved.any { it.id == song.id && File(it.file).isFile } } else tracks
            show(playable); activeSpokenCollection = collection; status.text = "${collection.title} · ${playable.size} recordings"
        }
        if (cached.saved.isNotEmpty() || offline) display(cached.saved.toList())
        if (offline) return
        io.submit {
            val result = runCatching { music.albumTracks(OnlineAlbum(collection.id,collection.title,null,collection.artwork,"Playlist")).map { Song.online(it).copy(spoken = true, spokenType = collection.spokenType ?: collection.artist.takeIf { kind -> kind in listOf("Podcasts","Audiobooks") } ?: "Podcasts") } }
            SwingUtilities.invokeLater { if (!closing && req == searchGeneration) result.onSuccess {
                runCatching { cached.replace(it) }; display(it)
            }.onFailure { if (cached.saved.isEmpty()) status.text = "Collection unavailable: ${it.message}" } }
        }
    }
    private fun toggleSpokenCollection(collection: Song) {
        runCatching { spokenCollections.toggle(collection) }.onSuccess {
            status.text = if (spokenCollections.saved.any { it.id == collection.id }) "Following ${collection.title}" else "Unfollowed ${collection.title}"
        }.onFailure { status.text = "Could not update followed collections" }
    }
    private fun exportSpoken(): org.json.JSONArray = org.json.JSONArray().apply {
        (followed.saved + spokenProgress.saved + history.saved.filter { it.spoken }).distinctBy { it.id }.filter { it.id.matches(Regex("[A-Za-z0-9_-]{11}")) }.forEach { song ->
            put(spokenRow(song, song.spokenType ?: "Podcasts", preferences.getLong("spoken.${song.id}",0), followed.saved.any { it.id == song.id }))
        }
    }
    private fun spokenRow(song: Song, kind: String, position: Long = 0, saved: Boolean = true) = org.json.JSONObject()
        .put("id",song.id).put("title",song.title).put("artist",song.artist).put("art",song.artwork.orEmpty()).put("duration",song.duration ?: 0)
        .put("kind",kind).put("position",position).put("saved",saved)
    private fun exportSpokenCollections(): org.json.JSONArray = org.json.JSONArray().apply {
        spokenCollections.saved.forEach { collection ->
            put(org.json.JSONObject().put("url",collection.id).put("title",collection.title).put("artist","").put("art",collection.artwork.orEmpty())
                .put("kind",collection.artist.takeIf { it in listOf("Podcasts","Audiobooks") } ?: "Podcasts")
                .put("tracks",org.json.JSONArray().apply { spokenCache(collection).saved.forEach { put(spokenRow(it,collection.artist)) } }))
        }
    }
    private fun importSpoken(root: org.json.JSONObject) {
        fun track(row: org.json.JSONObject): Song? {
            val id = row.optString("id")
            if (!id.matches(Regex("[A-Za-z0-9_-]{11}"))) return null
            return Song(id,row.optString("title").take(2000),row.optString("artist").take(2000),duration=row.optLong("duration").takeIf { it>0 },artwork=row.optString("art").takeIf { it.startsWith("https://") },spoken=true,spokenType=row.optString("kind").takeIf { it in listOf("Podcasts","Audiobooks") })
        }
        val rows = root.optJSONArray("spoken")
        if (rows != null) {
            require(rows.length() <= 5000)
            val saved = mutableListOf<Song>()
            for (i in 0 until rows.length()) {
                val row = rows.getJSONObject(i); val song = track(row) ?: continue
                val pos = row.optLong("position").coerceAtLeast(0)
                if (preferences.getLong("spoken.${song.id}",0)==0L) preferences.putLong("spoken.${song.id}",pos)
                if (pos > 0) spokenProgress.add(song)
                if (row.optBoolean("saved",true)) saved += song
            }
            followed.replace((followed.saved + saved).distinctBy { it.id })
        }
        val collections = root.optJSONArray("spokenCollections")
        if (collections != null) {
            require(collections.length()<=1000)
            val added = mutableListOf<Song>()
            for (i in 0 until collections.length()) {
                val row = collections.getJSONObject(i)
                val url = row.optString("url")
                if (YouTubeLinks.playlistId(url)==null) continue
                val kind = row.optString("kind").takeIf { it in listOf("Podcasts","Audiobooks") } ?: continue
                val collection = Song(url,row.optString("title").take(2000),kind,artwork=row.optString("art").takeIf { it.startsWith("https://") },spoken=true,spokenType=kind)
                val tracks = row.optJSONArray("tracks") ?: continue
                require(tracks.length()<=5000)
                val cache = spokenCache(collection)
                if (cache.saved.isEmpty()) cache.replace((0 until tracks.length()).mapNotNull { track(tracks.getJSONObject(it)) })
                added += collection
            }
            spokenCollections.replace((spokenCollections.saved+added).distinctBy { it.id })
        }
    }
    private fun refreshNetwork() {
        networkCheckedAt = System.currentTimeMillis()
        io.submit {
            val available = WindowsNetwork.isUnmetered()
            SwingUtilities.invokeLater {
                if (!closing) {
                    val changed = networkUnmetered != available
                    networkUnmetered = available
                    if (changed && available && unmeteredOnly && downloadsEnabled && !offline) {
                        downloadJobs.values.filter { it.state.startsWith("Waiting") }.forEach { enqueueDownload(it.song, it.playAfter) }
                    }
                    if (!available && landscapeMode == "wifi") closeVisual()
                }
            }
        }
    }
    private fun exportSettings() = org.json.JSONObject().apply {
        put("dataSaver", dataSaver); put("autoplay", autoplay); put("downloads", downloadsEnabled); put("wifi", unmeteredOnly)
        put("prepareNext", prepareNext); put("spokenSpeed", spokenSpeed); put("normalise", normalise)
        put("skipFailed", skipFailed); put("fadeSongs", fadeSeconds > 0); put("offlineOnly", offline)
        put("landscapeVideoMode", landscapeMode); put("highResolutionMobileArtwork", highResolutionArt)
        put("equalizerEnabled", eqEnabled); put("equalizerBands", org.json.JSONArray(List(5) { preferences.getInt("eq$it", 0).coerceIn(-6,6) }))
    }
    private fun restoreSettings(j: org.json.JSONObject) {
        dataSaver = j.optBoolean("dataSaver", false); autoplay = j.optBoolean("autoplay", true)
        downloadsEnabled = j.optBoolean("downloads", true); unmeteredOnly = j.optBoolean("wifi", true)
        prepareNext = j.optBoolean("prepareNext", false); spokenSpeed = j.optDouble("spokenSpeed", 1.0).toFloat().coerceIn(0.5f,2f)
        normalise = j.optBoolean("normalise", false); skipFailed = j.optBoolean("skipFailed", false); fadeSeconds = if (j.optBoolean("fadeSongs", false)) 3 else 0
        offline = j.optBoolean("offlineOnly", false); landscapeMode = j.optString("landscapeVideoMode", "off").takeIf { it in listOf("off","wifi","always") } ?: "off"
        highResolutionArt = j.optBoolean("highResolutionMobileArtwork", false); eqEnabled = j.optBoolean("equalizerEnabled", false)
        val bands = List(5) { j.optJSONArray("equalizerBands")?.optInt(it,0)?.coerceIn(-6,6) ?: 0 }
        for ((key, value) in mapOf("dataSaver" to dataSaver,"autoplay" to autoplay,"downloadsEnabled" to downloadsEnabled,"unmeteredOnly" to unmeteredOnly,"prepareNext" to prepareNext,"normalise" to normalise,"skipFailed" to skipFailed,"offline" to offline,"highResolutionArt" to highResolutionArt,"eqEnabled" to eqEnabled)) preferences.putBoolean(key,value)
        preferences.putFloat("spokenSpeed", spokenSpeed); preferences.putInt("fadeSeconds", fadeSeconds); preferences.put("landscapeMode", landscapeMode)
        bands.forEachIndexed { i, v -> preferences.putInt("eq$i",v) }
        applyEq(bands); music.clearCache(); closeVisual()
        if (offline && current?.file.isNullOrBlank() && downloadLibrary.saved.none { it.id == current?.id && File(it.file).isFile }) stop()
    }
    private fun refreshFullArt() {
        val label = fullArt ?: return
        val img = fullImage ?: return
        val size = minOf(label.width, label.height).coerceIn(100, 1000)
        val factor = minOf(size.toDouble() / img.width, size.toDouble() / img.height)
        label.icon = ImageIcon(img.getScaledInstance((img.width * factor).toInt().coerceAtLeast(1), (img.height * factor).toInt().coerceAtLeast(1), Image.SCALE_SMOOTH))
        label.text = ""
    }
    private fun closeVisual() {
        visualRequest++; visualSong = null
        visualPlayer?.release(); visualPlayer = null
        visualCards?.let { (it.layout as CardLayout).show(it,"art") }
    }
    private fun updateVisual() {
        val dialog = fullPlayer ?: return
        val song = current
        val permitted = dialog.isVisible && dialog.width > dialog.height && landscapeMode != "off" && (landscapeMode == "always" || networkUnmetered) && !offline && song != null && !song.spoken && song.file.isBlank()
        if (!permitted) { if (visualSong != null) closeVisual(); return }
        if (song == null || !song.id.matches(Regex("[A-Za-z0-9_-]{11}"))) return
        if (visualSong == song.id) {
            val vp = visualPlayer ?: return
            if (player.status().isPlaying != vp.status().isPlaying) vp.controls().setPause(!player.status().isPlaying)
            val expected = player.status().time()
            if (expected >= 0 && vp.status().isSeekable && abs(vp.status().time() - expected) > 1800) vp.controls().setTime(expected)
            return
        }
        if (!player.status().isPlaying) return
        closeVisual(); visualSong = song.id; val request = ++visualRequest
        io.submit {
            val result = runCatching {
                val service = org.schabi.newpipe.extractor.ServiceList.YouTube
                val stream = org.schabi.newpipe.extractor.stream.StreamInfo.getInfo(service,service.streamLHFactory.fromId(song.id).url)
                val source = stream.videoStreams.filter { it.isUrl && it.deliveryMethod == org.schabi.newpipe.extractor.stream.DeliveryMethod.PROGRESSIVE_HTTP }
                    .maxByOrNull { Regex("\\d+").find(it.resolution.orEmpty())?.value?.toIntOrNull() ?: 0 } ?: error("No video")
                source.content to listOfNotNull(StreamUserAgents.forNewPipeUrl(source.content)?.let { ":http-user-agent=$it" })
            }
            SwingUtilities.invokeLater {
                if (!closing && request == visualRequest && fullPlayer?.isVisible == true) result.onSuccess { (url, options) ->
                    val canvas = visualCanvas ?: return@onSuccess
                    val cards = visualCards ?: return@onSuccess
                    runCatching {
                        val vp = factory.mediaPlayers().newEmbeddedMediaPlayer()
                        visualPlayer = vp
                        (cards.layout as CardLayout).show(cards, "video")
                        vp.videoSurface().set(factory.videoSurfaces().newVideoSurface(canvas))
                        vp.events().addMediaPlayerEventListener(object : MediaPlayerEventAdapter() {
                            override fun error(mediaPlayer: MediaPlayer) { SwingUtilities.invokeLater { if (visualPlayer === vp) { closeVisual(); visualSong = song.id } } }
                        })
                        check(vp.media().play(url, *(options + ":no-audio").toTypedArray()))
                        vp.audio().setMute(true)
                    }.onFailure { closeVisual(); visualSong = song.id }
                }
            }
        }
    }
    private fun playlistFiles(): List<File> = playlists.listFiles { f -> f.isFile && f.extension == "properties" }?.sortedBy { it.name }.orEmpty()
    private fun syncSharedPlaylists() {
        sharedPlaylists.value = playlistFiles().mapIndexed { i, file -> PlaylistSummary(i.toLong(),file.nameWithoutExtension,Library(file).saved.size) }
    }
    private fun updateSharedState() {
        rebuildShuffle()
        val order = if (shuffle.isSelected) shuffleOrder else queue.indices.toList()
        val next = QueueTraversal.next(order,index,1,repeatMode==2)
        val previous = QueueTraversal.next(order,index,-1,repeatMode==2)
        val song = current
        val duration = player.status().length().takeIf { it>0 } ?: song?.duration
        sharedState.value = PlayerUiState(
            connected = true, hasItem = song!=null, title = song?.title.orEmpty(), artist = song?.artist,
            artworkUri = song?.artwork, isPlaying = player.status().isPlaying, isBuffering = resolving,
            durationMs = duration, hasNext = next!=null, hasPrevious = previous!=null,
            nextArtworkUri = next?.let { queue.getOrNull(it)?.artwork }, previousArtworkUri = previous?.let { queue.getOrNull(it)?.artwork },
            shuffle = shuffle.isSelected, repeatMode = repeatMode, audioLabel = info.text.takeIf { it.isNotBlank() && it != song?.artist },
            queue = queue.mapIndexed { i,t -> QueueEntry(i,t.title,t.artist) }, upcomingIndices = order.drop((order.indexOf(index)+1).coerceAtLeast(0)),
            currentIndex = index, currentMediaId = song?.id)
        sharedPosition.longValue = player.status().time().coerceAtLeast(0)
        collectionDownloads.value=CollectionDownloadState(downloadsEnabled,offline,downloadLibrary.saved.filter { File(it.file).isFile }.map { "yt:${it.id}" }.toSet(),downloadJobs.values.filter { it.state in listOf("Queued","Downloading") }.associate { "yt:${it.song.id}" to it.progress },::enqueueStoredCollection)
        sharedLiked.value = song!=null && library.saved.any { it.id==song.id }
        sharedArtPolicy.value = DesktopArtPolicy(File(dataDir,"artwork"),offline,networkUnmetered || highResolutionArt)
        if(searchOffline.value != offline) { searchOffline.value=offline; searchRefresh.value++ }
    }
    private fun showFullPlayer() {
        if (current == null) { status.text = "Select a song first"; return }
        if(safeMode) { showLegacyLandscapePlayer(); return }
        priorPage=nativePage.value; syncSharedPlaylists(); updateSharedState(); nativePage.value="player"
    }
    @Composable
    private fun NativePlayer() {
                    var queueOpen by remember { mutableStateOf(false) }
                    val sleep by sharedSleep.state.collectAsState()
                    Column(Modifier.fillMaxSize().background(GroovioColors.Background)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            TextButton(onClick = { showLegacyLandscapePlayer() }) { Text("Landscape / video") }
                        }
                        ComposeBox(Modifier.weight(1f).fillMaxWidth()) {
                            if (queueOpen) QueueScreen(
                                state = sharedState.value, onBack = { queueOpen = false },
                                onPlayAt = { i -> if (i in queue.indices) { index=i; start(queue[i]); updateSharedState() } },
                                onRemoveAt = { i ->
                                    if (i in queue.indices && i!=index) { queue=queue.filterIndexed { n,_ -> n!=i }; if(i<index) index--; persistPlayback(); updateSharedState() }
                                },
                                onMove = { from,to ->
                                    if (!shuffle.isSelected && from in queue.indices && to in queue.indices && from!=index) {
                                        val next=queue.toMutableList(); next.add(to,next.removeAt(from))
                                        index=when { from<index && to>=index -> index-1; from>index && to<=index -> index+1; else -> index }
                                        queue=next; persistPlayback(); updateSharedState()
                                    }
                                })
                            else SharedPlayerScreen(
                                state = sharedState.value, positionMs = sharedPosition.longValue, onCollapse = { nativePage.value=priorPage },
                                onOpenQueue = { queueOpen = true }, onTogglePlay = { play.doClick() },
                                onSeek = { if (player.status().isSeekable) player.controls().setTime(it) },
                                onNext = { move(1) }, onPrevious = { move(-1) },
                                onToggleShuffle = { shuffle.doClick(); updateSharedState() },
                                onCycleRepeat = { repeat.doClick(); updateSharedState() },
                                isFavourite = sharedLiked.value, onToggleFavourite = { current?.let(::toggleSave); updateSharedState() },
                                playlists = sharedPlaylists.value,
                                onAddToPlaylist = { id -> current?.let { song -> playlistFiles().getOrNull(id.toInt())?.let { Library(it).add(song) } }; syncSharedPlaylists() },
                                onAddToNewPlaylist = { name -> current?.let { song ->
                                    val valid = name.trim().takeIf { it.matches(Regex("[a-zA-Z0-9 _-]{1,80}")) }
                                    if (valid != null) Library(File(playlists,"$valid.properties")).add(song)
                                }; syncSharedPlaylists() },
                                onOpenArtist = { artist -> search.text=artist; mode.selectedIndex=4; runSearch() },
                                sleepTimer = sleep, onSetSleepTimer = { sleepAt=0; sharedSleep.set(it) },
                                onSetSpeed = { speed -> spokenSpeed=speed; player.controls().setRate(speed); preferences.putFloat("spokenSpeed",speed) },
                                onOpenOutput = { selectOutput() },
                                lyricsContent = { tint,dismiss -> SharedLyricsOverlay(
                                    sharedState.value,sharedPosition.longValue,tint,
                                    { if(player.status().isSeekable) player.controls().setTime(it) },dismiss,
                                    load = { track -> if(!offline) lyricsRepository.load(track) else {
                                        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                            val identity=listOf(track.mediaId,track.title,track.artist,track.durationMs?:0L).joinToString("|")
                                            val digest=java.security.MessageDigest.getInstance("SHA-256").digest(identity.toByteArray()).joinToString("") { "%02x".format(it) }
                                            val cache=File(dataDir,"lyrics/$digest.json")
                                            val doc=if(cache.isFile) lyricsRepository.decode(cache.readText(),track) else null
                                            if(doc==null) LyricsLookup.Missing else LyricsLookup.Found(doc)
                                        }
                                    } }) })
                        }
                    }
    }
    private fun enqueueStoredCollection(tracks:List<TrackEntity>) {
        if(offline || !downloadsEnabled) return
        if(JOptionPane.showConfirmDialog(this,"Save recordings you have permission to download?","Download",JOptionPane.YES_NO_OPTION)!=JOptionPane.YES_OPTION) return
        tracks.filter { it.mediaId.startsWith("yt:") }.map(::songFromModel).forEach { enqueueDownload(it) }
    }
    private fun refreshLibraryUi() {
        syncSharedPlaylists()
        val musicHistory=history.saved.filterNot { it.spoken }
        libraryLikes.value=library.saved.map(::trackModel)
        homeLikes.intValue=libraryLikes.value.size
        libraryRecent.value=musicHistory.asReversed().distinctBy { it.id }.take(50).map(::trackModel)
        libraryLists.value=sharedPlaylists.value
        val cutoff=System.currentTimeMillis()-30L*24*60*60*1000
        val recent=musicHistory.filter { (it.playedAt?:0)>=cutoff }
        libraryRepeat.value=recent.groupBy { it.id }.values.sortedByDescending { it.size }.take(50).map { trackModel(it.last()) }
        val played=recent.map { it.id }.toSet()
        libraryForgotten.value=library.saved.filter { it.id !in played }.take(50).map(::trackModel)
        libraryCollections.value=homeCollections.value
        playlistRows.value=playlistFiles().mapIndexed { i,file ->
            i.toLong() to Library(file).saved.mapIndexed { n,song -> PlaylistItem(n,trackModel(song)) }
        }.toMap()
        libraryFollowed.value=spokenCollections.saved.map { c ->
            SpokenCollection(OnlineAlbum(c.id,c.title,null,c.artwork,"Playlist"),c.spokenType?:c.artist,spokenCache(c).saved.map { OnlineTrack(it.id,it.title,it.artist,it.duration,it.artwork) })
        }
        librarySavedSpoken.value=followed.saved.map { song ->
            SpokenItem(OnlineTrack(song.id,song.title,song.artist,song.duration,song.artwork),song.spokenType?:"Podcasts",preferences.getLong("spoken.${song.id}",0))
        }
    }
    private val nativeLibraryModel: LibraryUiModel by lazy {
        object:LibraryUiModel {
            override val favourites=libraryLikes
            override val recent=libraryRecent
            override val playlists=libraryLists
            override val onRepeat=libraryRepeat
            override val forgottenFavourites=libraryForgotten
            override val recentCollections=libraryCollections
            override val followed=libraryFollowed
            override val savedSpoken=librarySavedSpoken
            override fun openSpoken(url:String) { spokenCollections.saved.firstOrNull { it.id==url }?.let(::openSpokenCollection) }
            override fun playlistName(id:Long):Flow<String?> = libraryLists.map { list -> list.firstOrNull { it.id==id }?.name }
            override fun playlistItems(id:Long):Flow<List<PlaylistItem>> = playlistRows.map { it[id].orEmpty() }
            override fun createPlaylist(name:String) {
                val n=name.trim().takeIf { it.matches(Regex("[a-zA-Z0-9 _-]{1,80}")) }?:return
                val target=File(this@Desktop.playlists,"$n.properties")
                if(!target.exists()) Library(target).replace(emptyList())
                refreshLibraryUi()
            }
            override fun renamePlaylist(id:Long,name:String) {
                val old=playlistFiles().getOrNull(id.toInt())?:return
                val n=name.trim().takeIf { it.matches(Regex("[a-zA-Z0-9 _-]{1,80}")) }?:return
                val target=File(this@Desktop.playlists,"$n.properties")
                if(!target.exists() && old.renameTo(target)) nativeLibraryView.value=LibraryView.ROOT
                refreshLibraryUi()
            }
            override fun deletePlaylist(id:Long) { playlistFiles().getOrNull(id.toInt())?.delete(); refreshLibraryUi() }
            override fun removeFromPlaylist(id:Long,position:Int) {
                playlistFiles().getOrNull(id.toInt())?.let { file ->
                    val store=Library(file); if(position in store.saved.indices) store.replace(store.saved.filterIndexed { i,_ -> i!=position })
                };refreshLibraryUi()
            }
            override fun unlike(track:TrackEntity) { val song=songFromModel(track); library.replace(library.saved.filterNot { it.id==song.id }); refreshLibraryUi() }
        }
    }
    private fun openNativeLibrary() {
        refreshLibraryUi(); nativeLibraryView.value=LibraryView.ROOT;nativePage.value="library"
    }
    private fun cancelActiveDownloads() {
        downloadJobs.values.filter { it.state in listOf("Queued","Downloading") || it.state.startsWith("Waiting") }.forEach { it.cancelled=true;it.state="Cancelled";it.future?.cancel(true) }
    }
    @Composable
    private fun NativeSettings() {
        val revision=nativeSettingsRevision.intValue
        val values=remember(revision) { mapOf(
            "equalizerEnabled" to eqEnabled,"dataSaver" to dataSaver,"autoplay" to autoplay,"downloadsEnabled" to downloadsEnabled,
            "prepareNext" to prepareNext,"normalise" to normalise,"skipFailed" to skipFailed,"fadeSongs" to (fadeSeconds>0),
            "wifiOnly" to unmeteredOnly,"offlineOnly" to offline,"highResolutionMobileArtwork" to highResolutionArt) }
        val downloads=collectionDownloads.value.saved.size
        com.groovio.app.ui.settings.SharedSettingsScreen(
            "Windows",null,{checkUpdates()},{showHome()},values,
            remember(revision){List(5){preferences.getInt("eq$it",0).coerceIn(-6,6)}},landscapeMode,null,
            downloads,remember(downloads){downloadLibrary.saved.sumOf { File(it.file).length() }},nativeStatus.value,false,
            change={key,value ->
                when(key) {
                    "equalizerEnabled" -> {eqEnabled=value;preferences.putBoolean("eqEnabled",value);applyEq(List(5){preferences.getInt("eq$it",0)})}
                    "dataSaver" -> {dataSaver=value;preferences.putBoolean("dataSaver",value);music.clearCache()}
                    "autoplay" -> {autoplay=value;preferences.putBoolean("autoplay",value)}
                    "downloadsEnabled" -> {downloadsEnabled=value;preferences.putBoolean("downloadsEnabled",value);if(!value)cancelActiveDownloads()}
                    "prepareNext" -> {prepareNext=value;preferences.putBoolean("prepareNext",value)}
                    "normalise" -> {normalise=value;preferences.putBoolean("normalise",value)}
                    "skipFailed" -> {skipFailed=value;preferences.putBoolean("skipFailed",value)}
                    "fadeSongs" -> {fadeSeconds=if(value)3 else 0;preferences.putInt("fadeSeconds",fadeSeconds)}
                    "wifiOnly" -> {unmeteredOnly=value;preferences.putBoolean("unmeteredOnly",value);cancelActiveDownloads()}
                    "offlineOnly" -> {offline=value;preferences.putBoolean("offline",value);if(value){cancelActiveDownloads();if(current?.file.isNullOrBlank() && downloadLibrary.saved.none {it.id==current?.id && File(it.file).isFile})stop()};music.clearCache()}
                    "highResolutionMobileArtwork" -> {highResolutionArt=value;preferences.putBoolean("highResolutionArt",value);current?.let(::loadArt)}
                }
                updateSharedState();nativeSettingsRevision.intValue++
            },
            onBands={ bands -> bands.forEachIndexed {i,v->preferences.putInt("eq$i",v)};applyEq(bands);nativeSettingsRevision.intValue++ },
            onLandscape={ landscapeMode=it;preferences.put("landscapeMode",it);closeVisual();nativeSettingsRevision.intValue++ },
            onOpenDownloads={show(downloadLibrary.saved);currentDownloadView=true;pageTitle.text="Downloads"},
            onSleep={
                val options=arrayOf("Off","End of this song","15 minutes","30 minutes","1 hour")
                val choice=JOptionPane.showInputDialog(this,"Sleep timer","Groovio",JOptionPane.PLAIN_MESSAGE,null,options,options[0]) as? String
                if(choice!=null){sleepAt=0;sharedSleep.set(when(choice){"End of this song"->0;"15 minutes"->15;"30 minutes"->30;"1 hour"->60;else->null})}
            },
            onDeleteDownloads={removeAllDownloads();nativeSettingsRevision.intValue++},
            onExport={backupMenu();nativeSettingsRevision.intValue++},onRestore={backupMenu();nativeSettingsRevision.intValue++},
            onClearHistory={clearHistory();refreshLibraryUi()},
            onClearAudio=null,onClearImages={File(dataDir,"artwork").listFiles()?.filter {it.isFile}?.forEach {it.delete()};status.text="Image cache cleared"},
            accountAvailable=false,youtubeSignedIn=false,onSignInYouTube={},onSignOut={},showExperimental=false,
            onSource={runCatching {java.awt.Desktop.getDesktop().browse(java.net.URI("https://github.com/billyke2000s/Groovio"))}},
            onDownloadActivity={downloadActivity()},onWindowsAudio={selectOutput()})
    }
    private fun nativeBack() {
        when(nativePage.value) {
            "player" -> nativePage.value=priorPage
            "library" -> if(nativeLibraryView.value!=LibraryView.ROOT) nativeLibraryView.value=LibraryView.ROOT else showHome()
            else -> showHome()
        }
    }
    @Composable
    private fun NativeApp() {
        var create by remember { mutableStateOf(false) }
        val page=nativePage.value
        Column(Modifier.fillMaxSize().background(GroovioColors.Background)) {
            ComposeBox(Modifier.weight(1f).fillMaxWidth()) {
                when(page) {
                    "home" -> { sharedHomeContent(); SideEffect { homeComposed.set(true) } }
                    "search" -> { sharedSearchContent(); SideEffect { searchComposed.set(true) } }
                    "library" -> { LibraryScreen(nativeLibraryModel,nativeLibraryView.value,{nativeLibraryView.value=it},
                        sharedState.value.currentMediaId?.let { "yt:$it" },
                        onPlay={ tracks,i -> playHomeTracks(tracks.map(::songFromModel),i) },onMore={homeTrackMenu(songFromModel(it))},
                        versionName="Windows",onCheckUpdates={checkUpdates()},onOpenDownloads={show(downloadLibrary.saved);currentDownloadView=true;pageTitle.text="Downloads"},
                        onOpenFiles={showLocalHome()},onOpenSpoken={if(nativePage.value=="library") spokenBrowse(it)},onOpenArtist={search.text=it;mode.selectedIndex=4;runSearch()},
                        onSearch={openSharedSearch()},onOpenCollection={c -> if(c.playlistId!=null) openHomePlaylist(c.playlistId) else if(c.tracks.isNotEmpty()) {show(c.tracks.map(::songFromModel));pageTitle.text=c.title} else c.source?.let {openHomeAlbum(OnlineAlbum(it,c.title,null,c.artworkUri,c.kind))}},
                        onLongPressCollection={ c -> if(c.playlistId!=null) {openHomePlaylist(c.playlistId);collectionActions()} else if(c.tracks.isNotEmpty()){show(c.tracks.map(::songFromModel));collectionActions()} }); SideEffect { libraryComposed.set(true) } }
                    "tracks" -> {
                        val tracks=nativeTracks.value.map(::trackModel)
                        val collection=RecentCollection("desktop-collection",nativeTitle.value,"Playlist",tracks.firstOrNull()?.artworkUri,tracks)
                        CollectionDetailScreen(collection,tracks,sharedState.value.currentMediaId?.let { "yt:$it" },
                            onBack={nativeBack()},onPlay={_,i -> playHomeTracks(nativeTracks.value,i)},onMore={track -> homeTrackMenu(songFromModel(track))},
                            onOptions={collectionActions()})
                    }
                    "player" -> NativePlayer()
                    "settings" -> { NativeSettings(); SideEffect { settingsComposed.set(true) } }
                }
            }
            if(page!="player" && page!="search" && page!="settings") {
                GroovioBottomBar(sharedState.value,sharedPosition.longValue,if(page=="library") Tab.LIBRARY else Tab.HOME,
                    { tab -> when(tab) {Tab.HOME->showHome();Tab.SEARCH->openSharedSearch();Tab.LIBRARY->openNativeLibrary();Tab.CREATE->create=true} },
                    {showFullPlayer()},{play.doClick()},{move(1)},{move(-1)})
                SideEffect { miniComposed.set(true) }
            }
        }
        if(create) PlaylistNameDialog("New playlist",confirmLabel="Create",onConfirm={nativeLibraryModel.createPlaylist(it);openNativeLibrary()},onDismiss={create=false})
    }
    private fun showLegacyLandscapePlayer() {
        fullPlayer?.let { if (it.isDisplayable) { it.isVisible = true; it.toFront(); return } }
        val dialog = JDialog(this, "Groovio — Now playing", false)
        fullPlayer = dialog
        val cover = JLabel("No artwork", SwingConstants.CENTER).apply { foreground = textColor; font = Font("SansSerif", Font.BOLD, 24); background = bg; isOpaque = true }
        fullArt = cover
        val canvas = Canvas().apply { background = Color.BLACK }
        visualCanvas = canvas
        val cards = JPanel(CardLayout()).apply { add(cover,"art"); add(canvas,"video") }
        visualCards = cards
        val track = JLabel("", SwingConstants.CENTER).apply { font = Font("SansSerif",Font.BOLD,24) }
        val detail = JLabel("", SwingConstants.CENTER)
        val timeline = JSlider(0,1000)
        val elapsed = JLabel("0:00",SwingConstants.CENTER)
        val toggle = JButton("Play")
        var adjustingFull = false
        timeline.addChangeListener { if (!adjustingFull && !timeline.valueIsAdjusting && player.status().isSeekable) player.controls().setPosition(timeline.value / 1000f) }
        toggle.addActionListener { play.doClick() }
        dialog.add(cards,BorderLayout.CENTER)
        dialog.add(JPanel(GridLayout(0,1)).apply {
            border = EmptyBorder(10,20,20,20)
            add(track); add(detail); add(timeline); add(elapsed)
            add(JPanel(FlowLayout(FlowLayout.CENTER)).apply {
                add(button("Previous") { move(-1) }); add(toggle); add(button("Next") { move(1) })
                add(button("Save") { current?.let(::toggleSave) }); add(button("Lyrics") { lyrics() })
                add(button("Add to playlist") { current?.let { choosePlaylist(it) } }); add(button("Output") { selectOutput() })
                add(button("Queue") { showQueue(); dialog.dispose() })
            })
        },BorderLayout.SOUTH)
        cover.addComponentListener(object : ComponentAdapter() { override fun componentResized(e: ComponentEvent) { refreshFullArt() } })
        cover.addMouseListener(object : MouseAdapter() {
            var x = 0
            override fun mousePressed(e: MouseEvent) { x = e.x }
            override fun mouseReleased(e: MouseEvent) { val diff = e.x-x; if (abs(diff)>70) move(if (diff<0) 1 else -1) }
        })
        dialog.defaultCloseOperation = JDialog.DISPOSE_ON_CLOSE
        dialog.addWindowListener(object : WindowAdapter() { override fun windowClosed(e: WindowEvent) { fullTimer?.stop(); closeVisual(); fullPlayer = null; fullArt = null; visualCards = null; visualCanvas = null } })
        fullTimer = Timer(500) {
            track.text = current?.title ?: "Nothing playing"; detail.text = info.text
            toggle.text = if (player.status().isPlaying) "Pause" else "Play"
            val length = player.status().length(); val position = player.status().time()
            elapsed.text = time(position) + " / " + time(length)
            if (!timeline.valueIsAdjusting) { adjustingFull = true; timeline.value = if (length > 0) (1000.0*position/length).toInt().coerceIn(0,1000) else 0; adjustingFull = false }
            updateVisual()
        }.apply { start() }
        dialog.setSize(820,700); dialog.setLocationRelativeTo(this); dialog.isVisible = true; refreshFullArt()
    }
    private fun updateRepeat() {
        repeat.text = when (repeatMode) { 1 -> "Repeat one"; 2 -> "Repeat all"; else -> "Repeat off" }
    }
    private fun rebuildShuffle() {
        if (!shuffle.isSelected) return
        if (shuffleQueue == queue && shuffleOrder.size == queue.size && shuffleOrder.toSet() == queue.indices.toSet()) return
        shuffleOrder = QueueTraversal.shuffle(queue.size, index)
        shuffleQueue = queue.toList()
    }
    private fun time(ms: Long): String { val seconds = ms.coerceAtLeast(0) / 1000; return "%d:%02d".format(seconds / 60, seconds % 60) }
    private fun updateProgress() {
        if (closing) return
        updateSharedState()
        mediaSession?.update(current?.title.orEmpty(), current?.artist.orEmpty(), if (player.status().isPlaying) "playing" else if (current == null) "closed" else "paused", player.status().time(), player.status().length())
        if (System.currentTimeMillis() - networkCheckedAt > 30000) refreshNetwork()
        if (sharedSleep.remainingMs() == 0L) { sharedSleep.clear(); stop(); status.text = "Sleep timer finished." }
        if (sleepAt > 0 && System.currentTimeMillis() >= sleepAt) { sleepAt = 0; stop(); status.text = "Sleep timer finished." }
        if (resolving) return
        val length = player.status().length()
        if (pendingSeek >= 0 && player.status().isPlaying && player.status().isSeekable) {
            if (pendingSeek > 0) player.controls().setTime(if (length > 0) pendingSeek.coerceAtMost((length - 1000).coerceAtLeast(0)) else pendingSeek)
            pendingSeek = -1
        }
        val elapsed = player.status().time()
        if (player.status().isPlaying) {
            val remaining = length - elapsed
            if (!playbackStarted && elapsed >= 0) {
                playbackStarted = true; consecutiveFailures = 0
                current?.let { song -> runCatching { if (song.spoken) spokenProgress.add(song) else history.recordPlay(song) } }
                player.controls().setRate(if (current?.spoken == true) spokenSpeed else 1f)
                chosenOutput?.let { player.audio().setOutputDevice(null, it) }
                trayIcon?.toolTip = "Groovio — " + (current?.title ?: "Playing")
            }
            val outGain = if (fadeSeconds > 0 && length > 0 && remaining in 0..(fadeSeconds * 1000L)) remaining.toDouble() / (fadeSeconds * 1000L) else 1.0
            val inGain = if (fadeIn && fadeSeconds > 0 && elapsed >= 0) (elapsed.toDouble() / (fadeSeconds * 1000L)).coerceIn(0.0, 1.0) else 1.0
            val gain = minOf(outGain, inGain)
            if (prepareNext && !dataSaver && !offline && length > 0 && remaining in 0..30000L && repeatMode != 1) {
                rebuildShuffle()
                val next = QueueTraversal.next(if (shuffle.isSelected) shuffleOrder else queue.indices.toList(), index, 1, repeatMode == 2)?.let { queue.getOrNull(it) }
                if (next != null && next.file.isBlank() && next.id != prefetchId) {
                    prefetchId = next.id
                    io.submit { runCatching { music.resolve(next.id, next.spoken) } }
                }
            }
            val target = (volume.value * gain).roundToInt().coerceIn(0, 100)
            if (player.audio().volume() != target) player.audio().setVolume(target)
        }
        if (System.currentTimeMillis() - lastProgressSave >= 15000) {
            lastProgressSave = System.currentTimeMillis(); persistPlayback()
        }
        clock.text = time(elapsed) + " / " + time(length)
        if (!seek.valueIsAdjusting) {
            adjusting = true; seek.value = if (length > 0) (1000.0 * elapsed / length).toInt().coerceIn(0, 1000) else 0; adjusting = false
        }
        play.text = if (player.status().isPlaying) "Pause" else "Play"
        seek.isEnabled = player.status().isSeekable
    }
}

private fun smokeTest() {
    val factory = MediaPlayerFactory("--no-video", "--aout=dummy")
    val player = factory.mediaPlayers().newMediaPlayer()
    val temp = Files.createTempFile("groovio-smoke", ".wav").toFile()
    try {
        val rate = 16000
        val bytes = ByteArray(rate * 2 * 3)
        val format = AudioFormat(rate.toFloat(), 16, 1, true, false)
        AudioInputStream(bytes.inputStream(), format, (bytes.size / 2).toLong()).use {
            AudioSystem.write(it, AudioFileFormat.Type.WAVE, temp)
        }
        check(player.media().play(temp.absolutePath)) { "VLC rejected test audio" }
        val deadline = System.nanoTime() + 12_000_000_000L
        while (player.status().time() < 200 && System.nanoTime() < deadline) Thread.sleep(50)
        check(player.status().time() >= 200) { "VLC did not advance through test audio" }
        println("Local audio playback smoke test passed.")
    } finally { player.release(); factory.release(); temp.delete() }
}

fun main(args: Array<String>) {
    if ("--write-windows-icon" in args) { WindowsBrand.writeIco(File(args.last())); return }
    StartupLog.init()
    if (args.firstOrNull() == "--apply-update") {
        try { WindowsUpdateInstaller.apply(args.drop(1)) }
        catch(e:Throwable) { StartupLog.error(e); kotlin.system.exitProcess(1) }
        return
    }
    val testing = "--smoke-test" in args || "--ui-smoke-test" in args
    val postUpdate = "--post-update" in args
    try {
        if(!testing && !postUpdate && "--no-redirect" !in args && "--safe-mode" !in args && WindowsUpdateInstaller.redirect()) return
        // Start with the conservative renderer on Windows; no dependency on GPU driver setup.
        if(System.getProperty("os.name").startsWith("Windows",true) && System.getProperty("skiko.renderApi")==null) {
            System.setProperty("skiko.renderApi","SOFTWARE")
        }
        setupVlc()
        if ("--smoke-test" in args) { smokeTest(); return }
        val locale = Locale.getDefault()
        NewPipe.init(NewPipeDownloader(), Localization.fromLocale(locale), ContentCountry(locale.country.ifBlank { "GB" }))
        if ("--ui-smoke-test" in args) {
            val holder = java.util.concurrent.atomic.AtomicReference<Desktop>()
            SwingUtilities.invokeAndWait {
                uiDefaults()
                holder.set(Desktop(MediaPlayerFactory("--no-video","--aout=dummy"),true).also { it.verifyStartup() })
            }
            val app = holder.get()
            try {
                val deadline = System.nanoTime()+15_000_000_000L
                while(!app.uiReady() && System.nanoTime()<deadline) Thread.sleep(100)
                check(app.uiReady()) { "Compose Home or mini-player did not initialise" }
                SwingUtilities.invokeAndWait { app.verifySearch() }
                val searchDeadline=System.nanoTime()+10_000_000_000L
                while(!app.searchReady() && System.nanoTime()<searchDeadline) Thread.sleep(100)
                check(app.searchReady()) { "Compose search did not initialise" }
                SwingUtilities.invokeAndWait { app.verifyLibrary() }
                val libDeadline=System.nanoTime()+5_000_000_000L
                while(!app.libraryReady() && System.nanoTime()<libDeadline) Thread.sleep(100)
                check(app.libraryReady()) { "Original Compose library did not initialise" }
                SwingUtilities.invokeAndWait { app.verifySettings() }
                val settingsDeadline=System.nanoTime()+5_000_000_000L
                while(!app.settingsReady() && System.nanoTime()<settingsDeadline) Thread.sleep(100)
                check(app.settingsReady()) { "Original Compose settings did not initialise" }
                check(StartupLog.failure.get()==null) { "Uncaught UI error: "+StartupLog.failure.get() }
                println("Packaged Compose Home, mini-player, search, library and settings startup test passed.")
            } finally { SwingUtilities.invokeAndWait { app.finishStartupTest() } }
            kotlin.system.exitProcess(0)
        }
        val safe = "--safe-mode" in args
        StartupLog.beginStartup()
        StartupLog.note("Starting Groovio, compatibility mode=$safe")
        SwingUtilities.invokeLater {
            try {
                uiDefaults()
                val factory = MediaPlayerFactory("--no-video-title-show")
                val app = try { Desktop(factory,safeMode=safe) } catch(e:Throwable) { factory.release(); throw e }
                app.isVisible = true
                val started=System.currentTimeMillis()
                Timer(250) {
                    val timer=it.source as Timer
                    if (app.uiReady() && System.currentTimeMillis()-started>=1500 && StartupLog.failure.get()==null) {
                        timer.stop(); StartupLog.ready()
                        if(postUpdate) WindowsUpdateInstaller.signalReady()
                    } else if(System.currentTimeMillis()-started>15000 || StartupLog.failure.get()!=null) {
                        timer.stop()
                        StartupLog.note("Compose startup failed to become ready")
                        if(!safe) {
                            JOptionPane.showMessageDialog(null,"Groovio could not initialise its interface. Launch with --safe-mode for compatibility mode. Logs: "+StartupLog.file.absolutePath,"Groovio",JOptionPane.ERROR_MESSAGE)
                            kotlin.system.exitProcess(1)
                        }
                    }
                }.start()
            } catch(e:Throwable) {
                StartupLog.error(e)
                JOptionPane.showMessageDialog(null,"Groovio startup failed: "+(e.message?:e.javaClass.simpleName)+"\nLog: "+StartupLog.file.absolutePath,"Groovio startup error",JOptionPane.ERROR_MESSAGE)
                kotlin.system.exitProcess(1)
            }
        }
    } catch(e:Throwable) {
        StartupLog.error(e)
        if(!testing) runCatching { JOptionPane.showMessageDialog(null,"Groovio could not start. Log: "+StartupLog.file.absolutePath,"Groovio startup error",JOptionPane.ERROR_MESSAGE) }
        kotlin.system.exitProcess(1)
    }
}
