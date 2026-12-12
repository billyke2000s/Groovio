package com.groovio.windowsfull

import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.vector.ImageVector
import java.awt.event.KeyEvent
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.groovio.app.playback.PlaybackText
import com.groovio.app.playback.PlayerViewModel
import com.groovio.app.playback.RepeatMode
import com.groovio.app.ui.DesktopWorkspace
import com.groovio.app.ui.WorkspaceNavigation
import com.groovio.app.ui.WorkspacePage
import com.groovio.app.ui.WorkspaceTransport
import com.groovio.app.ui.home.GroovioHomeMark
import com.groovio.app.ui.player.GroovioArtwork
import com.groovio.app.ui.theme.GroovioColors as Colors

internal class WindowsWorkspace(
    private val player: PlayerViewModel,
    private val onPageShown: (WorkspacePage?, Boolean) -> Unit = { _, _ -> },
) : DesktopWorkspace {
    override var searchFocusRequest by mutableIntStateOf(0)
        private set

    override fun requestSearchFocus() { searchFocusRequest++ }

    private var keyboardNavigation: WorkspaceNavigation? = null
    private var keyboardTransport: WorkspaceTransport? = null

    fun handleKey(event: KeyEvent): Boolean {
        if (event.id != KeyEvent.KEY_PRESSED) return false
        val nav = keyboardNavigation ?: return false
        if (event.isAltPressed && event.keyCode == KeyEvent.VK_LEFT) {
            val back = nav.back ?: return false
            back()
            return true
        }
        if (!event.isCtrlPressed || event.isAltPressed || event.isMetaPressed) return false
        when (event.keyCode) {
            KeyEvent.VK_K -> nav.open(WorkspacePage.SEARCH)
            KeyEvent.VK_1 -> nav.open(WorkspacePage.HOME)
            KeyEvent.VK_2 -> nav.open(WorkspacePage.LIBRARY)
            KeyEvent.VK_COMMA -> nav.open(WorkspacePage.SETTINGS)
            KeyEvent.VK_O -> nav.open(WorkspacePage.FILES)
            KeyEvent.VK_P -> if (event.isShiftPressed) nav.open(WorkspacePage.PLAYER) else return false
            KeyEvent.VK_Q -> if (event.isShiftPressed) nav.open(WorkspacePage.QUEUE) else return false
            KeyEvent.VK_SPACE -> {
                val transport = keyboardTransport ?: return false
                if (!transport.state.hasItem) return false
                transport.playPause()
            }
            else -> return false
        }
        return true
    }

    @OptIn(ExperimentalComposeUiApi::class)
    override fun pointerActions(onContextMenu: (() -> Unit)?): Modifier {
        val pointer = Modifier.pointerHoverIcon(PointerIcon.Hand)
        return if (onContextMenu == null) pointer else pointer.onPointerEvent(PointerEventType.Press) { event ->
            if (event.buttons.isSecondaryPressed) {
                event.changes.forEach { it.consume() }
                onContextMenu()
            }
        }
    }

    @Composable
    override fun Layout(navigation: WorkspaceNavigation, transport: WorkspaceTransport, content: @Composable () -> Unit) {
        val volume by player.desktopVolume.collectAsStateWithLifecycle()
        SideEffect {
            keyboardNavigation = navigation
            keyboardTransport = transport
        }
        BoxWithConstraints(Modifier.fillMaxSize().background(Colors.Background)) {
            val showLabels = maxWidth >= 940.dp
            val showVolumeSlider = maxWidth >= 830.dp
            LaunchedEffect(navigation.page, showLabels) { onPageShown(navigation.page, showLabels) }
            Column(Modifier.fillMaxSize()) {
                WindowToolbar(navigation)
                HorizontalDivider(color = Colors.SurfaceHigh)
                Row(Modifier.weight(1f).fillMaxWidth()) {
                    NavigationPane(navigation, showLabels)
                    VerticalDivider(color = Colors.SurfaceHigh)
                    Box(Modifier.weight(1f).fillMaxHeight().clipToBounds()) { content() }
                }
                HorizontalDivider(color = Colors.SurfaceHigh)
                TransportBar(navigation, transport, volume, player::changeDesktopVolume, player::saveDesktopVolume, showVolumeSlider)
            }
        }
    }
}

