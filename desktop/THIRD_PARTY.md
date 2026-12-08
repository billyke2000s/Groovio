# Third-party runtime and source

Groovio desktop is GPL-3.0, like Groovio Android. Its corresponding source is in this repository.
The Windows package includes Eclipse Temurin OpenJDK 17 (GPL-2.0 with Classpath Exception), VLC 3.0.24 (GPL/LGPL; distribution notices are in the bundled VLC directory), VLCJ 4.8.3 (GPL-3.0), NewPipe Extractor v0.27.1 (GPL-3.0), and Gradle-resolved libraries.

Source locations:
- https://github.com/adoptium/temurin17-binaries and https://github.com/adoptium/jdk17u
- https://download.videolan.org/pub/videolan/vlc/3.0.24/vlc-3.0.24.tar.xz and https://code.videolan.org/videolan/vlc
- https://github.com/caprica/vlcj/tree/vlcj-4.8.3
- https://github.com/caprica/vlcj-natives
- https://github.com/TeamNewPipe/NewPipeExtractor/tree/v0.27.1
- https://github.com/TeamNewPipe/nanojson
- https://github.com/square/okhttp
- https://github.com/JetBrains/kotlin
- https://github.com/java-native-access/jna

The dependency versions are declared in build.gradle.kts. Preserve upstream notices with any redistribution.
