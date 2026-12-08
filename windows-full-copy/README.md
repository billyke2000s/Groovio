# Full original application copy — unadapted Windows experiment

This build takes the original Android project's complete compiled application code (all Kotlin and Java classes, generated code, generated resource classes), original runtime dependency artifacts, resources, assets, manifests and native libraries. It does not use the desktop rewrite or an Android emulator, and does not edit the APK project's source. It is not a source archive or an APK embedded in an EXE.

The Windows JVM entry point attempts to load the original application and activity classes. Android framework services and lifecycle are not implemented on Windows, so this initial unadapted executable is expected to fail at startup. Its first failure is recorded in full-copy-startup.log. The workflow allows the unadapted installer artifact to be produced even when launch fails, as explicitly requested; it never calls this a successful native port. The installer is per-user and does not use MSI. This experimental target is not published through the existing updater or Android release channels. The established Windows build remains available separately.

Only application runtime files and resolved runtime dependencies are included. Repository credentials, signing keys, build caches, and development-only test sources are not application runtime inputs.
