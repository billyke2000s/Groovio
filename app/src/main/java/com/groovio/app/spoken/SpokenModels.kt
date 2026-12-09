package com.groovio.app.spoken

import com.groovio.app.online.OnlineTrack

data class SpokenCollection(val album: com.groovio.app.online.OnlineAlbum, val kind: String, val tracks: List<OnlineTrack>)

data class SpokenItem(val track: OnlineTrack, val kind: String, val positionMs: Long = 0, val inLibrary: Boolean = true)

