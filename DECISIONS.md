# Decisions

Owner decisions are recorded here so agents don't silently undo them.

## 2026-11-08 — Original phase/PR workflow (historical)
Initial plan: separate phase branches, CI and owner-merged PRs. This is no longer a literal description of current repository state: recent work is on `experimental` and source has also reached `main`. See [CONTRIBUTING](CONTRIBUTING.md) for the workflows actually configured.

## 2026-11-08 — Original accent colour
Replaced Spotify's brand green `#1ED760` with Groovio coral `#FF7A45` so the app is inspired by, not a copy of, Spotify.

## 2026-11-08 — Online audio from YouTube, extracted on-device (owner decision)
The owner chose NewPipe-style on-device extraction from YouTube / YouTube Music for online playback, mirroring the Discord bot but without a server.
- Runs entirely on each phone; no server, Lavalink or VPS.
- Known trade-offs, accepted by the owner: distributed outside Google Play; YouTube changes can break extraction until the library is updated.
- Supersedes the "authorised sources only" rule in AGENTS.md for YouTube specifically. Other rules (no fabricated streams, honest quality labels) still apply.

## 2026-11-08 — Licence: GPL-3.0 (owner decision, applied with Phase 4)
NewPipe Extractor is GPL-3.0, so Groovio switches from Apache-2.0 to GPL-3.0 when it is added. All Groovio source must remain open.

## 2026-11-08 — Metadata from YouTube Music, not the Spotify API
Spotify's Web API needs a client secret, which cannot be shipped safely inside an APK. Search and browse use YouTube Music via the extractor. Spotify *links* can still be imported the way the Discord bot does it (public embed page, no key), then matched to YouTube.

## 2026-11-08 — Local file playback stays as an extra
Groovio is primarily a streaming app; "Choose audio files" remains as a secondary option.

## 2026-11-08 — Phase order: streaming before library
Because Groovio is primarily a streaming app, online search/playback (originally Phase 4) is built before persistence (originally Phase 3), so favourites, playlists and history are designed around streamed tracks from the start.

