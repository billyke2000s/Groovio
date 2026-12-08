package com.groovio.desktop

import com.groovio.app.online.*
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

internal data class Song(val id: String, val title: String, val artist: String = "", val file: String = "") {
    override fun toString() = if (artist.isBlank()) title else "$title  —  $artist"
    companion object {
        fun online(t: OnlineTrack) = Song(t.id, t.title, t.artist.orEmpty())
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
                saved += Song(id, p.getProperty("$i.title", id), p.getProperty("$i.artist", ""), p.getProperty("$i.file", ""))
            }
        }
    }
    fun toggle(song: Song) {
        val next = saved.toMutableList()
        if (!next.removeAll { it.id == song.id && it.file == song.file }) next += song
        file.parentFile.mkdirs()
        val p = Properties()
        p["count"] = next.size.toString()
        next.forEachIndexed { i, s ->
            p["$i.id"] = s.id; p["$i.title"] = s.title; p["$i.artist"] = s.artist; p["$i.file"] = s.file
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

private class Desktop(private val factory: MediaPlayerFactory) : JFrame("Groovio") {
    private val player = factory.mediaPlayers().newMediaPlayer()
    private val music = YouTubeMusic()
    private val io = Executors.newFixedThreadPool(3) { r -> Thread(r, "groovio-network").apply { isDaemon = true } }
    private val library = Library(File(System.getenv("APPDATA") ?: System.getProperty("user.home"), "Groovio/desktop/library.properties"))
    private val songs = DefaultListModel<Song>()
    private val results = JList(songs)
    private val search = JTextField()
    private val status = JLabel("Search for music or open a local audio file.")
    private val title = JLabel("Nothing playing")
    private val info = JLabel(" ")
    private val play = JButton("Play")
    private val seek = JSlider(0, 1000, 0)
    private val volume = JSlider(0, 100, 80)
    private val clock = JLabel("0:00 / 0:00")
    private val repeat = JCheckBox("Repeat")
    private val shuffle = JCheckBox("Shuffle")
    private var queue = listOf<Song>()
    private var index = -1
    private var generation = 0
    private var searchGeneration = 0
    private var closing = false
    private var resolving = false
    private var current: Song? = null
    private var adjusting = false
    private var seekWasDragging = false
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
        val brand = JLabel("Groovio").apply { foreground = coral; font = Font("SansSerif", Font.BOLD, 32) }
        val nav = JPanel().apply {
            layout = BoxLayout(this, BoxLayout.Y_AXIS)
            border = EmptyBorder(16, 12, 16, 12)
            preferredSize = Dimension(190, 0)
            add(brand); add(Box.createVerticalStrut(24))
            add(button("Search") { search.requestFocusInWindow() }); add(Box.createVerticalStrut(8))
            add(button("Your Library") { showLibrary() }); add(Box.createVerticalStrut(8))
            add(button("Open audio files") { openFiles() }); add(Box.createVerticalGlue())
            add(JLabel("Windows preview"))
        }
        root.add(nav, BorderLayout.WEST)
        val center = JPanel(BorderLayout(8, 12)).apply { border = EmptyBorder(14, 14, 14, 14) }
        val searchRow = JPanel(BorderLayout(8, 0)).apply {
            add(search, BorderLayout.CENTER); add(button("Search music") { runSearch() }, BorderLayout.EAST)
        }
        search.toolTipText = "Song, artist or YouTube video link"
        search.addActionListener { runSearch() }
        center.add(searchRow, BorderLayout.NORTH)
        results.selectionMode = ListSelectionModel.SINGLE_SELECTION
        results.fixedCellHeight = 48
        results.addMouseListener(object : MouseAdapter() {
            override fun mouseClicked(e: MouseEvent) { if (e.clickCount == 2 && results.selectedIndex >= 0) playSelected() }
        })
        results.inputMap.put(KeyStroke.getKeyStroke("ENTER"), "play")
        results.actionMap.put("play", object : AbstractAction() {
            override fun actionPerformed(e: ActionEvent) = playSelected()
        })
        center.add(JScrollPane(results), BorderLayout.CENTER)
        center.add(JPanel(BorderLayout(8, 4)).apply {
            add(status, BorderLayout.NORTH)
            add(JPanel(FlowLayout(FlowLayout.LEFT)).apply {
                add(button("Play selected") { playSelected() })
                add(button("Save / remove selected") { results.selectedValue?.let(::toggleSave) })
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
            add(JPanel(FlowLayout(FlowLayout.CENTER, 12, 4)).apply {
                add(button("Previous") { move(-1) }); add(play); add(button("Next") { move(1) })
                add(button("Stop") { stop() })
                add(button("Save") { current?.let(::toggleSave) })
                add(shuffle); add(repeat); add(JLabel("Volume")); add(volume)
            }, BorderLayout.SOUTH)
        }
        for (check in listOf(shuffle, repeat)) { check.foreground = textColor; check.background = panel }
        root.add(controls, BorderLayout.SOUTH)
        play.addActionListener {
            if (resolving) { stop() }
            else if (player.status().isPlaying) player.controls().pause()
            else if (current != null && player.status().time() >= 0L) player.controls().play()
            else if (current != null) start(current!!) else playSelected()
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
                    if (repeat.isSelected) current?.let(::start) else move(1, true)
                }
            } }
            override fun error(mediaPlayer: MediaPlayer) { SwingUtilities.invokeLater {
                if (!closing && !resolving) { status.text = "Playback failed. Select the song to retry."; play.text = "Play" }
            } }
        })
        addWindowListener(object : WindowAdapter() {
            override fun windowClosing(e: WindowEvent) {
                closing = true; generation++; searchGeneration++; timer.stop(); io.shutdownNow()
                player.release(); factory.release(); dispose()
            }
        })
        timer.start()
    }

    private fun button(label: String, action: () -> Unit) = JButton(label).apply {
        isFocusPainted = false; addActionListener { action() }
    }
    private fun show(items: List<Song>) {
        songs.clear(); items.forEach(songs::addElement)
        if (songs.size() > 0) results.selectedIndex = 0
    }
    private fun showLibrary() { searchGeneration++; show(library.saved.toList()); status.text = "${songs.size()} saved songs" }
    private fun toggleSave(song: Song) {
        runCatching { library.toggle(song) }.onSuccess {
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
            val items = chooser.selectedFiles.filter { it.isFile }.map(Song::local)
            if (items.isNotEmpty()) { show(items); playSelected() }
        }
    }
    private fun runSearch() {
        val q = search.text.trim(); if (q.isEmpty()) return
        val request = ++searchGeneration
        status.text = "Searching…"
        io.submit {
            val answer = runCatching {
                val id = YouTubeLinks.videoId(q)
                if (id != null) listOf(Song.online(music.trackById(id))) else music.searchSongs(q).map(Song::online)
            }
            SwingUtilities.invokeLater {
                if (!closing && request == searchGeneration) answer.onSuccess {
                    show(it); status.text = if (it.isEmpty()) "No songs found." else "${it.size} results"
                }.onFailure { status.text = "Search failed: " + (it.message ?: it.javaClass.simpleName) }
            }
        }
    }
    private fun playSelected() {
        if (results.selectedIndex < 0) return
        queue = (0 until songs.size()).map { songs.getElementAt(it) }; index = results.selectedIndex
        start(queue[index])
    }
    private fun stop() { generation++; resolving = false; player.controls().stop(); play.text = "Play" }
    private fun move(delta: Int, auto: Boolean = false) {
        if (queue.isEmpty()) return
        val next = if (shuffle.isSelected && queue.size > 1) (queue.indices.filter { it != index }).random() else index + delta
        if (next !in queue.indices) {
            if (auto) { stop(); status.text = "Queue finished." }
            return
        }
        index = next; start(queue[index])
    }
    private fun start(song: Song) {
        stop()
        val request = ++generation
        current = song; title.text = song.title; info.text = song.artist
        resolving = true; play.text = "Cancel"; status.text = "Opening audio…"
        io.submit {
            val answer = runCatching {
                if (song.file.isNotBlank()) {
                    val file = File(song.file); check(file.isFile) { "Local file no longer exists" }
                    ResolvedAudio(file.toURI().toString(), null, 0, emptyMap(), System.currentTimeMillis())
                } else {
                    music.invalidate(song.id); music.resolve(song.id)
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
                        }.toTypedArray()
                        val details = listOfNotNull(source.codec?.uppercase(Locale.ROOT), source.bitrate.takeIf { it > 0 }?.let { "${it / 1000} kbps" })
                        info.text = (listOf(song.artist) + details).filter { it.isNotBlank() }.joinToString(" · ")
                        if (player.media().play(source.url, *opts)) {
                            player.audio().setVolume(volume.value); status.text = "Opening: ${song.title}"
                        } else status.text = "Could not open audio."
                    }.onFailure { status.text = "Playback unavailable: " + (it.message ?: it.javaClass.simpleName) }
                }
            }
        }
    }
    private fun time(ms: Long): String { val seconds = ms.coerceAtLeast(0) / 1000; return "%d:%02d".format(seconds / 60, seconds % 60) }
    private fun updateProgress() {
        if (closing || resolving) return
        val length = player.status().length(); val elapsed = player.status().time()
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
        check(player.media().play(temp.toURI().toString())) { "VLC rejected test audio" }
        val deadline = System.nanoTime() + 12_000_000_000L
        while (player.status().time() < 200 && System.nanoTime() < deadline) Thread.sleep(50)
        check(player.status().time() >= 200) { "VLC did not advance through test audio" }
        println("Local audio playback smoke test passed.")
    } finally { player.release(); factory.release(); temp.delete() }
}

fun main(args: Array<String>) {
    setupVlc()
    if ("--smoke-test" in args) { smokeTest(); return }
    val locale = Locale.getDefault()
    NewPipe.init(NewPipeDownloader(), Localization.fromLocale(locale), ContentCountry(locale.country.ifBlank { "GB" }))
    SwingUtilities.invokeLater {
        uiDefaults()
        try {
            val factory = MediaPlayerFactory("--no-video", "--no-video-title-show")
            Desktop(factory).isVisible = true
        } catch (e: Throwable) {
            JOptionPane.showMessageDialog(null, "Could not initialise VLC playback: " + (e.message ?: e.javaClass.simpleName), "Groovio startup error", JOptionPane.ERROR_MESSAGE)
        }
    }
}
