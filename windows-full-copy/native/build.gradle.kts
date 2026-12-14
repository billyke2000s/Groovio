import java.security.MessageDigest
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile

plugins {
    kotlin("jvm") version "2.0.21"
    id("org.jetbrains.kotlin.plugin.compose") version "2.0.21"
    id("org.jetbrains.compose") version "1.7.3"
    id("com.google.devtools.ksp") version "2.0.21-1.0.28"
    application
}

val backendVerification = providers.gradleProperty("backendVerification").isPresent
val originalApp = file("../../app/src/main")
val staged = layout.buildDirectory.dir("original")
val prepareOriginal by tasks.registering(Sync::class) {
    inputs.dir("platform-replacements")
    inputs.property("backendVerification",backendVerification)
    from(originalApp.resolve("java")) {
        // Only the isolated backend test target has a filter. The actual application
        // target always compiles ALL original Kotlin/Java sources, including GroovioApp.
        if (!backendVerification) exclude("com/groovio/app/MainActivity.kt","com/groovio/app/widget/PlayerWidget.kt")
        if (backendVerification) include(
            "com/groovio/app/data/**", "com/groovio/app/online/**", "com/groovio/app/update/AvailableUpdate.kt",
            "com/groovio/app/spoken/SpokenModels.kt", "com/groovio/app/spoken/SpokenStore.kt",
            "com/groovio/app/ui/home/PersonalMixes.kt", "com/groovio/app/ui/home/MixSelection.kt",
            "com/groovio/app/ui/home/HomeCardVisibility.kt", "com/groovio/app/ui/home/HomeCardPolicy.kt",
            "com/groovio/app/lyrics/**", "com/groovio/app/offline/AudioTransfer.kt", "com/groovio/app/offline/PublicMusicFolder.kt",
            "com/groovio/app/playback/RecoveryPolicy.kt", "com/groovio/app/playback/SleepTimer.kt",
            "com/groovio/app/playback/SleepTimerController.kt", "com/groovio/app/playback/EqualizerPresets.kt",
            "com/groovio/app/playback/QueueOrder.kt", "com/groovio/app/playback/AudioFormatLabel.kt", "com/groovio/app/playback/AutoBrowseTree.kt"
        )
    }
    into(staged)
    doFirst {
        // Each file in platform-replacements is a full Windows copy of an Android source file.
        // ORIGINALS.sha256 records the Android version each copy was last synced with. If the
        // Android file changes, port the change into the Windows copy, then update its hash.
        val baselines = file("platform-replacements/ORIGINALS.sha256").readLines()
            .filter { it.isNotBlank() && !it.startsWith("#") }
            .map { line -> line.trim().split(Regex("\\s+"), limit = 2).let { it[1] to it[0] } }
        check(baselines.isNotEmpty()) { "platform-replacements/ORIGINALS.sha256 is empty" }
        val stale = baselines.mapNotNull { (relative, expected) ->
            val source = originalApp.resolve("java/$relative")
            check(source.isFile) { "Android file for a Windows copy no longer exists: $relative" }
            val actual = MessageDigest.getInstance("SHA-256").digest(source.readBytes())
                .joinToString("") { "%02x".format(it) }
            relative.takeIf { actual != expected }
        }
        check(stale.isEmpty()) {
            "Android source changed since its Windows copy was last synced: " + stale.joinToString() +
                ". Port the change into windows-full-copy/native/platform-replacements, then update ORIGINALS.sha256."
        }
    }
    doLast {
        // A single platform-specific database factory substitution in the generated copy.
        // Never edit app/src. All entities, SQL, transactions and repository code are original.
        val db = staged.get().file("com/groovio/app/data/LibraryDatabase.kt").asFile
        val original = db.readText()
        val old = "Room.databaseBuilder(context, LibraryDatabase::class.java, \"groovio.db\").build()"
        check(original.contains(old)) { "Android database factory changed; update only the platform adapter" }
        db.writeText(original.replace(old,
            "Room.databaseBuilder<LibraryDatabase>(name = context.getDatabasePath(\"groovio.db\").absolutePath)\n" +
            "                .setDriver(androidx.sqlite.driver.bundled.BundledSQLiteDriver())\n" +
            "                .setQueryCoroutineContext(kotlinx.coroutines.Dispatchers.IO).build()")
            .replace(Regex("\\bAS last\\b"), "AS last_played").replace(Regex("\\bh\\.last\\b"), "h.last_played"))
        // The Room KMP parser reserves the alias `last`. Fail loudly if a new query reintroduces it
        // in a form the rename above does not cover, instead of failing later at runtime.
        check(!Regex("\\blast\\b(?!_)").containsMatchIn(db.readText().substringAfter("@Query", ""))) {
            "LibraryDatabase.kt uses the reserved SQL alias 'last' in a form the Windows rename does not handle"
        }
        if(!backendVerification) {
            // Change only the platform entry points in the generated copy.
            // The original Android updater implementation is retained in the APK project.
            fun patch(path:String,replacements:List<Pair<String,String>>) {
                val file=staged.get().file(path).asFile
                var text=file.readText()
                replacements.forEach { (old,new) ->
                    check(text.contains(old)) { "Windows platform update entry changed: "+path }
                    text=text.replace(old,new)
                }
                file.writeText(text)
            }
            val gate="com.groovio.windowsfull.NativeUpdateGate"
            patch("com/groovio/app/update/UpdateChecker.kt",listOf(
                "    fun check(): AvailableUpdate? {" to "    fun check(): AvailableUpdate? {\n        if ($gate.enabled) return $gate.check(client)"
            ))
            patch("com/groovio/app/update/UpdateInstaller.kt",listOf(
                "        dir.mkdirs()" to "        if ($gate.enabled) return@withContext $gate.download(update,http,dir) { progress -> coroutineContext.ensureActive();onProgress(progress) }\n        dir.mkdirs()",
                "    suspend fun prepareUpdate(file: File): String {" to "    suspend fun prepareUpdate(file: File): String {\n        if ($gate.enabled) {\n            withContext(Dispatchers.IO) { $gate.verifyDownloaded(file) }\n            val backup = UpdateSafety.saveLibraryBackup(context)\n            $gate.backupCompleted(file)\n            return backup\n        }",
                "        Build.VERSION.SDK_INT < Build.VERSION_CODES.O || context.packageManager.canRequestPackageInstalls()" to "        $gate.enabled || Build.VERSION.SDK_INT < Build.VERSION_CODES.O || context.packageManager.canRequestPackageInstalls()",
                "    fun openInstallPermission() {" to "    fun openInstallPermission() {\n        if ($gate.enabled) return",
                "    fun install(file: File) {" to "    fun install(file: File) {\n        if ($gate.enabled) { $gate.install(file);return }"
            ))
        }
        if (!backendVerification) {
            // The two Android-only playback backends are directly ported, not wrapped.
            listOf("GroovioPlaybackService.kt","PlayerViewModel.kt").forEach { name ->
                file("platform-replacements/"+name).copyTo(staged.get().file("com/groovio/app/playback/"+name).asFile,overwrite=true)
            }
        }
        if (!backendVerification) {
            mapOf("GroovioApp.kt" to "ui/GroovioApp.kt", "HomeScreen.kt" to "ui/home/HomeScreen.kt",
                "AlbumCard.kt" to "ui/browse/AlbumCard.kt","WindowsChrome.kt" to "ui/WindowsChrome.kt","SharedSearchScreen.kt" to "ui/search/SharedSearchScreen.kt").forEach { (name,path) ->
                file("platform-replacements/"+name).copyTo(staged.get().file("com/groovio/app/"+path).asFile,overwrite=true)
            }
        }
        val sourceFiles = fileTree(originalApp.resolve("java")).matching { include("**/*.kt", "**/*.java") }.files
        if (!backendVerification) {
            val copied = fileTree(staged).matching { include("**/*.kt", "**/*.java") }.files
            check(copied.size == sourceFiles.size - 1) { "Unexpected missing original source files" }
            sourceFiles.forEach { source ->
                val relative = source.relativeTo(originalApp.resolve("java")).invariantSeparatorsPath
                if (relative !in setOf("com/groovio/app/MainActivity.kt","com/groovio/app/widget/PlayerWidget.kt","com/groovio/app/playback/GroovioPlaybackService.kt","com/groovio/app/playback/PlayerViewModel.kt","com/groovio/app/data/LibraryDatabase.kt","com/groovio/app/update/UpdateChecker.kt","com/groovio/app/update/UpdateInstaller.kt","com/groovio/app/ui/GroovioApp.kt","com/groovio/app/ui/home/HomeScreen.kt","com/groovio/app/ui/browse/AlbumCard.kt","com/groovio/app/ui/search/SharedSearchScreen.kt")) {
                    check(source.readBytes().contentEquals(staged.get().file(relative).asFile.readBytes())) {
                        "Unexpected source change: $relative"
                    }
                }
            }
        }
    }
}
kotlin {
    jvmToolchain(17)
    sourceSets.main {
        kotlin.srcDir(staged)
        kotlin.exclude("androidx/media3/session/**","androidx/activity/ComponentActivity.kt","android/appwidget/**","android/widget/RemoteViews.kt")
        if (backendVerification) kotlin.exclude("com/groovio/windowsfull/NativeEntry.kt")
    }
}
configurations.configureEach { exclude(group="org.jetbrains.kotlinx",module="kotlinx-coroutines-android") }
tasks.withType<Test>().configureEach {
    systemProperty("kotlinx.coroutines.fast.service.loader","false")
    testLogging { exceptionFormat=org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL; showStackTraces=true }
}
sourceSets.main {
    resources.srcDir(layout.buildDirectory.dir("native-fonts"))
    resources.srcDir(layout.buildDirectory.dir("native-version"))
    resources.srcDir(originalApp.resolve("assets"))
    resources.srcDir(originalApp.resolve("res"))
}
tasks.withType<KotlinCompile>().configureEach { dependsOn(prepareOriginal) }
tasks.matching { it.name == "kspKotlin" }.configureEach { dependsOn(prepareOriginal) }
dependencies {
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(compose.materialIconsExtended)
    implementation("org.jetbrains.androidx.navigation:navigation-compose:2.8.0-alpha11")
    implementation("org.jetbrains.androidx.lifecycle:lifecycle-runtime-compose:2.8.4")
    implementation("org.jetbrains.androidx.lifecycle:lifecycle-viewmodel-compose:2.8.4")
    implementation("androidx.room:room-runtime:2.7.2")
    implementation("androidx.sqlite:sqlite-bundled:2.5.2")
    ksp("androidx.room:room-compiler:2.7.2")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.7.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.7.3")
    implementation("com.github.teamnewpipe:NewPipeExtractor:v0.27.1")
    implementation("com.github.TeamNewPipe:nanojson:e9d656ddb49a412a5a0a5d5ef20ca7ef09549996")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.json:json:20240303")
    implementation("uk.co.caprica:vlcj:4.8.3")
    implementation("com.google.guava:guava:33.3.1-jre")
    testImplementation(kotlin("test-junit"))
}
ksp {
    arg("room.schemaLocation", layout.buildDirectory.dir("schemas").get().asFile.absolutePath)
    arg("room.generateKotlin", "true")
}
val nativeVersion by tasks.registering {
    val version = providers.environmentVariable("GITHUB_RUN_NUMBER").orElse("0")
    val runId=providers.environmentVariable("GITHUB_RUN_ID").orElse("0")
    val attempt=providers.environmentVariable("GITHUB_RUN_ATTEMPT").orElse("0")
    inputs.property("runId",runId)
    inputs.property("attempt",attempt)
    inputs.property("version",version)
    outputs.dir(layout.buildDirectory.dir("native-version"))
    doLast {
        layout.buildDirectory.file("native-version/windows-native-version.txt").get().asFile.apply { parentFile.mkdirs();writeText("0.1."+version.get()) }
        layout.buildDirectory.file("native-version/windows-build.txt").get().asFile.writeText(runId.get()+":"+attempt.get())
    }
}
tasks.named("processResources") { dependsOn(nativeVersion) }
application {
    mainClass.set("com.groovio.windowsfull.NativeEntryKt")
    applicationDefaultJvmArgs=listOf("-Dkotlinx.coroutines.fast.service.loader=false")
}
