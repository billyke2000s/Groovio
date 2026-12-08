package com.groovio.app.ui
import androidx.compose.runtime.Composable
@Composable
internal fun GroovioBackHandler(onBack: () -> Unit) = androidx.activity.compose.BackHandler(onBack=onBack)
