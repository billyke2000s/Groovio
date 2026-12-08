plugins {
    kotlin("jvm") version "2.0.21"
    application
}
kotlin {
    jvmToolchain(17)
    sourceSets.main {
        kotlin.srcDir("../app/src/main/java")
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
