# VYRON — Video Player

A real native Android video player in the style of MX Player. VYRON scans the
phone's own storage and lists every video it finds — no uploading, no accounts,
nothing leaves the device.

- **Package:** `io.github.dipu69_star.vyron`
- **Version:** 1.0 (versionCode 1)
- **Min Android:** 7.0 (API 24) · **Target:** API 36
- **Built with:** Android framework APIs only — no ExoPlayer, no AndroidX, no
  third-party libraries at all.

## Features

- **Full device library** — every video from MediaStore, newest first, with
  thumbnail, title, duration, file size and resolution.
- **Live search** — filter the library by title as you type.
- **Resume playback** — partially watched videos show a slim progress bar in
  the list and continue where you left off (positions are stored on-device in
  SharedPreferences and cleared when a video finishes).
- **Custom player controls** — auto-hiding overlay with play/pause, seek bar
  with current/total time, −10s / +10s skip, playback speed
  (0.5× / 1× / 1.25× / 1.5× / 2×), orientation toggle, video title and back
  button; immersive full-screen, screen stays on while playing.
- **Runtime permission** — asks for video access on first launch
  (`READ_MEDIA_VIDEO` on Android 13+, `READ_EXTERNAL_STORAGE` up to
  Android 12L) with a friendly grant screen if denied.
- Dark teal MX Player-style interface and a matching launcher icon.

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
    PlayerActivity.java  Full-screen player with custom control overlay
    VideoItem.java       Video model + duration/size formatting
app/src/main/res/        Layouts, dark theme, launcher icons (5 densities)
```
