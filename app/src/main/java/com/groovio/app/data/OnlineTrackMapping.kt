package com.groovio.app.data
import com.groovio.app.online.OnlineTrack
fun onlineTrackEntity(track: OnlineTrack) = TrackEntity("yt:${track.id}",track.title,track.artist,track.thumbnailUrl)
