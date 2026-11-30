# VYRON — Video Player

A real native Android video player in the style of MX Player. VYRON scans the
phone's own storage and lists every video it finds — no uploading, no accounts,
nothing leaves the device.

- **Package:** `io.github.dipu69_star.vyron`
- **Version:** 1.2 (versionCode 3)
- **Min Android:** 7.0 (API 24) · **Target:** API 36
- **Built with:** Android framework APIs only — no ExoPlayer, no AndroidX, no
  third-party libraries at all.

## Features

- **Full device library** — every video from MediaStore, newest first, in a
  clean flat list: rounded-corner thumbnail, title, and one meta line
  (duration • size • resolution) with a hairline divider between rows.
- **Live search** — filter the library by title as you type.
- **Resume playback** — partially watched videos show a slim progress bar in
  the list and continue where you left off (positions are stored on-device in
  SharedPreferences and cleared when a video finishes).
- **Auto-rotate, MX-style** — the player follows the video's own shape: a
  landscape video rotates playback to landscape (and follows the sensor
  between the two landscape directions), a portrait video stays portrait.
  The rotate control cycles Auto → Lock landscape → Lock portrait.
- **Custom player controls** — auto-hiding overlay with play/pause (bottom row
  and a big centre button), slim seek bar with current/total time, −10s / +10s
  skip, playback speed (0.5× / 1× / 1.25× / 1.5× / 2×), video title and back
  button; immersive full-screen, screen stays on while playing. The video
  area is borderless edge-to-edge black; the top and bottom controls float
  over soft black gradients instead of solid bars.
- **Sleep timer** — from the player's ⋮ menu: Off / 10 / 20 / 30 / 60 minutes;
  when it fires, playback pauses and the player closes.
- **MX Player-style touch gestures** — vertical swipe on the left half of the
  video adjusts window brightness, vertical swipe on the right half adjusts
  volume, both with a pill indicator (icon, vertical level bar, percentage);
  horizontal swipe seeks, showing the target time and +/− delta. A plain tap
  still toggles the controls.
- **Screen lock** — lock button hides every control; only a small lock icon
  appears on tap until you unlock, so stray touches can't disturb playback.
- **Aspect ratio modes** — Fit / Stretch / Crop cycle, using the real video
  dimensions (Crop scales the surface past the screen edges, Stretch uses a
  VideoView subclass that can ignore the source aspect ratio).
- **Audio & subtitle track pickers** — lists the file's embedded audio and
  timed-text tracks via `MediaPlayer.getTrackInfo()` and switches with
  `selectTrack()`; subtitles can be turned off. (External subtitle files are
  not loaded.)
- **Picture-in-picture** — PiP button (Android 8+) keeps the video playing in
  a floating window; playback is not paused when entering PiP.
- **Runtime permission** — asks for video access on first launch
  (`READ_MEDIA_VIDEO` on Android 13+, `READ_EXTERNAL_STORAGE` up to
  Android 12L) with a friendly grant screen if denied.
- Dark teal MX Player-style interface and the neon play-button launcher icon.

## Download

Install `Vyron.apk` on any Android 7.0+ phone (enable "Install from unknown
sources" for your browser/file manager when Android asks).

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
    MainActivity.java    Library screen: permission flow, MediaStore query, search
    VideoAdapter.java    List adapter: thumbnails, metadata, watched-progress bars
    PlayerActivity.java  Full-screen player: gestures, lock, aspect, tracks, PiP
    AspectVideoView.java VideoView subclass enabling the Stretch aspect mode
    VideoItem.java       Video model + duration/size formatting
app/src/main/res/        Layouts, dark theme, launcher icons (5 densities)
```
