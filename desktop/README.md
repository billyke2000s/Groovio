# Groovio for Windows

Native Kotlin/JVM and LibVLC port. See [PARITY.md](PARITY.md) for feature inventory and limitations.

From the repo root on Windows, with JDK 17 and 64-bit VLC installed:

    gradlew.bat -p desktop test installDist
    gradlew.bat -p desktop run

The Windows Actions workflow packages a self-contained installer and portable ZIP after automated tests. It may be manually dispatched to publish a separate Windows prerelease. It does not replace the Android release. Online playback and full feature parity remain unverified.
