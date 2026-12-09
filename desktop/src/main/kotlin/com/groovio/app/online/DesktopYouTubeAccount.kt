package com.groovio.app.online

// Desktop does not use Android's account storage. The shared resolver only
// needs the service origin; its optional account callback remains signed out.
internal object YouTubeAccount {
    const val ORIGIN = "https://www.youtube.com"
}
