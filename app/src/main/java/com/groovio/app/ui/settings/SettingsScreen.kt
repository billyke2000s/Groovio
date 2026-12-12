package com.groovio.app.ui.settings

import android.content.Intent
import android.media.audiofx.AudioEffect
import android.net.Uri
import androidx.activity.compose.BackHandler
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.annotation.ExperimentalCoilApi
import coil.imageLoader
import com.groovio.app.GroovioApplication
import com.groovio.app.ui.LocalDesktopWorkspace
import com.groovio.app.ui.theme.GroovioColors
import kotlinx.coroutines.launch

/** Spotify-style settings. Every row does something real. */
@OptIn(ExperimentalCoilApi::class)
@Composable
fun SettingsScreen(
    versionName: String,
    updateMessage: String?,
    onCheckUpdates: () -> Unit,
    onBack: () -> Unit,
    onOpenDownloads: () -> Unit = {},
    onSleepTimer: (Int?) -> Unit = {},
    onSignInYouTube: () -> Unit = {},
) {
    BackHandler(onBack = onBack)
    val desktop = LocalDesktopWorkspace.current != null
    val context = LocalContext.current
    val app = context.applicationContext as GroovioApplication
    val settings = app.settings
    val equalizerEnabled by settings.equalizerEnabled.collectAsStateWithLifecycle()
    val equalizerBands by settings.equalizerBands.collectAsStateWithLifecycle()
    val effectStatus by app.effectStatus.collectAsStateWithLifecycle()
    val dataSaver by settings.dataSaver.collectAsStateWithLifecycle()
    val experimentalUpdates by settings.experimentalUpdates.collectAsStateWithLifecycle()
    val autoplay by settings.autoplay.collectAsStateWithLifecycle()
    val downloadsEnabled by settings.downloadsEnabled.collectAsStateWithLifecycle()
    val prepareNext by settings.prepareNext.collectAsStateWithLifecycle()
    val normalise by settings.normalise.collectAsStateWithLifecycle()
    val skipFailed by settings.skipFailed.collectAsStateWithLifecycle()
    val fadeSongs by settings.fadeSongs.collectAsStateWithLifecycle()
    val wifiOnly by settings.wifiOnly.collectAsStateWithLifecycle()
    val offlineOnly by settings.offlineOnly.collectAsStateWithLifecycle()
    val landscapeVideoMode by settings.landscapeVideoMode.collectAsStateWithLifecycle()
    val highResolutionMobileArtwork by settings.highResolutionMobileArtwork.collectAsStateWithLifecycle()
    val downloads by app.downloads.tracks.collectAsStateWithLifecycle()
    val youtubeSignedIn by app.youtubeAccount.signedIn.collectAsStateWithLifecycle()
    var confirmSignOut by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var confirmClearHistory by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    var confirmDeleteDownloads by remember { mutableStateOf(false) }
    var showSleep by remember { mutableStateOf(false) }
    var pendingBackup by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val export = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) scope.launch {
            busy = true
            try {
                val text = org.json.JSONObject(app.library.exportBackup()).put("settings", settings.export()).put("spoken", app.spoken.export()).put("spokenCollections", app.spoken.exportCollections()).put("collectionHistory", app.collectionHistory.export()).toString(2)
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { it.write(text) }
                        ?: error("Couldn't open backup")
                }
                note = "Backup saved"
            } catch (_: Exception) { note = "Couldn't save backup. Try another location." }
            finally { busy = false }
        }
    }
    val restore = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) scope.launch {
            busy = true
            try {
                val text = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        val buffer = java.io.ByteArrayOutputStream()
                        val chunk = ByteArray(8192)
                        while (true) {
                            val n = input.read(chunk)
                            if (n < 0) break
                            require(buffer.size() + n <= 8 * 1024 * 1024) { "Backup too large" }
                            buffer.write(chunk, 0, n)
                        }
                        val bytes = buffer.toByteArray()
                        require(bytes.size <= 8 * 1024 * 1024) { "Backup too large" }
                        bytes.toString(Charsets.UTF_8)
                    } ?: error("Couldn't open backup")
                }
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { com.groovio.app.data.LibraryBackup.parse(text) }
                pendingBackup = text
            } catch (_: Exception) { note = "Couldn't read this Groovio backup." }
            finally { busy = false }
        }
    }


    SharedSettingsScreen(versionName,updateMessage,onCheckUpdates,onBack,
        values=mapOf("equalizerEnabled" to equalizerEnabled,"dataSaver" to dataSaver,"experimentalUpdates" to experimentalUpdates,
            "autoplay" to autoplay,"downloadsEnabled" to downloadsEnabled,"prepareNext" to prepareNext,"normalise" to normalise,
            "skipFailed" to skipFailed,"fadeSongs" to fadeSongs,"wifiOnly" to wifiOnly,"offlineOnly" to offlineOnly,
            "highResolutionMobileArtwork" to highResolutionMobileArtwork),
        equalizerBands=equalizerBands,landscapeVideoMode=landscapeVideoMode,effectStatus=effectStatus,
        downloadCount=downloads.size,downloadBytes=app.downloads.bytes().toLong(),note=note,busy=busy,
        change={ key,value -> when(key) {
            "equalizerEnabled" -> settings.setEqualizerEnabled(value)
            "dataSaver" -> {settings.setDataSaver(value);app.youtube.clearCache()}
            "experimentalUpdates" -> settings.setExperimentalUpdates(value)
            "autoplay" -> settings.setAutoplay(value)
            "downloadsEnabled" -> { settings.setDownloadsEnabled(value);if(!value)app.downloads.cancelAll() }
            "prepareNext" -> settings.setPrepareNext(value)
            "normalise" -> settings.setNormalise(value)
            "skipFailed" -> settings.setSkipFailed(value)
            "fadeSongs" -> settings.setFadeSongs(value)
            "wifiOnly" -> {settings.setWifiOnly(value);app.downloads.cancelAll()}
            "offlineOnly" -> {settings.setOfflineOnly(value);if(value)app.downloads.cancelAll()}
            "highResolutionMobileArtwork" -> settings.setHighResolutionMobileArtwork(value)
            else -> Unit
        } },onBands=settings::setEqualizerBands,onLandscape=settings::setLandscapeVideoMode,
        onOpenDownloads=onOpenDownloads,onSleep={showSleep=true},onDeleteDownloads={confirmDeleteDownloads=true},
        onExport={export.launch("groovio-backup.json")},
        onRestore={restore.launch(arrayOf("application/json","text/plain","application/octet-stream"))},
        onClearHistory={confirmClearHistory=true},
        onClearAudio={ scope.launch { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.groovio.app.playback.AudioCache.clear(context) };note="Audio cache cleared" } },
        onClearImages={context.imageLoader.memoryCache?.clear();context.imageLoader.diskCache?.clear();note="Image cache cleared"},
        accountAvailable=!desktop,youtubeSignedIn=youtubeSignedIn,onSignInYouTube=onSignInYouTube,onSignOut={confirmSignOut=true},
        showExperimental=!desktop,onWindowsAudio=if (desktop) ({ com.groovio.app.ui.player.openOutputSwitcher(context) }) else null,
        onSource={context.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse("https://github.com/billyke2000s/Groovio")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))})

    if (showSleep) AlertDialog(onDismissRequest = { showSleep = false }, title = { Text("Sleep timer") },
        text = { Column {
            listOf(null to "Off", 0 to "End of this song", 15 to "15 minutes", 30 to "30 minutes", 60 to "1 hour").forEach { (minutes, label) ->
                TextButton(onClick = { onSleepTimer(minutes); showSleep = false; note = "Sleep timer: $label" }) { Text(label) }
            }
        } }, confirmButton = {})
    if (confirmSignOut) AlertDialog(onDismissRequest = { confirmSignOut = false },
        title = { Text("Sign out of YouTube?") },
        text = { Text("The saved sign-in cookies are deleted from this phone. Songs play signed out again.") },
        confirmButton = { TextButton(onClick = {
            confirmSignOut = false
            app.youtubeAccount.signOut(); clearWebSession(); app.youtube.clearCache()
            note = "Signed out of YouTube"
        }) { Text("Sign out") } },
        dismissButton = { TextButton(onClick = { confirmSignOut = false }) { Text("Cancel") } })
    if (confirmDeleteDownloads) AlertDialog(onDismissRequest = { confirmDeleteDownloads = false },
        title = { Text("Remove all downloaded songs?") }, text = { Text("You can download them again when connected.") },
        confirmButton = { TextButton(onClick = {
            confirmDeleteDownloads = false; app.downloads.cancelAll()
            scope.launch { runCatching { app.downloads.clear() }.onSuccess { note = "Downloads removed" }.onFailure { note = "Couldn't remove every download" } }
        }) { Text("Remove") } }, dismissButton = { TextButton(onClick = { confirmDeleteDownloads = false }) { Text("Cancel") } })
    pendingBackup?.let { text ->
        AlertDialog(onDismissRequest = { pendingBackup = null }, title = { Text("Restore this backup?") },
            text = { Text("Likes and playlists are added to your library. Settings are restored. Existing playlists stay; restoring twice creates copies. Local files may need to be picked again on another device.") },
            confirmButton = { TextButton(onClick = {
                pendingBackup = null
                scope.launch {
                    busy = true
                    try {
                        app.library.restoreBackup(text)
                        org.json.JSONObject(text).optJSONObject("settings")?.let(settings::restore)
                        org.json.JSONObject(text).optJSONArray("spoken")?.let(app.spoken::restore)
                        org.json.JSONObject(text).optJSONArray("spokenCollections")?.let(app.spoken::restoreCollections)
                        org.json.JSONObject(text).optJSONArray("collectionHistory")?.let(app.collectionHistory::restore)
                        app.youtube.clearCache(); app.downloads.cancelAll()
                        note = "Library restored"
                    } catch (_: Exception) { note = "Couldn't restore this backup" }
                    finally { busy = false }
                }
            }) { Text("Restore") } }, dismissButton = { TextButton(onClick = { pendingBackup = null }) { Text("Cancel") } })
    }
    if (confirmClearHistory) {
        AlertDialog(
            onDismissRequest = { confirmClearHistory = false },
            title = { Text("Clear listening history?") },
            text = { Text("Recently played and recommendations based on it are removed from this device. Likes and playlists stay.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmClearHistory = false
                    scope.launch { app.collectionHistory.clear(); app.library.clearHistory(); note = "Listening history cleared" }
                }) { Text("Clear") }
            },
            dismissButton = { TextButton(onClick = { confirmClearHistory = false }) { Text("Cancel") } },
        )
    }
}
