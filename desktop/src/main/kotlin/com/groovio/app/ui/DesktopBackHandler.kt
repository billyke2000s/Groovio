package com.groovio.app.ui
import androidx.compose.runtime.Composable
// The desktop host dispatches Escape/back and the original screens retain their Back buttons.
@Composable
internal fun GroovioBackHandler(onBack: () -> Unit) = Unit
