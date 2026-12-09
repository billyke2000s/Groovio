# Groovio Windows APK wrapper

This target packages the **unmodified Android APK**, built from the same app module as the phone release, inside a self-contained Windows x64 executable. There is no Swing or Compose Desktop interface. The original Android UI, Room database, Media3, downloads and settings are used directly.

First run downloads the official Android command-line tools, Java 21, Android emulator, and Android 15 Google APIs system image into the current user's LocalAppData directory. The SDK licence prompts are shown for user acceptance. No system settings are changed or reboot requested. Hardware acceleration is recommended; software emulation is attempted if it is not available. Several GB of storage and a network connection are needed for the initial setup. The emulator window is visible; Windows-native media integration and seamless application-only presentation are not claimed.

The launcher creates a dedicated persistent Android virtual device named Groovio. Future wrapper EXEs install the embedded APK with adb install -r, preserving Android app data. The APK is not reinstalled when unchanged. The previous native Windows port's storage is separate; it is not deleted. Android's own update mechanism remains unchanged. The wrapper itself is updated by replacing its EXE, not by installing an MSI.

The Windows wrapper workflow verifies that the embedded APK exactly matches the Android build artifact by SHA-256. It does not claim Windows Android-emulator playback or first-run provisioning was tested unless a real runtime test is executed. The user can install the SDK components separately if first-run downloads fail.

Runtime logs: %LOCALAPPDATA%\\Groovio\\android-wrapper\\launcher.log. The SDK and emulator are downloaded from their official distributors after user consent, rather than redistributed inside the EXE. Original app source and GPL-3.0 license are in this repository.
