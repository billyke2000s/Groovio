package com.groovio.app.playback

data class SpotifyImportProgress(
    val name: String,
    val found: Int,
    val missed: Int,
    val total: Int,
    val done: Boolean,
)