@Composable
private fun WindowToolbar(navigation: WorkspaceNavigation) {
    Row(
        Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        WorkspaceIcon(Icons.AutoMirrored.Filled.ArrowBack, "Back (Alt+Left)", navigation.back ?: {}, navigation.back != null)
        GroovioHomeMark(Modifier.size(27.dp))
        Text("Groovio", fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.weight(1f))
        OutlinedButton(onClick = { navigation.open(WorkspacePage.SEARCH) }, shape = RoundedCornerShape(8.dp)) {
            Icon(Icons.Default.Search, null, Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Search")
            Spacer(Modifier.width(18.dp))
            Text("Ctrl+K", color = Colors.TextMuted, style = MaterialTheme.typography.labelSmall)
        }
        WorkspaceIcon(Icons.Default.Settings, "Settings (Ctrl+,)", { navigation.open(WorkspacePage.SETTINGS) },
            selected = navigation.page == WorkspacePage.SETTINGS)
    }
}

@Composable
private fun NavigationPane(navigation: WorkspaceNavigation, showLabels: Boolean) {
    val listState = rememberLazyListState()
    Box(Modifier.width(if (showLabels) 204.dp else 56.dp).fillMaxHeight().background(Colors.Surface)) {
        LazyColumn(state = listState, contentPadding = PaddingValues(6.dp), modifier = Modifier.fillMaxSize()) {
            item {
                NavigationItem("Home", Icons.Default.Home, showLabels, navigation.page == WorkspacePage.HOME) {
                    navigation.open(WorkspacePage.HOME)
                }
            }
            item {
                NavigationItem("Library", Icons.Default.LibraryMusic, showLabels,
                    navigation.page == WorkspacePage.LIBRARY && navigation.selectedPlaylist == null) {
                    navigation.open(WorkspacePage.LIBRARY)
                }
            }
            item {
                NavigationItem("Local music", Icons.Default.FolderOpen, showLabels, navigation.page == WorkspacePage.FILES) {
                    navigation.open(WorkspacePage.FILES)
                }
            }
            item {
                HorizontalDivider(Modifier.padding(vertical = 9.dp), color = Colors.SurfaceHigh)
                NavigationItem("Create playlist", Icons.Default.Add, showLabels, false, navigation.createPlaylist)
            }
            if (showLabels) {
                items(navigation.playlists, key = { it.id }) { playlist ->
                    NavigationItem(playlist.name, Icons.AutoMirrored.Filled.QueueMusic, true,
                        navigation.selectedPlaylist == playlist.id) { navigation.openPlaylist(playlist.id) }
                }
            }
        }
        if (showLabels) {
            VerticalScrollbar(rememberScrollbarAdapter(listState), Modifier.align(Alignment.CenterEnd).fillMaxHeight())
        }
    }
}

@Composable
private fun NavigationItem(label: String, icon: ImageVector, showLabel: Boolean, selected: Boolean, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp).height(40.dp).clip(RoundedCornerShape(7.dp))
        .background(if (selected || focused) Colors.SurfaceHigh else Colors.Surface)
        .onFocusChanged { focused = it.isFocused }.pointerHoverIcon(PointerIcon.Hand)
        .clickable(onClick = onClick)
    val item: @Composable () -> Unit = {
        Row(modifier, verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = if (showLabel) Arrangement.Start else Arrangement.Center) {
            Icon(icon, if (showLabel) null else label, Modifier.padding(horizontal = if (showLabel) 10.dp else 0.dp).size(19.dp),
                tint = if (selected) Colors.Accent else Colors.TextMuted)
            if (showLabel) Text(label, color = if (selected) Colors.Text else Colors.TextMuted,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
    if (showLabel) item() else WindowsTooltip(label, item)
}

@Composable
private fun TransportBar(
    nav: WorkspaceNavigation,
    transport: WorkspaceTransport,
    volume: Float,
    onVolume: (Float) -> Unit,
    saveVolume: () -> Unit,
    showVolumeSlider: Boolean,
) {
    val state = transport.state
    var dragged by remember(state.currentMediaId) { mutableStateOf<Float?>(null) }
    var lastVolume by remember { mutableFloatStateOf(if (volume > 0f) volume else 1f) }
    val duration = state.durationMs?.coerceAtLeast(0) ?: 0
    val ratio = dragged ?: if (duration > 0) (transport.positionMs.toFloat() / duration).coerceIn(0f, 1f) else 0f

    Column(Modifier.fillMaxWidth().background(Colors.Surface).padding(horizontal = 12.dp, vertical = 6.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).clip(RoundedCornerShape(6.dp)).pointerHoverIcon(PointerIcon.Hand)
                .clickable(enabled = state.hasItem, onClickLabel = "Open now playing (Ctrl+Shift+P)") { nav.open(WorkspacePage.PLAYER) },
                verticalAlignment = Alignment.CenterVertically) {
                if (state.hasItem) {
                    GroovioArtwork(model = state.artworkUri, contentDescription = null, modifier = Modifier.size(40.dp).clip(RoundedCornerShape(5.dp)),
                        contentScale = ContentScale.Crop)
                    Spacer(Modifier.width(9.dp))
                }
                Column(Modifier.padding(end = 4.dp)) {
                    Text(if (state.hasItem) state.title else "Nothing playing", maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.labelLarge)
                    state.artist?.let { Text(it, color = Colors.TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodySmall) }
                }
            }
            WorkspaceIcon(Icons.Default.Shuffle, "Shuffle", transport.shuffle, state.hasItem, state.shuffle)
            WorkspaceIcon(Icons.Default.SkipPrevious, "Previous track", transport.previous, state.hasItem)
            FilledIconButton(transport.playPause, enabled = state.hasItem, modifier = Modifier.size(38.dp)) {
                if (state.isBuffering) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = Colors.OnAccent)
                else Icon(if (state.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                    if (state.isPlaying) "Pause (Ctrl+Space)" else "Play (Ctrl+Space)")
            }
            WorkspaceIcon(Icons.Default.SkipNext, "Next track", transport.next, state.hasNext)
            WorkspaceIcon(if (state.repeatMode == RepeatMode.ONE) Icons.Default.RepeatOne else Icons.Default.Repeat,
                when (state.repeatMode) {
                    RepeatMode.ONE -> "Repeat one"
                    RepeatMode.ALL -> "Repeat all"
                    else -> "Repeat off"
                }, transport.repeat, state.hasItem, state.repeatMode != RepeatMode.OFF)
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                WorkspaceIcon(Icons.AutoMirrored.Filled.QueueMusic, "Queue (Ctrl+Shift+Q)", { nav.open(WorkspacePage.QUEUE) },
                    state.hasItem, nav.page == WorkspacePage.QUEUE)
                WorkspaceIcon(if (volume > 0f) Icons.Default.VolumeUp else Icons.Default.VolumeOff,
                    if (volume > 0f) "Mute" else "Unmute", {
                        if (volume > 0f) {
                            lastVolume = volume
                            onVolume(0f)
                        } else onVolume(lastVolume)
                        saveVolume()
                    })
                if (showVolumeSlider) TransportSlider(
                    value = volume, label = "Volume", onChange = onVolume, onCommit = saveVolume,
                    modifier = Modifier.width(78.dp),
                )
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 5.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(PlaybackText.time((duration * ratio).toLong()), style = MaterialTheme.typography.labelSmall, color = Colors.TextMuted)
            TransportSlider(
                value = ratio, label = "Playback position", enabled = duration > 0,
                onChange = { dragged = it },
                onCommit = {
                    dragged?.let { transport.seek((it * duration).toLong()) }
                    dragged = null
                },
                modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
            )
            Text(PlaybackText.time(duration), style = MaterialTheme.typography.labelSmall, color = Colors.TextMuted)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TransportSlider(
    value: Float,
    label: String,
    onChange: (Float) -> Unit,
    onCommit: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Slider(
        value = value, onValueChange = onChange, onValueChangeFinished = onCommit, enabled = enabled,
        modifier = modifier.height(32.dp).semantics { contentDescription = label },
        thumb = {
            Box(Modifier.size(11.dp).background(if (enabled) Colors.Text else Colors.SurfaceHigh, CircleShape))
        },
        track = {
            Box(Modifier.fillMaxWidth().height(4.dp).background(Colors.SurfaceHigh, CircleShape)) {
                if (value > 0f) Box(Modifier.fillMaxWidth(value).fillMaxHeight().background(Colors.Accent, CircleShape))
            }
        },
    )
}

@Composable
private fun WorkspaceIcon(icon: ImageVector, label: String, action: () -> Unit, enabled: Boolean = true, selected: Boolean = false) {
    WindowsTooltip(label) {
        IconButton(onClick = action, enabled = enabled,
            modifier = Modifier.size(37.dp).pointerHoverIcon(if (enabled) PointerIcon.Hand else PointerIcon.Default)) {
            Icon(icon, label, modifier = Modifier.size(19.dp),
                tint = when { !enabled -> Colors.TextMuted.copy(alpha = .42f); selected -> Colors.Accent; else -> Colors.Text })
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WindowsTooltip(label: String, content: @Composable () -> Unit) {
    TooltipBox(
        positionProvider = TooltipDefaults.rememberPlainTooltipPositionProvider(),
        tooltip = { PlainTooltip { Text(label) } },
        state = rememberTooltipState(),
        content = content,
    )
}
