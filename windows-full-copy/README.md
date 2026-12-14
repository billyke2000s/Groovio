# Windows native adaptation of the original Android source

This folder holds one target: [`native/`](native/README.md). It compiles the original Android Kotlin source on the JVM with Compose Desktop, Room's desktop SQLite driver and VLC, using small Windows stand-ins for the Android APIs it needs. It is built by `.github/workflows/windows-native-adaptation.yml` and is published only on an explicit manual workflow dispatch, under `windows-native-*` release tags.

The earlier "unadapted full copy" experiment (an installer that was expected to fail at startup) has been removed. It was never published, and running it on every push to `main` only spent CI time.

## Ported Windows copies

Most original source files are compiled unchanged; the build checks them byte for byte against `app/src`. A few Android-only files are replaced by full Windows copies in `native/platform-replacements/`:

- `playback/GroovioPlaybackService.kt`, `playback/PlayerViewModel.kt`
- `ui/GroovioApp.kt`, `ui/home/HomeScreen.kt`, `ui/browse/AlbumCard.kt`, `ui/search/SharedSearchScreen.kt`
- `ui/WindowsChrome.kt` (Windows only, no Android original)

Because these are copies, an Android fix to one of the originals does not reach Windows on its own. `native/platform-replacements/ORIGINALS.sha256` records the Android version each copy was last synced with, and the build fails if an original has changed since. When that happens:

1. Look at what changed in the Android file (for example `git log -p -- app/src/main/java/<path>`).
2. Apply the same change to the Windows copy where it applies.
3. Update the hash: from `app/src/main/java`, run `sha256sum <path>` and replace that line in `ORIGINALS.sha256`.

The other Windows build, `desktop/` (the "Windows desktop preview", `windows-preview-*` releases), is separate and has its own updater channel. The native target also reuses `desktop/windows-installer/` and `desktop/THIRD_PARTY.md`, so `desktop/` must not be removed without moving those files.
