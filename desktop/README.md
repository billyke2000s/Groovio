# Groovio for Windows

Native Kotlin/JVM and LibVLC port. See [PARITY.md](PARITY.md) for feature inventory and limitations.

From the repo root on Windows, with JDK 17 and 64-bit VLC installed:

    gradlew.bat -p desktop test installDist
    gradlew.bat -p desktop run

The Windows Actions workflow creates a normal per-user Setup.exe installer using Inno Setup, with Start menu shortcuts and uninstall support. It installs into a fresh version directory rather than overwriting running files, and does not use MSI, require elevation or schedule reboot replacements. A separate ZIP is published for the in-app updater. Main builds publish a separate Windows prerelease after tests pass; manual builds may opt in. It does not replace the Android release. Online playback and full feature parity remain unverified.

## Windows startup and updates

The packaged startup smoke test opens the real Compose Home, mini-player and search panels with an isolated temporary library. Windows starts with the software renderer for compatibility. The `--safe-mode` flag selects the compatibility shell explicitly. Startup log: `%LOCALAPPDATA%\\Groovio\\logs\\startup.log`.

From this build onwards, in-app updates download the release's verified portable ZIP, check its SHA-256 and size, stage a new application image under `%LOCALAPPDATA%\\Groovio\\versions`, close only Groovio, and launch the new application. The previous image and library remain untouched; an unsuccessful startup reopens the previous version. Existing shortcuts from this build follow the active image. No MSI update, elevation, or Windows restart is required. Older builds require a one-time manual update to this version. Successful main builds publish a Windows preview release, separate from Android.

The supported Windows target is native Compose Desktop on Kotlin/JVM, not the optional Android emulator wrapper. Normal startup uses one Compose host and the original app's Home, search, library, settings, collection, queue and player UI source. --safe-mode is explicit diagnostics only. Both Android and Windows builds must pass before release.

Close any older Groovio window before launching the freshly installed version. Existing MSI installations are not automatically uninstalled; they may still have a pending reboot from the old installer. The new installer is tested by installing and reinstalling with an old JAR held open, rejecting restart-required exit codes, and launching the installed application. User data is separate from installed binaries.
