# VYRON — Video Player

A real native Android video player in the style of MX Player. VYRON scans the
phone's own storage and lists every video it finds — no uploading, no accounts,
nothing leaves the device.

- **Package:** `io.github.dipu69_star.vyron`
- **Version:** 2.0 (versionCode 4) — Phase 1 of the premium-player roadmap
- **Min Android:** 7.0 (API 24) · **Target:** API 36
- **Built with:** Android framework APIs only — no ExoPlayer, no AndroidX, no
  third-party libraries at all.

## What's in 2.0 (Phase 1)

- **Five-tab library** — a bottom navigation bar switches between Home,
  Folders, Playlists, Network and Settings in one activity.
- **Home sections** — Continue Watching (started but unfinished, most recent
  first, with progress bars), Recently Added, Most Played, Favorites and the
  full All Videos list. Search at the top filters All Videos. Long-press any
  video for Play, Add to playlist…, Favorite, Share and File info.
- **Folders tab** — every video grouped by its containing folder (name, video
  count, total size); opening a folder plays with that folder as the queue.
- **Playlists tab** — a built-in Favorites list plus user playlists stored in
  SQLite: create, rename, delete (with confirmation), open, remove items,
  Play all, and an "Add videos" multi-select picker over the whole library.
- **Network tab** — play a direct http/https video URL in the same player,
  with a tappable stream history (long-press to remove an entry).
- **Settings tab (all functional, all persisted)** — Dark/Light theme that
  really re-themes the library screens, default playback speed, seek
  duration (5/10/15/30 s), auto-play next on/off, resume mode, clear
  playback history (favorites are kept), and About.
- **SQLite data layer** (`vyron.db`) — per-video position, duration, play
  count, last-played, favorite and completed flags, plus playlists and URL
  history. Resume positions saved by 1.x are migrated automatically on
  first run.
- **Queue playback** — the player receives the list you came from (Home
  section, folder, playlist) and adds Previous/Next buttons, repeat
  (off/one/all) and shuffle in the ⋮ menu, and auto-advance on completion
  honouring repeat and the auto-play-next setting.
- **More player controls** — double-tap the left/right third of the video
  to seek by the configured duration (centre double-tap = play/pause),
  long-press the video for a temporary 2x speed boost, an A-B loop
  (set A / set B / clear) in the ⋮ menu, a Favorite toggle in the ⋮ menu,
  and playback speeds from 0.25x to 4x.

Everything from 1.2 is still there: MX-style gestures (left-half brightness,
right-half volume, horizontal seek, all with pill indicators), auto-rotate
following the video's shape with Auto / Lock-landscape / Lock-portrait,
borderless edge-to-edge video, screen lock, Fit/Stretch/Crop aspect modes,
embedded audio/subtitle track pickers, a sleep timer, picture-in-picture,
and per-video resume.

## Phase status (honest)

Phase 1 above is complete and shipped in 2.0. Planned for later phases of
the premium spec, **not** in this build yet: Shorts mode, file-manager
operations (rename/delete/copy/move), external subtitle files and subtitle
styling, SMB/WebDAV/FTP and Jellyfin browsing, background/mini player,
local web share, app lock, and per-video speed/track/aspect memory. Nothing
in the app pretends these exist — there are no placeholder buttons.

## Download

Install `Vyron.apk` on any Android 7.0+ phone (enable "Install from unknown
sources" for your browser/file manager when Android asks). 2.0 installs as
an update over 1.x — same package, same signing key, your resume positions
are migrated.

## How to build

Requirements: JDK 17 and the Android SDK (platform API 36, build-tools 35/36).

```bash
# Point Gradle at your SDK (or set ANDROID_HOME):
echo "sdk.dir=/path/to/android-sdk" > local.properties

./gradlew assembleRelease
# → app/build/outputs/apk/release/app-release-unsigned.apk
```

Notes:

- The only build-time dependency is the Android Gradle Plugin 8.9.1, fetched
  from Google's Maven repo by the root `build.gradle`. The app itself has zero
  library dependencies.
- `gradle/wrapper/gradle-wrapper.properties` in this copy pins the Gradle
  8.11.1 distribution to a local zip path used on the build machine; on
  another machine, replace `distributionUrl` with
  `https\://services.gradle.org/distributions/gradle-8.11.1-bin.zip`.
- The release APK distributed with VYRON is zipaligned and signed with a
  dedicated keystore (not included in this source tree). To sign your own
  build, create a keystore with `keytool` and sign with `apksigner` from the
  SDK build-tools.

## Source layout

```
app/src/main/java/io/github/dipu69_star/vyron/
    MainActivity.java    Five-tab library: Home sections, Folders,
                         Playlists, Network (URL), Settings
    VyronDb.java         SQLite layer: play_state, playlists, URL history
    AppSettings.java     SharedPreferences-backed app settings
    PlayerActivity.java  Full-screen player: queue, gestures, repeat/
                         shuffle, A-B loop, tracks, PiP, sleep timer
    AspectVideoView.java VideoView subclass enabling the Stretch aspect mode
    VideoAdapter.java    Plain video-row adapter (folders, playlists)
    SectionAdapter.java  Home list adapter (section headers + video rows)
    Thumbs.java          Shared async thumbnail loading
    VideoItem.java       Video model + duration/size formatting
app/src/main/res/        Layouts, dark + light themes, launcher icons
```
