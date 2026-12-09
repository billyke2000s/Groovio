package com.groovio.app.ui.library

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Download
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.groovio.app.data.TrackEntity
import com.groovio.app.ui.theme.GroovioColors

@Composable
internal fun SharedDownloadCollectionButton(state:String, allSaved:Boolean, downloading:Boolean,
    determinate:Boolean, progress:Float, online:Boolean, offlineOnly:Boolean, enqueue:()->Unit, onPlay:()->Unit) {
    val smoothProgress by animateFloatAsState(progress, tween(240, easing = FastOutSlowInEasing),
        label = "Download progress")
    val label = when (state) {
        "downloading" -> "Downloading playlist"
        "saved" -> "Downloaded — play"
        else -> "Download and play"
    }
    OutlinedIconButton(
        onClick = {
            when {
                allSaved -> onPlay()
                online && !offlineOnly && !downloading -> {
                    enqueue()
                    onPlay()
                }
            }
        },
        enabled = state == "saved" || (!downloading && online && !offlineOnly),
        modifier = Modifier.size(48.dp),
        border = BorderStroke(1.dp, GroovioColors.TextMuted),
        colors = IconButtonDefaults.outlinedIconButtonColors(contentColor = GroovioColors.Accent),
    ) {
        Crossfade(targetState = state, animationSpec = tween(200), label = "Download state") { shown ->
            when (shown) {
                "downloading" -> {
                    if (determinate) {
                        CircularProgressIndicator(progress = { smoothProgress },
                            modifier = Modifier.size(27.dp), color = GroovioColors.Accent,
                            strokeWidth = 2.5.dp)
                    } else {
                        CircularProgressIndicator(modifier = Modifier.size(27.dp),
                            color = GroovioColors.Accent, strokeWidth = 2.5.dp)
                    }
                }
                "saved" -> Icon(Icons.Default.Check, contentDescription = label,
                    modifier = Modifier.size(24.dp))
                else -> Icon(Icons.Default.Download, contentDescription = label,
                    modifier = Modifier.size(24.dp))
            }
        }
    }
}
