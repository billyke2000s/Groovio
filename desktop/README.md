# Groovio for Windows

Native Kotlin/JVM and LibVLC port. See [PARITY.md](PARITY.md) for feature inventory and limitations.

From the repo root on Windows, with JDK 17 and 64-bit VLC installed:

    gradlew.bat -p desktop test installDist
    gradlew.bat -p desktop run

The Windows Actions workflow packages only a self-contained portable ZIP after automated tests. Extract the entire Groovio folder and open Groovio.exe. Main builds publish a separate Windows prerelease after tests pass; manual builds may opt in to publication. No MSI or Setup.exe is produced. It does not replace the Android release. Online playback and full feature parity remain unverified.

## Windows startup and updates

The packaged startup smoke test opens the real Compose Home, mini-player and search panels with an isolated temporary library. Windows starts with the software renderer for compatibility. The `--safe-mode` flag selects the compatibility shell explicitly. Startup log: `%LOCALAPPDATA%\\Groovio\\logs\\startup.log`.

From this build onwards, in-app updates download the release's verified portable ZIP, check its SHA-256 and size, stage a new application image under `%LOCALAPPDATA%\\Groovio\\versions`, close only Groovio, and launch the new application. The previous image and library remain untouched; an unsuccessful startup reopens the previous version. Existing shortcuts from this build follow the active image. No MSI update, elevation, or Windows restart is required. Older builds require a one-time manual update to this version. Successful main builds publish a Windows preview release, separate from Android.

The supported Windows target is native Compose Desktop on Kotlin/JVM, not the optional Android emulator wrapper. Normal startup uses one Compose host and the original app's Home, search, library, settings, collection, queue and player UI source. --safe-mode is explicit diagnostics only. Both Android and Windows builds must pass before release.
