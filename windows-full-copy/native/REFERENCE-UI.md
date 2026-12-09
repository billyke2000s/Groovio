# Uploaded reference client — isolated experimental Windows UI

Reference: user-provided spotify-react-web-client-main.zip, Franco Martín Borrelli, MIT (2018). No Spotify SDK, Spotify account integration, proprietary fonts, artwork, or service credentials are copied. The existing native Compose UI and Groovio backend are used. The design follows the uploaded AppLayout, Library Filters/List/Grid, Navbar, PlayingBar, Home and Search screenshots and styles. Groovio's palette, font, existing routes and real media data remain.

- Resizable left library (280px to 28% width, collapsed 85px); resizable detail panel (23–30% width).
- Library list, compact and grid layouts; search; playlist creation, liked songs, local music.
- Four-column quick access at wide sizes, horizontally scrolling artwork, coral hover controls and gradient.
- Search top result plus five songs, followed by original results and collections.
- Persistent player with volume, queue and Now Playing panel.
- Separate installer GUID and application data directories, updater disabled; main and Android unaffected.

This is a native visual port of the provided reference, not the original React runtime. Spotify-specific features require their own Groovio backend support and are not claimed. The experimental interface must pass compilation and launch tests before an installer is available.