## 2026-11-08 — NewPipe Extractor pinned to v0.26.5; v0.27.0 blocklisted
On a phone (mobile data) every song failed with "Sign in to confirm you're not a bot". NewPipe 0.29.2, which moved to extractor v0.27.0, shows the same failure (NewPipe issue #14005), while 0.29.1 on v0.26.5 worked. v0.27.0 dropped the Android/iOS fallback clients. Groovio uses v0.26.5 until a newer extractor release appears.

## 2026-11-08 — Automatic updates (owner decision)
- `Follow NewPipe Extractor` workflow checks daily for a newer extractor release, skips versions in `.github/extractor-blocklist`, runs tests, commits to `main` and publishes a release.
- `Release` workflow attempts `v0.1.N` releases for selected main-branch paths and now has a stable audio-source approval guard; version codes are allocated above published tags, not simply taken from commit count.
- Groovio checks GitHub releases on launch and offers the newer APK.
- The existing signing keystore **and credentials** are publicly committed, historically accepted for continuity. This is an app update-security risk: others could potentially sign an APK with Groovio's identity. No accounts does not eliminate that risk. Do not reproduce credentials in docs or rotate the signer without an update-compatibility plan.

## 2026-11-18 — Owner-confirmed playback recovery

The owner confirmed that v0.1.71 at source `6d2c55a372b2f7d6598032c78e3dee574b5e2085` plays songs on the phone. Newer experimental audio is not thereby approved. Preserve the baseline and `docs/PHONE_PLAYBACK_APPROVAL.json` without new owner evidence.

## 2026-11-19 — Documentation reconciliation (observation, not new product approval)

Current experimental source has unified **Your music** for completed private downloads and imported audio, with old Downloads/Local Files routes as aliases. Public `Music/Groovio/` copies remain optional separate files. Current verification and documentation roles are tracked in [docs/CURRENT_STATE.md](docs/CURRENT_STATE.md); this docs-only change authorises no new stable audio.

## 2026-12-06 — Optional YouTube sign-in, throwaway accounts only (owner decision)

The owner asked for real, optional YouTube sign-in, shown behind a large warning to treat the account as if it will be banned and to make a new one.
- Optional only: Groovio still works signed out and no account is ever required.
- Google's own page runs in a WebView used only for sign-in (not as the app shell). Groovio never sees the password; it saves the youtube.com session cookies in private app storage (`youtube_account` preferences), excluded from Android cloud backup and device transfer, never logged and not in Groovio's library backup file. The WebView's own cookies are wiped after capture and on sign-out.
- Signed-out clients are always tried first. The account is used only for the TV client (which accepts cookies) and only when YouTube refused for a reason a sign-in can fix (bot check, age restriction, sign-in required, members-only), to keep the account's request count and ban risk low.
- Risk accepted by the owner: YouTube/Google may suspend or ban the account, possibly the whole Google account. The warning says so in full.
- Not yet verified on a phone: that Google allows this WebView sign-in, and that signed-in requests get past a bot check.

## 2026-12-06 — YouTube library follows new releases automatically, experimental only (owner decision)

The owner asked for the YouTube library (NewPipe Extractor) to update itself. Supersedes the read-only part of the 19 November decision for this one workflow.
- Groovio moved to v0.27.1. v0.27 removed NewPipe's Android/iOS clients and their helper functions; Groovio's own TV/VR/Android InnerTube clients still resolve music first, and the only NewPipe user-agent lookup left lives in `StreamUserAgents`.
- `Follow NewPipe Extractor` runs daily on `experimental`. If a newer, non-blocklisted release passes unit tests, lint and the APK build, it commits only the version line and requests an **experimental** release. It never touches `main` or stable; stable still needs phone approval.
- If an automatic update breaks playback: add the version to `.github/extractor-blocklist` and revert its commit.

## 2026-12-06 — Owner requested the full fix round

Owner asked for every item from the 6 December review (signing keys deferred): sleep timer in the service, audio cache, parallel search and Spotify matching, playlist duplicates kept, id-exact download status, offline search/Home fixes, spoken Library items open directly, Player/Queue song menu, sharing, play history in backups, smart playlists, home-screen widget, Android Auto browsing and an optional fade between songs (not an overlapping crossfade).

## 2026-12-06 — Experimental v0.1.259 promoted to stable; update channels separated (owner decision)

- The owner tested experimental v0.1.259 on their phone ("all working as far as I can see") and asked for it to become the public build. `docs/PHONE_PLAYBACK_APPROVAL.json` now records commit `76651dc`. Stable gets the experimental tree; `main`'s six unreleased commits are superseded (experimental already plays saved downloads through its data-source resolver; the Spotify match cache from #16 was never in a stable release).
- The owner wants the stable build to carry the higher number. Build numbers stay shared across channels (Android needs ever-increasing version codes), so the updater now offers each user only their chosen channel: an experimental user is never prompted by a stable release, and a stable user never by an experimental one.

## History carried over from `main` (superseded entries, kept for the record)

## 2026-11-08 — Workflow: one branch and PR per phase
Each phase is built on its own branch, must pass CI (unit tests, lint, debug APK), and is opened as a PR. The owner merges; agents do not merge to `main`.
- `Release` workflow publishes `v0.1.<commit count>` for every app change on `main`.
- All builds are signed with one key committed at `signing/groovio.jks` so updates install over each other. The owner accepted that a public key lets others build look-alike updates; Groovio holds no accounts or passwords.
## 2026-11-19 — Manual releases only (supersedes the 8 November automatic-publishing procedure)
The owner requested an end to update notices for non-product changes and release notes that users can understand. Pushing to `main` or `experimental` now runs normal build/test CI but does **not** publish a new APK release. Stable and experimental publishing requires a manual GitHub Actions dispatch with a plain-English change list. The publishing action rejects no-op source changes since the previous release in that channel; stable playback approval requirements still apply. The daily NewPipe Extractor workflow now checks a candidate in a CI runner only and does not push or publish. The app's update popup and version-checking behaviour are unchanged.
