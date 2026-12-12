package com.groovio.app.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import kotlin.math.roundToInt
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.groovio.app.ui.LocalDesktopWorkspace
import com.groovio.app.ui.theme.GroovioColors
import kotlinx.coroutines.launch


@Composable
internal fun SharedSettingsScreen(
    versionName:String, updateMessage:String?, onCheckUpdates:()->Unit,onBack:()->Unit,
    values:Map<String,Boolean>,equalizerBands:List<Int>,landscapeVideoMode:String,effectStatus:String?,
    downloadCount:Int,downloadBytes:Long,note:String?,busy:Boolean,
    change:(String,Boolean)->Unit,onBands:(List<Int>)->Unit,onLandscape:(String)->Unit,
    onOpenDownloads:()->Unit,onSleep:()->Unit,onDeleteDownloads:()->Unit,onExport:()->Unit,onRestore:()->Unit,
    onClearHistory:()->Unit,onClearAudio:(()->Unit)?,onClearImages:()->Unit,
    accountAvailable:Boolean,youtubeSignedIn:Boolean,onSignInYouTube:()->Unit,onSignOut:()->Unit,
    showExperimental:Boolean,onSource:()->Unit,onDownloadActivity:(()->Unit)?=null,onWindowsAudio:(()->Unit)?=null
) {
    val equalizerEnabled=values["equalizerEnabled"]==true
    val dataSaver=values["dataSaver"]==true
    val experimentalUpdates=values["experimentalUpdates"]==true
    val autoplay=values["autoplay"]==true
    val downloadsEnabled=values["downloadsEnabled"]==true
    val prepareNext=values["prepareNext"]==true
    val normalise=values["normalise"]==true
    val skipFailed=values["skipFailed"]==true
    val fadeSongs=values["fadeSongs"]==true
    val wifiOnly=values["wifiOnly"]==true
    val offlineOnly=values["offlineOnly"]==true
    val highResolutionMobileArtwork=values["highResolutionMobileArtwork"]==true
    val desktop = LocalDesktopWorkspace.current != null
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
    Column((if (desktop) Modifier.widthIn(max = 850.dp) else Modifier).fillMaxSize()) {
        Row(Modifier.padding(if (desktop) 18.dp else 8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (!desktop) IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
            Text("Settings", fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }
        LazyColumn(Modifier.fillMaxSize()) {
            item { Section("Audio quality") }
            item {
                Choice("Best available", "Highest quality stream, lossless when offered", !dataSaver) {
                    change("dataSaver",false)
                }
            }
            item {
                Choice("Data saver", if (desktop) "Use a smaller stream on slower or metered connections" else "Smallest stream; uses much less mobile data", dataSaver) {
                    change("dataSaver",true)
                }
            }
            item { Section("Built-in equaliser") }
            item { Toggle("Equaliser", "Customisable five-band sound and presets", equalizerEnabled, { change("equalizerEnabled",it) }) }
            if (equalizerEnabled) {
                item { EqualizerPanel(equalizerBands, onBands) }
            }

            item { Section("Playback") }
            if (onWindowsAudio != null) item { Action("Audio output", "Open Windows sound settings", onWindowsAudio) }
            item {
                Toggle("Autoplay", "When your music ends, keep playing similar songs", autoplay, { change("autoplay",it) })
            }

            item { Toggle("Prepare next song", "Resolve the next stream early; off in Data saver. Gapless depends on the source and device.", prepareNext, { change("prepareNext",it) }) }
            item { Toggle("Volume normalisation", "Gentle loudness reduction; quiet recordings aren't boosted. Requires a supported audio engine.", normalise, { change("normalise",it) }) }
            effectStatus?.let { item { Text(it, modifier = Modifier.padding(20.dp)) } }
            item { Toggle("Fade between songs", "Fades each song out and the next one in over 3 seconds. Not an overlapping crossfade.", fadeSongs, { change("fadeSongs",it) }) }
            item { Toggle("Skip unavailable tracks", "Skip at most three unavailable songs; network errors remain visible", skipFailed, { change("skipFailed",it) }) }

            item { Action("Sleep timer", "Stop playback after a while or at the end of a song") { onSleep() } }

            item { Section("Artwork quality") }
            item { Toggle(
                "High-resolution artwork on metered data",
                "Unmetered connections request sharper covers. Enable to use more data on metered connections.",
                highResolutionMobileArtwork,
                { change("highResolutionMobileArtwork",it) },
            ) }
            item { Section(if (desktop) "Music videos" else "Landscape music videos") }
            item { Choice("Off (default)", if (desktop) "Keep the player on album artwork" else "Rotation shows album artwork, never starts video", landscapeVideoMode == "off") {
                onLandscape("off")
            } }
            item { Choice(if (desktop) "Unmetered connections only" else "Wi-Fi only", if (desktop) "Show the music video action on an unmetered connection" else "Play a matching muted music video in landscape on Wi-Fi or Ethernet", landscapeVideoMode == "wifi") {
                onLandscape("wifi")
            } }
            item { Choice("Always", if (desktop) "Show the music video action on all connections" else "Also allow landscape videos on mobile data; uses more data", landscapeVideoMode == "always") {
                onLandscape("always")
            } }
            item { Section("Downloads & offline") }
            item { Toggle("Enable downloads", "Save songs and playlists for offline listening", downloadsEnabled) {
                change("downloadsEnabled",it)
            } }
            item { Toggle(if (desktop) "Download on unmetered connections only" else "Download on Wi-Fi only", "Wait for an unmetered connection; changing this cancels pending downloads", wifiOnly) {
                change("wifiOnly",it)
            } }
            item { Toggle("Offline mode", "Play saved audio without contacting the online music source", offlineOnly) {
                change("offlineOnly",it)
            } }
            item { Action("Your music", "${downloadCount} downloaded songs · ${downloadBytes / (1024 * 1024)} MB", onOpenDownloads) }
            item { Action("Remove all downloads", "Clears offline cache; copies in Music/Groovio remain yours") { onDeleteDownloads() } }

            item { Section("Your library") }
            item { Action("Back up library", if (busy) "Working…" else "Save playlists, likes and settings to a file") {
                if (!busy) onExport()
            } }
            item { Action("Restore library", "Merge a backup into your library; audio files aren't included") {
                if (!busy) onRestore()
            } }
            item { Section("Storage") }
            item {
                Action("Clear listening history", "Empties Recently played and Home recommendations") {
                    onClearHistory()
                }
            }
            item {
                if(onClearAudio!=null) Action("Clear audio cache", "Recently streamed songs kept so replays use less data. Downloads are separate.",onClearAudio)
            }
            item {
                Action("Clear image cache", "Frees space used by album artwork",onClearImages)
            }
            note?.let { item { Text(it, color = GroovioColors.Accent, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 20.dp)) } }

            item { Section("YouTube account (optional)") }
            item {
                if(!accountAvailable) Text("Sign-in is not available on Windows yet.",modifier=Modifier.padding(horizontal=20.dp,vertical=10.dp),color=GroovioColors.TextMuted)
                else if (youtubeSignedIn) Action("Signed in to YouTube", "Used only when YouTube refuses a song without it. Tap to sign out.", onSignOut)
                else Action("Sign in to YouTube", "Optional account sign-in.", onSignInYouTube)
            }
            item { Section("Updates") }
            if(showExperimental) item { Toggle("Experimental updates", "Opt in to test builds. These may contain unfinished changes.", experimentalUpdates) {
                change("experimentalUpdates",it); onCheckUpdates()
            } }
            if(onDownloadActivity!=null) item { Action("Download activity","View progress, retry and cancel downloads",onDownloadActivity) }

            item { Section("About") }
            item {
                Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    com.groovio.app.ui.home.GroovioHomeMark(Modifier.size(48.dp))
                    Column(Modifier.padding(start = 14.dp)) {
                        Text("Groovio", fontSize = 22.sp, fontWeight = FontWeight.Bold)
                        Text("Free music, your way", color = GroovioColors.TextMuted, fontSize = 13.sp)
                    }
                }
            }
            item { Action("Groovio $versionName", updateMessage ?: "Check for updates", onCheckUpdates) }
            item {
                Action("Source code", "GPL-3.0 · github.com/billyke2000s/Groovio",onSource)
            }
            item {
                Text(
                    "Not affiliated with Spotify or YouTube.",
                    color = GroovioColors.TextMuted, fontSize = 12.sp,
                    modifier = Modifier.padding(20.dp),
                )
            }
        }
    }

    }
}

