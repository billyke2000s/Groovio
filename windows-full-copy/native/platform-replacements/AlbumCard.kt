package com.groovio.app.ui.browse
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.groovio.app.ui.player.GroovioArtwork
import com.groovio.app.online.OnlineAlbum
import com.groovio.app.ui.motion.groovioClickable
import com.groovio.app.ui.theme.GroovioColors

/** Square album card used in shelves. */
@Composable
fun AlbumCard(album: OnlineAlbum, cardWidth: androidx.compose.ui.unit.Dp = if(com.groovio.app.ui.LocalWindowsWide.current) 190.dp else 140.dp, onClick: () -> Unit) {
    Column(Modifier.width(cardWidth).groovioClickable(onClickLabel = "Open ${album.title}", onClick = onClick)) {
        GroovioArtwork(
            model = album.thumbnailUrl, contentDescription = null, contentScale = ContentScale.Crop,
            modifier = Modifier.size(cardWidth).clip(RoundedCornerShape(6.dp)).background(GroovioColors.ArtworkFallback),
        )
        Text(album.title, fontSize = if(com.groovio.app.ui.LocalWindowsWide.current) 16.sp else 14.sp, fontWeight = FontWeight.Medium, maxLines = 1,
            overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
        album.artist?.let { Text(it, color = GroovioColors.TextMuted, fontSize = if(com.groovio.app.ui.LocalWindowsWide.current) 13.sp else 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
    }
}

