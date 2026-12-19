# Groovio React preview

This experimental client follows the owner's request for React and JavaScript on mobile and desktop. Existing Kotlin builds and signing configuration remain independent. This preview stores local audio in IndexedDB and preferences, lyrics, playlists, likes and listening history in localStorage. Clearing app data deletes this copy. Keep original files.

Use Node 22. Run `npm ci`, then `npm run dev` for browser development, `npm run desktop` for Electron or `npm test` for logic checks. For mobile, run `npm run build`, then `npx cap add android` or `npx cap add ios` once. After edits run `npm run mobile` and open the native project with Capacitor. Use JDK 21 and Android SDK 35 or macOS with Xcode and CocoaPods. The preview has its own app ID.

Import two audio files. Play the first and check the second begins before it ends. The fade is limited to a third of the outgoing song. Open Lyrics and attach a matching LRC file. Only enhanced timestamps enable word highlighting. DJ orders library tracks using likes, recency and artist spacing. Wrapped shows annual play counts using the local calendar. The browser test used two four-second WAVs. Native output, background behaviour and Bluetooth need device checks.

The React client uses the existing Kotlin catalogue sources for Android and desktop. From hybrid/ run node prepare.cjs android after cap add android, before compiling. For desktop run node prepare.cjs desktop, then bash ../gradlew -p engine installDist with Java 17 and copy engine/build/install/catalogue into hybrid/catalogue. For packaged desktop builds see the workflow for runtime and resource layout. The engine is local to the device, with a random loopback address path per session. The browser and iOS targets currently use local files only.

Settings can merge a version 1 Groovio JSON export. Online IDs, likes, ordered playlists and plays are restored. Files and content URIs require reimport. Export covers online music metadata only. Downloads are foreground transfers stored inside this client. The preview uses a separate ID and CI debug signing. Back up before switching builds. Never uninstall your primary app to test this client.

Pending work includes native background media services, account sign-in, full sync, Cast, Discord, widgets, landscape video, automatic updates and full screen parity. Do not publish as a replacement for the stable app.

## Optional private rooms

Run `node rooms.js` on your own machine. It binds to loopback port 8777. For other devices put a trusted TLS WebSocket reverse proxy in front, with rate and connection limits. No public service is provisioned. In Settings enter the same wss:// address and private invite on both devices. Use ws://127.0.0.1:8777 for local development. Treat invites as secrets. The first member controls the room and the next member takes over if they leave. Anyone with the invite can join. The relay sees chat, names, playback metadata and explicitly shared favourites. Rooms live in memory. Membership is not authenticated. Use only with trusted people. Match by title and artist, so versions may differ. Playback follows periodic position updates and is not sample-accurate. No audio is sent.

Selecting Find timed lyrics sends the current title, artist and duration to LRCLIB. Manual LRC import stays local. Artwork and optional wallpaper files stay on the device. The iOS CI job targets an unsigned simulator build only.

The preview Android target uses API 26 or newer and platform java.nio APIs. The latest build still needs device tests on older Android versions for extractor compatibility. The CI desktop check launches the JVM using the bundled runtime, checks the loopback handshake, and reports live chart and search availability separately from packaging success.
