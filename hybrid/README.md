# Groovio React preview

This experimental client follows the owner's request for React and JavaScript on mobile and desktop. Existing Kotlin builds and signing configuration remain independent. This preview stores local audio in IndexedDB and preferences, lyrics, playlists, likes and listening history in localStorage. Clearing app data deletes this copy. Keep original files.

Use Node 22. Run `npm ci`, then `npm run dev` for browser development, `npm run desktop` for Electron or `npm test` for logic checks. For mobile, run `npm run build`, then `npx cap add android` or `npx cap add ios` once. After edits run `npm run mobile` and open the native project with Capacitor. Use JDK 21 and Android SDK 35 or macOS with Xcode and CocoaPods. The preview has its own app ID.

Import two audio files. Play the first and check the second begins before it ends. The fade is limited to a third of the outgoing song. Open Lyrics and attach a matching LRC file. Only enhanced timestamps enable word highlighting. DJ orders library tracks using likes, recency and artist spacing. Wrapped shows annual play counts using the local calendar. The browser test used two four-second WAVs. Native output, background behaviour and Bluetooth need device checks.

Pending work includes native media services, online discovery and downloads, migration from existing libraries, social features and sync, Cast, Discord, widgets, beat detection and full screen parity. Do not publish as a replacement for the stable app.
