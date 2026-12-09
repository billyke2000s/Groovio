package com.groovio.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.groovio.app.playback.PlayerUiState
import com.groovio.app.ui.player.MiniPlayer
import com.groovio.app.ui.theme.GroovioColors

internal enum class Tab(val label: String, val icon: ImageVector) {
    HOME("Home", Icons.Default.Home),
    SEARCH("Search", Icons.Default.Search),
    LIBRARY("Your Library", Icons.Default.LibraryMusic),
    CREATE("Create", Icons.Default.Add),
}

@Composable
internal fun GroovioBottomBar(state: PlayerUiState, position: Long, tab: Tab,
    onSelectTab: (Tab)->Unit, onOpen: ()->Unit, onTogglePlay: ()->Unit,
    onNext: ()->Unit, onPrevious: ()->Unit) {
    androidx.compose.foundation.layout.Column {
                AnimatedVisibility(
                    visible = state.hasItem,
                    enter = slideInVertically(tween(220, easing = FastOutSlowInEasing)) { it / 2 } + fadeIn(tween(190)),
                    exit = slideOutVertically(tween(180, easing = FastOutSlowInEasing)) { it / 2 } + fadeOut(tween(150)),
                ) {
                    MiniPlayer(
                        state = state,
                        positionMs = position,
                        onOpen = onOpen,
                        onTogglePlay = onTogglePlay,
                        onNext = onNext,
                        onPrevious = onPrevious,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
                NavigationBar(containerColor = GroovioColors.Background) {
                    Tab.entries.forEach { t ->
                        NavigationBarItem(
                            selected = tab == t,
                            onClick = { onSelectTab(t) },
                            icon = { Icon(t.icon, contentDescription = null) },
                            label = { Text(t.label) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = GroovioColors.Text,
                                selectedTextColor = GroovioColors.Text,
                                indicatorColor = GroovioColors.SurfaceHigh,
                                unselectedIconColor = GroovioColors.TextMuted,
                                unselectedTextColor = GroovioColors.TextMuted,
                            ),
                        )
                    }
                }
    }
}
