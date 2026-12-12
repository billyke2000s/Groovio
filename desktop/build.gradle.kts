plugins {
    kotlin("jvm") version "2.0.21"
    id("org.jetbrains.kotlin.plugin.compose") version "2.0.21"
    id("org.jetbrains.compose") version "1.7.3"
    application
}
kotlin {
    jvmToolchain(17)
    sourceSets.main {
        kotlin.srcDir("../app/src/main/java")
        kotlin.include(
            "com/groovio/app/ui/theme/Theme.kt", "com/groovio/app/ui/theme/DesktopFont.kt",
            "com/groovio/app/ui/motion/GroovioMotion.kt", "com/groovio/app/ui/DesktopWorkspace.kt",
            "com/groovio/app/ui/player/MiniPlayer.kt", "com/groovio/app/ui/player/QueueScreen.kt",
            "com/groovio/app/ui/player/SwipeArtwork.kt", "com/groovio/app/ui/player/SharedPlayerScreen.kt",
            "com/groovio/app/ui/player/SharedLyricsOverlay.kt", "com/groovio/app/ui/player/Artwork.kt",
            "com/groovio/app/ui/player/ArtworkQualityPolicy.kt", "com/groovio/app/ui/player/DesktopArtwork.kt",
            "com/groovio/app/ui/library/LibraryComponents.kt", "com/groovio/app/data/LibraryModels.kt", "com/groovio/app/data/LibraryBackup.kt", "com/groovio/app/ui/home/MixSelection.kt",
            "com/groovio/app/ui/home/HomeScreen.kt", "com/groovio/app/ui/home/HomeModels.kt", "com/groovio/app/ui/home/HomeCardPolicy.kt",
            "com/groovio/app/ui/home/DesktopHomeMark.kt", "com/groovio/app/ui/browse/AlbumCard.kt",
            "com/groovio/app/data/RecentCollection.kt", "com/groovio/app/data/OnlineTrackMapping.kt", "com/groovio/app/update/AvailableUpdate.kt",
            "com/groovio/app/playback/PlayerUiState.kt", "com/groovio/app/playback/SleepTimer.kt",
            "com/groovio/app/playback/SleepTimerController.kt", "com/groovio/app/playback/SpotifyImportProgress.kt",
            "com/groovio/app/ui/search/SearchController.kt", "com/groovio/app/ui/search/SharedSearchScreen.kt",
            "com/groovio/app/ui/GroovioBottomBar.kt", "com/groovio/app/ui/DesktopBackHandler.kt",
            "com/groovio/app/ui/library/LibraryScreen.kt", "com/groovio/app/ui/library/LibraryUiModel.kt",
            "com/groovio/app/ui/library/SharedDownloadCollectionButton.kt", "com/groovio/app/ui/library/DesktopDownloadCollectionButton.kt",
            "com/groovio/app/ui/browse/CollectionDetailScreen.kt", "com/groovio/app/spoken/SpokenModels.kt", "com/groovio/app/ui/settings/SharedSettingsScreen.kt"
        )
        kotlin.include("com/groovio/desktop/**", "com/groovio/app/online/DesktopYouTubeAccount.kt")
        kotlin.include("com/groovio/app/lyrics/LyricsRepository.kt", "com/groovio/app/playback/EqualizerPresets.kt", "com/groovio/app/offline/AudioTransfer.kt")
        listOf("NewPipeDownloader", "YouTubeMusic", "InnertubeAudio", "StreamSelector",
            "StreamProbe", "StreamUserAgents", "MuxedAudioFallback", "YouTubeErrors",
            "YouTubeLinks", "TrackMatcher", "SpotifyLinks", "SpotifyImporter", "ChartDiscovery").forEach {
            kotlin.include("com/groovio/app/online/$it.kt")
        }
    }
}
dependencies {
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(compose.materialIconsExtended)
    implementation("androidx.room:room-common:2.6.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.7.3")
    implementation("com.github.teamnewpipe:NewPipeExtractor:v0.27.1")
    implementation("com.github.TeamNewPipe:nanojson:e9d656ddb49a412a5a0a5d5ef20ca7ef09549996")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("uk.co.caprica:vlcj:4.8.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.7.3")
    implementation("org.json:json:20240303")
    testImplementation(kotlin("test-junit"))
}
application { mainClass.set("com.groovio.desktop.MainKt") }
tasks.jar { archiveFileName.set("groovio-desktop.jar") }
