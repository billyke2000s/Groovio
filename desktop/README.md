# Groovio for Windows — initial preview

A separate native Windows x64 desktop application using Kotlin/JVM, Swing, LibVLC and the existing Android project's platform-neutral discovery and source resolution code. It does not require an Android emulator.

Implemented in this preview: song search, pasted YouTube video links, local audio file playback, selected-track playback, queue, previous/next, shuffle/repeat, volume, seek, source codec/bitrate when declared, and a persistent saved-song library. The packaged installer and portable application include Java and VLC.

Not implemented: Android library import/sync, playlists, downloads, equaliser, lyrics, podcasts UI, artwork, recommendations, account sign-in, automatic updates and full Android UI parity. Online playback is source-dependent and requires real Windows verification. Local-library storage is separate from Android.

## Build

On Windows x64, install JDK 17 and 64-bit VLC for development. From the repository root run:

    gradlew.bat -p desktop test installDist
    gradlew.bat -p desktop run

Set GROOVIO_VLC_DIR to a VLC folder if native discovery cannot find your installation.
The Windows desktop preview GitHub Actions workflow builds the portable ZIP and EXE installer and runs a generated local WAV playback test on both the JVM and packaged application. Successful artifacts are available in the workflow run. A manual workflow dispatch with publish enabled publishes a separate Windows prerelease; it does not replace the Android stable release.

The smoke test does not establish audible output or online playback. Do not advertise feature parity or a successful build until the corresponding workflow completes.