@Composable
private fun Section(title: String) {
    Text(title, fontSize = 18.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(start = 20.dp, top = 20.dp, bottom = 4.dp))
}

@Composable
private fun Choice(title: String, subtitle: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = 8.dp, end = 20.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = onClick,
            colors = RadioButtonDefaults.colors(selectedColor = GroovioColors.Accent))
        Column {
            Text(title)
            Text(subtitle, color = GroovioColors.TextMuted, fontSize = 13.sp)
        }
    }
}

@Composable
private fun Toggle(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title)
            Text(subtitle, color = GroovioColors.TextMuted, fontSize = 13.sp)
        }
        Switch(checked = checked, onCheckedChange = onChange,
            colors = SwitchDefaults.colors(checkedTrackColor = GroovioColors.Accent))
    }
}

@Composable
private fun Action(title: String, subtitle: String, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 14.dp)) {
        Text(title)
        Text(subtitle, color = GroovioColors.TextMuted, fontSize = 13.sp)
    }
}

/**
 * Five vertical, finger-draggable EQ bands save space while preserving the
 * existing persisted -6..+6 dB levels and headroom-safe audio effect engine.
 */
@Composable
private fun EqualizerPanel(bands: List<Int>, onBandsChange: (List<Int>) -> Unit) {
    var presetsOpen by remember { mutableStateOf(false) }
    val labels = listOf("60", "230", "910", "3.6k", "14k")
    val latestBands by rememberUpdatedState(bands)
    val update by rememberUpdatedState(onBandsChange)

    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)
            .background(GroovioColors.Surface, RoundedCornerShape(16.dp)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Sound profile", fontWeight = FontWeight.SemiBold)
                Text("Five-band equaliser", fontSize = 12.sp, color = GroovioColors.TextMuted)
            }
            Box {
                OutlinedButton(onClick = { presetsOpen = true }) {
                    Text(com.groovio.app.playback.EqualizerPresets.selected(bands) + "  ▾")
                }
                DropdownMenu(expanded = presetsOpen, onDismissRequest = { presetsOpen = false }) {
                    com.groovio.app.playback.EqualizerPresets.all.forEach { preset ->
                        DropdownMenuItem(text = { Text(preset.name) }, onClick = {
                            update(preset.bands)
                            presetsOpen = false
                        })
                    }
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().height(168.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            labels.forEachIndexed { index, frequency ->
                val db = bands.getOrElse(index) { 0 }.coerceIn(-6, 6)
                val animated by animateFloatAsState(
                    targetValue = db.toFloat(),
                    animationSpec = tween(115, easing = FastOutSlowInEasing),
                    label = "EQ $frequency level",
                )
                fun setBand(value: Int) {
                    val next = value.coerceIn(-6, 6)
                    if (next != latestBands.getOrElse(index) { 0 }) {
                        update((0..4).map { i ->
                            if (i == index) next else latestBands.getOrElse(i) { 0 }
                        })
                    }
                }
                Column(
                    Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        "${if (db > 0) "+" else ""}$db",
                        color = GroovioColors.Accent,
                        fontSize = 12.sp,
                    )
                    Box(
                        Modifier.weight(1f).fillMaxWidth()
                            .pointerInput(index) {
                                detectTapGestures { location ->
                                    val y = location.y.coerceIn(0f, size.height.toFloat())
                                    setBand((6 - 12 * y / size.height.coerceAtLeast(1)).roundToInt())
                                }
                            }
                            .pointerInput(index) {
                                detectDragGestures(
                                    onDragStart = { location ->
                                        val y = location.y.coerceIn(0f, size.height.toFloat())
                                        setBand((6 - 12 * y / size.height.coerceAtLeast(1)).roundToInt())
                                    },
                                ) { change, _ ->
                                    val y = change.position.y.coerceIn(0f, size.height.toFloat())
                                    setBand((6 - 12 * y / size.height.coerceAtLeast(1)).roundToInt())
                                    change.consume()
                                }
                            }
                            .semantics {
                                contentDescription = "Equaliser $frequency Hertz"
                                stateDescription = "${db} decibels"
                                progressBarRangeInfo = ProgressBarRangeInfo(db.toFloat(), -6f..6f, 11)
                                setProgress { target ->
                                    setBand(target.roundToInt())
                                    true
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Canvas(Modifier.fillMaxSize()) {
                            val cx = size.width / 2f
                            val margin = 10.dp.toPx()
                            val top = margin
                            val bottom = size.height - margin
                            val middle = (top + bottom) / 2f
                            val thumbY = middle - animated / 6f * (middle - top)
                            drawLine(
                                GroovioColors.TextMuted.copy(alpha = 0.32f),
                                Offset(cx, top), Offset(cx, bottom),
                                strokeWidth = 9.dp.toPx(), cap = StrokeCap.Round,
                            )
                            drawLine(
                                GroovioColors.Accent, Offset(cx, middle), Offset(cx, thumbY),
                                strokeWidth = 9.dp.toPx(), cap = StrokeCap.Round,
                            )
                            drawCircle(GroovioColors.Accent, radius = 7.dp.toPx(),
                                center = Offset(cx, thumbY))
                            drawLine(
                                GroovioColors.TextMuted.copy(alpha = 0.25f),
                                Offset(0f, middle), Offset(size.width, middle),
                                strokeWidth = 1.dp.toPx(),
                            )
                        }
                    }
                    Text("$frequency Hz", color = GroovioColors.TextMuted, fontSize = 11.sp)
                }
            }
        }
        Text(
            "Drag bars up to boost, down to reduce · Automatic headroom limits clipping",
            color = GroovioColors.TextMuted, fontSize = 11.sp,
        )
    }
}
