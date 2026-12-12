# Groovio for Windows

The Windows window uses the same library, search, settings and player routes as
Android. It adds a desktop toolbar, a playlist sidebar that becomes an icon rail
in a smaller window, and transport controls across every page. Home and Search
show vertically scrolling card grids, settings keep a readable measure, and the
wide player places artwork beside the controls.

Use Ctrl+K for Search, Ctrl+1 for Home, Ctrl+2 for Library, Ctrl+, for Settings,
Ctrl+O for local music, Ctrl+Shift+P for the player, and Ctrl+Shift+Q for
the queue. Use Ctrl+Space to play or pause and Alt+Left to go back. Right-click music and
collections for their options. Queue entries can be reordered with the arrow
buttons or with the drag handle. The Windows volume is remembered.

Windows uses Compose Desktop with a direct LibVLC playback backend and an
asynchronous audio worker. The existing Windows Room library, downloads,
preferences and update handling are retained. The JVM host supplies Windows file
pickers, storage, artwork and connectivity. No Android emulator is installed.

## Build and verification

From the repository root on x64 Windows, with JDK 17 and 64-bit VLC available:

```powershell
python windows-full-copy/native/prepare-fonts.py
.\gradlew.bat -p windows-full-copy/native -PbackendVerification test
.\gradlew.bat -p windows-full-copy/native installDist
```

The Windows Actions workflow launches the packaged EXE with an isolated profile
and checks the desktop navigation shortcuts, wide and compact layouts, and local WAV playback, seeking and pausing. It repeats the
test from the installed app after a no-reboot reinstall with old files locked.
The workflow preserves the original red-CD setup artwork. Test installers are
uploaded as Actions artifacts. Publishing requires manual dispatch from main.

Live streaming and physical Windows rendering performance require separate
verification. Android account sign-in, OS media controls and stream range
caching are still incomplete on this Windows target.

## Windows responsiveness

Artwork loading uses a bounded decoded bitmap cache, actual view-size buckets, coalesced requests and four background I/O lanes; conversion no longer uses a PNG encode/decode round trip or executes on the UI event thread. Native audio setup, commands, polling and release are serialized on a dedicated worker; the original queue and UI callbacks remain on the UI thread. The native app records event-loop stalls above 250 ms in %LOCALAPPDATA%/Groovio/native/logs/performance.log. Automated tests verify artwork cache identity and that a busy native output worker does not block the interface. The original APK directory and UI source are not edited. Rendering performance on a physical Windows GPU still requires measurement.

## Direct backend migration

The normal Windows target no longer starts an Android MainActivity, imitates a MediaLibraryService, creates MediaController futures, or routes primary playback through Android data-source factories. The Windows window invokes the original GroovioTheme/GroovioApp directly. The Windows-specific PlayerViewModel and WindowsPlayback coordinator are derived from the original backend and keep the queue, history, recovery, sleep, autoplay and import behavior. They call the native output directly. The Android activity and Android home-screen widget are platform-only and not compiled for Windows. All original Compose source files remain byte-identical. Remaining Android-shaped storage, picker, worker, video and media data contracts are still present and must be ported separately. No claim of full parity or improved measured FPS until tested.

The installer wizard uses the original red-CD WiX 3 artwork, obtained from the pinned upstream stock banner and welcome bitmaps with verified Git blob hashes. The Inno Setup executable, app-only installation, versioned directories and no-reboot checks remain unchanged. Original source bitmaps and the MS-RL license accompany the packaged application. The executable icon remains Groovio's coral G.

The stock-upstream artwork substitution is superseded. Wizard graphics are now extracted read-only from the actual historical Groovio Setup.exe in this repository (run 48178511454, artifact 16226163541). The MSI is never executed; the original bitmap streams and their provenance are retained. The left strip is cropped without resampling. Builds fail if the original asset cannot be extracted or identified, rather than silently substitute artwork. The original artifact must remain accessible until its exact assets can be archived permanently.
