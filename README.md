# YREX Player — Video Player

A real native Android video player in the style of MX Player. YREX Player scans the
phone's own storage and lists every video it finds — no uploading, no accounts,
nothing leaves the device.

- **Package:** `io.github.dipu69_star.vyron`
- **Version:** 3.4 (versionCode 24) — **the app is now
  YREX Player**, with a new glossy "Y" launcher logo (all
  densities plus an adaptive icon; the artwork is kept in
  `docs/logo/`). Same package, same signing key, same repo —
  it installs as an update over every earlier build and the
  in-app update checker keeps working exactly as before.
  Also in vc24: the **bottom navigation hides while a
  folder / series / collection detail is open** and returns
  at any tab root; the **group detail header is rebuilt
  REX-style** — a plain back arrow and the group name as a
  large title, with a **Search** icon (a live filter over
  the open group's videos), a **Layout** icon whose menu
  holds the List/Grid toggle and the detail's sort field
  and direction (everything the old Sort / Order / View
  button row did) and a **Settings gear** that exits the
  detail to the Settings tab; the **resume button now also
  shows inside group details**; and the **player is rebuilt
  to the clean pill design** — a top-left pill (back +
  filename), a top-right pill (the HW/SW decoder badge,
  audio track, subtitles, ⋮), a soft grey rounded-square
  centre play button with previous/next shown only when the
  queue actually has them, a bottom-left pill (lock,
  aspect, background play, speed gauge) with a separate
  small **A-B loop pill** beside it, a bottom-right pill
  (PiP, rotate), and a **thick rounded seekbar** with a pale
  periwinkle fill and a small pill thumb, current time at
  the far left and total at the far right. Shuffle, repeat,
  zoom, the play queue and hide-controls live in the ⋮
  menu; the player settings sheet is untouched, so nothing
  was dropped — and the seekbar now glides smoothly between
  updates instead of stepping. Before it, vc23 — the
  **Network tab rebuilt clean**, REX-style: its own
  "Network" header with a settings gear, a **Stream Link**
  field whose side button pastes the clipboard while empty
  and becomes Play once there is text, saved servers and
  SMB shares unified into **one Local Network list**, Share
  over Wi-Fi as one tidy card, and a floating **"+ Add
  connection"** pill. Before it, vc22 — multi-select is redesigned
  REX-style: a clean top bar (✕ · "X / N Selected" ·
  a ⋮ menu with Select all and the single-item options), a
  small round accent check badge on the thumbnail's corner
  instead of the old checkbox squares, and a compact floating
  action bar at the bottom — Copy (now works for a whole
  selection, into a folder you pick; existing files are never
  overwritten, the system renames the copy instead), Rename
  (one file), Add to playlist, Favourite and Delete — while
  the bottom navigation steps aside. The Home resume button
  now also appears when the newest history entry points at a
  file that is gone. Seasonal modes get theme-style names —
  Snow Night, Sunset Glow, Rainy Mist, Amber Leaves, Cherry
  Petal — with the same colours and effects as before. A
  settings audit pass also fixed the app theme reaching the
  Duplicates and SMB screens, "Require audio focus" and
  "Pause on disconnect" being ignored during background
  playback, and Reset settings silently wiping saved SMB
  shares and the App-lock PIN. Before it, vc21 — the Home
  release: the
  **Folders tab is gone; Home IS the library browser now**,
  REX-style — group cards (folder glyph with an accent count
  badge, bold name, full path, "N Items" and total-size chips)
  in a list or a 2-column grid (app-bar layout toggle, persisted),
  a slim **Continue Watching** strip on top, and a floating
  **resume button** that replays the most recently played video.
  Groups are smarter than folders: a downloaded series whose
  episodes share a title (SxxExx / EP n markers, release-group
  tags and quality tokens stripped) collapses into **one series
  card** across folders and seasons, opening in episode order;
  everything else stays in its folder card with only the
  unclaimed videos counted. The old flat Home (all-videos list,
  Most Played, sections) is retired — its smart collections
  (Recently added, Large files, Duplicates) and the Shorts feed
  now live in the Playlists tab as **Auto collections**, and
  Favorites was already there. Before it, vc20: the
  app **Settings are rebuilt as category pages** (Appearance,
  Media library, Player, Gestures, Audio, Subtitle, General,
  About) and the **player screen is rebuilt flat and minimal**
  — back + fading filename + an **HW/SW decoder badge** (tap
  it to switch engines live), queue / audio / subtitles on
  top with the hamburger at the right edge just below,
  previous · play · next as plain glyphs in the centre,
  "current / total" time with plain-text speed, rotate and
  a hide-controls chevron, a thin seekbar with a round white
  thumb, and a six-icon bottom row grouped at the left
  (lock, aspect, zoom, background play, shuffle, repeat).
  Videos **fill the screen by default** (Crop; an aspect you
  pick yourself still wins), series folders open in **episode
  order** (natural name sorting), and seasonal modes grow to
  six seasons with their own particles and accent tints.
  Every setting is real — see "What's in 3.4" for the full
  list and the honest exclusions. On top of 3.3 (audio focus fix + 200% volume),
  3.2 (Video Filters in VLC mode) and 3.1, the universal-format release: a second playback engine
  (LibVLC, the VLC core) is bundled in the app, so MKV, AVI,
  FLV, 10-bit and other files the phone's own decoder cannot
  play now play inside VYRON. Plus a Music tab with a
  vinyl-style audio player, SMB shares, smart collections with
  a duplicate finder, seekbar thumbnail previews, a popup mini
  player and a cleaner, slimmer player interface with an
  optional Minimal UI mode
- **Min Android:** 7.0 (API 24) · **Target:** API 36
- **Built with:** Android framework APIs plus one bundled library —
  LibVLC 3.6.4 (the official VLC engine, `org.videolan.android:libvlc-all`),
  used only when the framework engine cannot play a file. No ExoPlayer,
  no AndroidX. The engine is why 3.1 is ~43 MB instead of ~0.3 MB.

## 📥 How to install

1. Download `Vyron.apk` from **Releases** below.
2. Open the file — the install will start.
3. **An "App scan recommended" box may appear — don't worry.**
   Google Play Protect shows this box because YREX Player is not on the Play Store;
   it appears for **every** app installed from outside the Play Store.
   👉 Tap **"Install without scanning"**, then tap **Install** — that's it!
4. No scan is needed, and the app is completely free.

> YREX Player is fully **open source** — the complete code is right here on this page.
> No ads, no account needed, and your videos never leave your device.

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

## What's in 2.1 (Phase 2)

- **Shorts mode** — Home gains a Shorts section listing the library's
  vertical (portrait) videos; it simply does not appear when there are
  none. Shorts play in a dedicated full-screen vertical player: swipe up
  for the next video, swipe down for the previous (with a slide
  transition), tap to play/pause, autoplay on open and on every switch,
  a bottom progress bar, and a right-side rail with Favorite (persisted),
  Share, file Info and a speed cycler (0.25x–4x). Play counts, positions
  and completions are recorded in the same `play_state` as the main
  player, and finished shorts loop.
- **File operations** — the long-press menu (Home sections, folder and
  playlist lists) can now Rename and Delete real files, the
  scoped-storage way: the change goes through MediaStore, and on
  Android 10+ the system's own consent dialog appears for files the app
  does not own, with the operation completing once approved. Database
  rows follow the file (moved on rename, removed on delete). "Copy to
  folder…" uses the system folder picker and copies the bytes into the
  chosen folder, registering the copy with the media scanner when it
  lands on primary storage.
- **Library view options** — a control row on Home and in folder views:
  Grid/List toggle (grid = 2 columns, big thumbnails with duration
  badges) and sorting by Name / Date added / Size / Duration with an
  ascending/descending toggle. Both choices persist and apply to All
  Videos and to folder lists alike.
- **Multi-select** — long-press an All Videos row (list or grid) to
  enter selection mode: a top action bar with the selected count,
  Playlist (add all selected), Delete (same consent flow, per file),
  Cancel, and More (the full video menu when exactly one is selected).
  Taps toggle selection; Back exits.
- **Watched state** — never-played videos carry a small NEW badge on
  their thumbnail (list and grid), and the long-press menu can Mark as
  watched / Mark as unwatched.
- **Accent color** — Settings → Accent color offers Purple, Blue or
  Cyan and genuinely re-tints the player seek-bar progress, the
  selected bottom-nav tab, primary buttons and the progress/favorite
  accents across the library; persisted and applied app-wide.

## What's in 2.2

- **New app logo** — the launcher icon is now a glassy neon play-triangle
  with sound-wave lines on a dark tile (all five densities regenerated
  from the new artwork).
- **In-app update checker** — on each app start VYRON silently asks
  GitHub for the latest release of this repo; if a newer version exists,
  a dialog shows the version and release notes with a Download button
  that opens the new APK. Settings → About gains a "Check for updates"
  row that runs the same check manually (and says so when you are
  already up to date or the check fails). No new permissions — it uses
  the INTERNET permission the Network tab already needed.

## What's in 2.3 (Phase 3)

- **External subtitle files** — the subtitle button now opens a menu
  with Off, the embedded tracks, **Load subtitle file…** (system file
  picker, .srt/.vtt/.ass/.ssa), and **Subtitle settings…**. Files are
  parsed by VYRON's own parser and rendered on a subtitle line in the
  player. SRT and WebVTT render with basic styling (italic / bold /
  underline markers); **ASS/SSA is supported as plain text only** —
  dialogue text and timing are used, but override tags, positioning,
  fonts and karaoke timing are not rendered. Text is decoded as UTF-8
  with an ISO-8859-1 fallback, so Bangla and other scripts display
  correctly.
- **Sidecar auto-load** — a subtitle file with the same name as the
  video in the same folder (`.srt`, then `.vtt`, then `.ass`/`.ssa`)
  loads automatically. A subtitle you load by hand is remembered for
  that video and reloaded next time; choosing Off is remembered too.
- **Subtitle settings** — text size (Small–Extra large), text colour
  (White / Yellow / Cyan), background (None / Translucent / Solid
  black) and a delay from −5s to +5s in 0.5s steps (positive = subtitles
  appear later). Changes apply immediately and persist.
- **Per-video memory** — the chosen embedded audio track, the subtitle
  choice (embedded track, external file, or Off) and the aspect mode
  are stored per video in the database (schema v2, migrated in place)
  and restored when the video is reopened. Embedded subtitle tracks
  render through the same subtitle line, so the styling settings apply
  to them as well.
- **Pinch zoom and pan** — pinch on the video to zoom from 1x to 3x,
  drag with one finger to pan while zoomed, double-tap (or the ⋮ menu)
  to reset. While zoomed, the brightness/volume/seek swipes are
  disabled, MX-style.
- **Frame step** — ⋮ menu → Frame step forward / back seeks by one
  frame while paused, using the video's own frame rate from its
  metadata (1/30s fallback). The step is a MediaPlayer seek, so it
  lands on the closest position the decoder can reach.

## What's in 2.4 (Phase 4)

- **FTP and WebDAV servers** — the Network tab gains a Servers
  section: add, edit and delete servers (name, type, host, port,
  base path, username, password; WebDAV also has an HTTPS toggle),
  stored in SQLite (schema v3). Tapping a server browses it —
  folders first, video files playable, other files greyed — with
  folder navigation and tap-to-retry error states. The FTP client
  (login, passive transfers, LIST browsing, SIZE, RETR with REST)
  and the WebDAV client (PROPFIND with Basic auth; PROPFIND is
  spoken over a raw socket because some HttpURLConnection
  implementations reject the method) are VYRON's own pure-Java code.
- **Network playback through a local proxy** — MediaPlayer cannot
  open ftp:// URLs or attach credentials, so remote files play
  through a loopback-only HTTP proxy on 127.0.0.1 with random-token
  URLs. Seeking works properly: the proxy honours Range requests
  (200/206/416 with Content-Range) by resuming FTP transfers with
  REST or passing Range + Authorization to the WebDAV server. The
  browsed folder's videos become the player's queue, so Previous /
  Next work, and positions are remembered per remote file.
- **Background playback + mini player** — the player's ⋮ menu gains
  "Play in background (audio only)": playback hands over to a
  foreground service at the same position, with a media
  notification (Previous / Play-Pause / Next / Close) and audio
  focus handling. While it runs, a mini player bar sits above the
  bottom navigation in the library (title, Prev / Play-Pause /
  Next / Close); tapping it reopens the full player at the current
  position and stops the service — no doubled audio. **Background
  mode is audio-only**: the picture returns when the player
  reopens. (Picture-in-picture, in the player since 1.1, remains
  the small-window video option.) New permissions, used only by
  this feature: FOREGROUND_SERVICE,
  FOREGROUND_SERVICE_MEDIA_PLAYBACK, POST_NOTIFICATIONS and
  WAKE_LOCK.
- **Per-video speed memory** — changing the speed in the player is
  now remembered for that video (schema v3) and restored when it is
  reopened; videos without a remembered speed use the global
  default from Settings.
- **Settings export / import** — Settings gains Export and Import
  rows. Export writes settings, playlists and servers to a JSON
  file via the system file picker; **server passwords are never
  exported** (the Settings row says so), so imported servers need
  their password re-entered once in the edit dialog. Import is
  additive — same-name playlists and same name/type/host servers
  are skipped — validates that the file is a VYRON backup, and
  reports exactly what was added and skipped; a bad file just
  shows an error toast.

## What's in 2.5 (Phase 5)

- **Jellyfin servers** — the Network tab's server form gains a
  Jellyfin type (address, port, optional URL prefix in Base path,
  username, password, HTTPS toggle; database schema v4). VYRON signs
  in with the standard `X-Emby-Authorization` header, caches the
  access token + user id in the servers table (never exported to
  backups, like passwords), and re-authenticates automatically when
  the server answers 401. Browsing lists the library views; a view
  opens as one flat list of its playable items (Movies, Episodes,
  Videos, recursively), Series stay folders and drill into their
  episodes, and a search box filters the list. Episode rows read
  "Series S01:E05 — Title", movies carry their year. Playback uses
  Jellyfin's direct stream URL (`/Videos/{id}/stream?static=true`)
  — Jellyfin serves Range requests itself, so no local proxy is
  involved, and the listed items form the player's queue.
- **Share over Wi-Fi (local web share)** — a Settings row (and a
  Network-tab button) opens a screen with one explicit toggle.
  While on, a foreground service serves a small web page listing
  the phone's videos (title, size, duration) and streams each one
  with full Range support, on port 8642 (or a fallback port when
  busy). The screen shows the address as text **and as a QR code**.
  **Honest security note, also shown in the app:** while sharing is
  on, anyone on the same Wi-Fi can open the page and play the
  videos — there is no password. Sharing stops when you toggle it
  off or the app is closed. The QR encoder is VYRON's own
  from-scratch pure-Java implementation (byte mode, Reed–Solomon,
  mask evaluation) — no library. It was verified on a desktop JVM
  against the independent Python `qrcode` package: 224 comparisons
  (every version 1–40 at level M, all eight masks at thirteen other
  version/level combinations, realistic and UTF-8 payloads) matched
  module for module, and auto-masked codes were decoded back by
  OpenCV's independent QR detector (6/6). New permission, used only
  by this feature: FOREGROUND_SERVICE_DATA_SYNC (Android 14+
  requires a declared foreground-service type for a transfer
  service like this).
- **App lock** — Settings → App lock sets a 4–6 digit PIN (only a
  salted, iterated SHA-256 hash is stored). With "lock on start"
  on, a lock screen gates the app on cold start and after 30+
  seconds in the background; a shorter trip away does not re-lock.
  On API 28+ devices with enrolled biometrics, the framework
  BiometricPrompt offers fingerprint/face unlock with PIN fallback
  (API 24–27 are PIN-only). The lock gates only the UI: background
  audio and an active web share keep running behind it. New
  permission: USE_BIOMETRIC.
- **Visible tabs** — Settings → Visible tabs toggles the Folders,
  Playlists and Network tabs in the bottom navigation (Home and
  Settings always stay). Applied immediately and persisted; hiding
  every optional tab still leaves a working Home/Settings nav.

## What's in 2.6 (Phase 6 — final feature phase)

- **Subtitle font import** — Subtitle settings → Font shows the
  current choice (Default or the imported font's name) and offers
  **Import font…** for a `.ttf`/`.otf` file picked through the
  system file picker. The file is copied into the app's private
  storage, so it keeps working even if the original is moved or
  deleted; it is validated by extension, by its font magic bytes,
  and by an actual platform typeface load before it is accepted —
  a bad file is rejected and the previous font stays active. The
  imported font applies immediately to the subtitle line, for
  external subtitle files and embedded timed-text tracks alike
  (both render on the same view). **Use default font** switches
  back. If the stored font file is ever missing or corrupt, the
  player quietly falls back to the default typeface.
- **Background play, fixed and automatic** — the background
  service was hardened end to end: data sources are opened with
  the service's own context (MediaStore `content://` videos no
  longer fail silently), the foreground notification is promoted
  with the correct media type, and any playback failure now
  surfaces as an on-screen message instead of the service dying
  quietly. New Settings toggle **Background play** (on by
  default): leave the player with Home or by switching apps
  while a video is playing and the audio keeps going in the
  background automatically, with a "Playing in background"
  confirmation; reopening the player picks the video back up at
  the exact position. The ⋮ menu item still starts background
  play manually.
- **Glass interface** — a frosted-glass redesign in the REX
  Player design language: a floating pill bottom bar (dark
  glass, the active tab in an accent pill with icon + label),
  Settings rebuilt as grouped rounded cards with an icon,
  title and description per row, a bold title bar with round
  search/settings actions, fully rounded pill search fields,
  and library/folder rows as soft glass cards with metadata
  chips. The glass is faked with translucent colour, gradients
  and hairline strokes only — no real-time blur anywhere — so
  scrolling stays smooth on low-end phones. Dark and Light
  themes and all three accents were updated together.
- **Season effects** — Settings → Appearance → **Season
  effects**: Auto / Winter / Summer / Off. Winter is gentle
  falling snow, Summer is slow rising embers, drawn by one
  lightweight overlay on the library screens only (never over
  video): at most 36 particles, all preallocated, animating
  only while the app is in front. Auto follows the Bangladesh
  seasons (winter November–February, summer otherwise).
- **Settings audit** — every setting in the app was traced from
  the switch that writes it to the code that reads it, and each
  one was confirmed to change real behaviour (theme, accent,
  season effects, default speed, seek duration, auto-play
  next, resume, background play, tab visibility, view/sort,
  subtitle size/colour/background/delay/font, app lock,
  update checks, backup/restore). The backup format also
  carries the newer choices (tab visibility, background play,
  season effects) from this release.
- **Regression pass** — the desktop test suites for the subtitle
  parser, the 2.4 network/proxy code and the 2.5 additions
  (PIN lock, web share, Jellyfin, QR) were re-run against the 2.6
  sources, and the database migration chain v1 → v4 was
  re-verified by simulation (2.6 changes no schema).

## What's in 2.7 (player fix release)

- **Player bars removed** — the translucent gradient panels behind
  the player's top title bar and bottom control area are gone. The
  title, buttons, seek bar and time labels now float directly over
  the video; the title, speed label and time labels carry a soft
  text shadow so they stay readable on bright scenes. Nothing else
  changed: same controls, same positions, same auto-hide and
  gesture behaviour as 2.6.
- **Background play button in the top bar** — background play now
  has its own icon button next to the audio-track and subtitle
  buttons, so it no longer has to be hunted down in the ⋮ menu.
  It performs exactly the same handoff as the menu item (which is
  still there): pause, hand the queue and position to the
  background service, and keep listening with notification and
  mini-player controls.
- **Breathing title** — the "VYRON" title in the home screen's app
  bar gently breathes: its alpha eases down to 0.55 and back over
  a slow cycle. It is a single lightweight animator that runs
  only while the home screen is in front of you and stops the
  moment you leave it, so it costs no battery in the background.

## What's in 2.8 (title animation fix)

- **Breathing title, now unmistakable** — 2.7 added a gentle fade
  to the "VYRON" home title (alpha easing to 0.55 over 2.4 s).
  The 2.7 wiring was audited for this release and was correct —
  the animator targeted the real title view, started on resume
  and stopped on pause — but the effect itself was too subtle
  to notice. 2.8 keeps the same single lightweight AnimatorSet
  discipline (created once, runs only while the home screen is
  resumed, restores full alpha and scale when stopped) and makes
  the breath impossible to miss: alpha now eases 1.0 → 0.30
  while the title gently grows 1.0 → 1.08 from its left edge,
  1.6 s each way — a clear, calm pulse, not a blink. Nothing
  else changed from 2.7.

## What's in 2.9 (the player upgrade)

Modelled on screenshots of an mpv-based player, rebuilt honestly
on VYRON's framework engine — every switch below changes real
behaviour; there are no decorative toggles.

- **Round glass buttons + title pill** — every player icon button
  (top row, button row, transport row) now sits in its own round
  glass circle (translucent fill + hairline ring), and the title
  sits in a glass pill next to the back button. Still no
  full-width bars — the 2.7 look, refined.
- **In-player settings sheet** — a glass bottom sheet (⋮ menu →
  "Player settings…") with four tabs, reference-style pill toggles
  (✓ on / ✕ off), and every setting persisted and included in
  the settings export/import:
  - **Controls** — show/hide the previous/next buttons and the
    top-bar background-play button; Sleep timer and Media info
    shortcuts.
  - **Gestures** — brightness / volume / horizontal-seek / pinch
    switches gate the matching gesture code; reverse left/right
    double-tap; single-tap seek for the sides and single-tap
    play/pause for the centre (controls then live on a tap near
    the top edge); prevent-seeking-on-accidental-taps (only the
    seek bar seeks); subtitle swipe-seek; subtitle dragging.
  - **Interaction** — autoplay next (the same switch as the
    Settings tab), save-position-on-quit (wins inside the
    player), show seekbar when seeking, show seek time, circular
    double-tap seek + ripple, precise seeking (Android 8+:
    `SEEK_CLOSEST_SYNC`), keep-screen-on-when-paused, and auto
    Picture-in-Picture on leaving while playing.
  - **Aesthetics** — glass seek-bar background, white progress
    bar, bouncy indicator animations, controls tinted with the
    accent colour, and "Player always dark mode" (off + Light
    app theme = dark-on-light glass controls).
- **Circular double-tap seek overlay** — a double-tap seek draws
  an expanding, fading circle at the tap point with "±10s" and
  the target time under it. Two cheap paints, ~600 ms, no
  per-frame allocation, never intercepts touches.
- **Subtitle swipe-seek** — with an external subtitle file
  loaded, a sideways swipe starting in the top or bottom edge
  band jumps to the previous/next cue start and shows the cue
  time. (Embedded tracks expose no cue list to the app, so this
  is external-files only. A band swipe with no external file
  falls back to the normal seek instead of being a dead end.)
- **Drag subtitle to reposition** — drag the subtitle line up or
  down; the offset (a percent of the player height) persists and
  is applied by the renderer for both external and embedded
  subtitles.
- **Media info** — ⋮ menu → "Media info" (and a Controls-tab
  row): file name, resolution, duration, size, video/audio
  codec, frame rate and bitrate, read live from
  MediaExtractor / MediaMetadataRetriever.
- **Deliberately not included** (mpv-engine features that
  framework MediaPlayer cannot do; nothing in the UI pretends
  otherwise): video **Filters**, mpv **OSD text / statistics
  pages** (Media info above is the honest equivalent of the
  statistics page), and **decoder switching** (the reference's
  "HW+" toggle — MediaPlayer exposes no decoder choice). The
  reference's "Hide player OSD text" row is likewise absent:
  VYRON has no mpv OSD text to hide.

## What's in 3.0 (premium glassmorphism player redesign)

A look-and-layout release: the playback engine, every feature and
every 2.9 switch are exactly as before — only the player's
interface was redesigned, following Md's concept mockup.

- **Compact top toolbar** — every button is a 48dp touch target
  wearing a ~40dp glass disc. The filename sits in a **glass
  pill** with a camcorder glyph and a chevron; long names fade
  out at the edge (fading-edge truncation) instead of ending in
  a hard "…". **Tapping the pill opens Media info.** Exactly
  four circles on the right: audio track, subtitles, **PiP**
  (moved up from the bottom row) and the ⋮ menu.
- **Centre control cluster** — previous · rewind · **large
  play/pause** · forward · next, all dark glass circles. The
  play button carries an **accent-coloured glowing ring** with
  a soft halo behind it that gently pulses while the controls
  are visible (and stops the moment they hide). The transport
  row that used to sit at the bottom is gone — these buttons
  live only here, and the Controls-tab "Show previous/next
  buttons" switch gates them in their new home.
- **Slim bottom row** — a smaller lock disc, the aspect-ratio
  button and the **speed pill** ("1.0× ⌄") on the left;
  **background play** (moved from the top bar, same Controls-tab
  gate) and a surfaced **repeat button** (icon reflects
  Off / All / One; same cycle action as the menu item) plus
  rotate on the right.
- **Slimmer seekbar** — a 2dp track, time labels inline at both
  ends, and the thumb is now a **glowing accent dot**. The
  progress and thumb follow the accent colour, and the
  **factory-default accent is now Purple** (the mockup's
  violet); Blue and Cyan remain in Settings, and anyone who
  already picked a colour keeps theirs.
- **One glass recipe everywhere** — translucent fill + 1dp
  hairline stroke + rounded shapes for every circle, pill and
  the settings sheet, in dark and light skins. The Aesthetics
  tab gains **Glass intensity (Soft / Medium / Strong)**, which
  scales the fill and stroke alphas of the whole set; Medium is
  the 2.9 look. It is stored with the other player settings and
  included in backup export/import (older backups import fine).
- **Motion** — the controls now **fade in/out (~180ms)** instead
  of flipping visibility; auto-hide timing is unchanged.
- **An honest note on blur** — true backdrop blur needs the
  window compositor. The in-player **settings sheet is a Dialog
  window, so on Android 12+ it gets a real blur-behind** (radius
  24) over the video. The floating controls, however, are views
  inside the player's own window, drawn over a SurfaceView —
  framework APIs offer no way to blur what is behind them, so
  there the premium glass look is layered translucency, exactly
  as in 2.9, now with the intensity control above. Nothing in
  the UI claims otherwise.

## What's in 3.1 (the universal-format release)

- **Two playback engines** — the framework engine stays the default
  (light, fast, hardware-decoded). The bundled **LibVLC engine**
  (VLC's core, FFmpeg-based) takes over automatically when a file
  cannot play on the framework engine: a pre-flight check reads the
  container and codec (AVI / FLV / ASF / APE and inconclusive MKV
  start on VLC directly; an AVC High-10 profile counts as
  unsupported), and if framework playback still fails, the player
  switches engines mid-open at the same position. The Android
  system "Can't play this video." dialog can never appear. The
  ⋮ menu also gains **Play with VLC engine** to force the VLC
  engine for any file. Every player control works in VLC mode:
  seek, speed, audio/subtitle tracks, aspect, A-B loop, PiP,
  background play, resume memory, sleep timer.
- **All formats** — MP4, MOV, MKV, FLV, AVI, 3GP video and M4A,
  WAV, MP3, APE, FLAC audio all play (framework first, VLC engine
  for whatever the phone itself cannot decode, including 10-bit
  and 4K/HDR files, hardware permitting). A **Hardware decoding**
  setting (Auto / On / Off) controls the VLC engine's decoder
  preference.
- **Subtitles, completed** — in VLC mode, embedded subtitle tracks
  (including **ASS/SSA with their real styling**, rendered by the
  engine) are listed live in the CC picker with an Off choice;
  external subtitle files load the same way as before (`:sub-file`
  under the hood) and are remembered per video. Subtitle **delay**
  (−5…+5 s) now works in both engines, and subtitle **size and
  colour** also apply in VLC mode (via the engine's text renderer).
  Subtitle **gestures** on VYRON's own subtitle line: drag up/down
  to move it, swipe sideways to shift the delay ±0.5 s, pinch to
  resize the text. One honest limit: subtitle *position* is set by
  the VLC engine itself in VLC mode, so the position control
  applies to the framework renderer only — it is not offered where
  it cannot work.
- **Audio delay** — a −2…+2 s adjustment (0.1 s steps) in the
  player settings, VLC mode (the framework exposes no such API).
- **Seekbar preview** — scrubbing the seek bar shows a thumbnail
  of the frame at that position with its time, fetched in the
  background; files whose frames cannot be extracted simply show
  no bubble.
- **Music tab** — a sixth tab listing the phone's audio (MediaStore,
  no format filter: MP3, FLAC, APE, WAV, M4A…). Audio opens in a
  **vinyl player**: a rotating disc (the song's embedded cover art
  as the label when present) that spins while playing, with
  title/artist, the full player controls, a **lyrics** panel
  (a same-name `.lrc`/`.txt` file beside the song; timed lines
  highlight and auto-scroll) and an **equalizer** that works in
  both engines (framework `audiofx` and the VLC engine's own
  equalizer). New permission, used only by this tab:
  READ_MEDIA_AUDIO.
- **Popup player** — ⋮ menu → "Popup player" shrinks framework
  playback into a small draggable floating window over the
  library (play/pause, expand back to the full player at the
  exact position, close). In VLC mode the same entry uses
  system Picture-in-Picture.
- **Smart collections & duplicates** — the Folders tab gains
  Recently added and Large files (>500 MB) collections, and a
  **Duplicates** screen grouping videos by size + duration (or
  name + size) with the reclaimable space per group and
  multi-select delete through the usual consent flow.
- **SMB shares** — the Network tab can add SMB locations (host,
  share/path, optional user/password/domain) and browse and play
  them through the VLC engine, which carries SMB support
  (smb2/libdsm verified inside the bundled library). Credentials
  live only in app preferences and are never exported.
- **Cleaner player UI** — the 3.0 chrome is slimmed throughout
  (smaller glass circles, lighter fills, tighter spacing), and a
  **Minimal player UI** toggle in the player settings reduces the
  on-screen controls to the essentials (title + ⋮, rewind / play /
  forward, seekbar + lock + speed); everything else stays one tap
  away in the ⋮ menu, which gained Audio track / Subtitles / PiP
  entries so Minimal mode loses nothing. When the controls hide,
  the screen is 100% video, as before.
- **Gesture additions** — vertical swipe in the **middle third**
  now adjusts playback speed (left third brightness and right
  third volume unchanged); the long-press 2× boost was verified
  and kept.
- **File-operations audit** — long-press multi-select now works in
  folder and collection views too (it previously opened only the
  item menu there), the list adapter renders selection state, a
  Select-all button was added, and a wrong-queue bug in the
  folders selection bar was fixed.
- **Video Filters arrived in 3.2** — brightness / contrast /
  saturation sliders in the player settings (VLC mode), driven
  through the VLC engine's built-in adjust filter. (In 3.1 they
  were deliberately not included: LibVLC's Android Java API
  exposes no video-adjust controls, and there was no Filters UI
  rather than a fake one. The filter module itself turned out
  to be compiled into the engine and reachable through media
  options — see the 3.2 section.) The brightness gesture remains
  window brightness, as in every previous version.

## What's in 3.2 (video filters)

A single-feature release on top of 3.1 — everything else is
unchanged.

- **Video filters (VLC mode)** — the player settings sheet gains
  a **Video filters** row beside Audio delay (shown only in VLC
  mode, like the delay). It opens brightness / contrast /
  saturation sliders, displayed as percents of the neutral
  value: brightness and contrast run 0–200%, saturation
  0–300%, and 100% is untouched. A Reset button returns all
  three to 100%.
- **How it works** — LibVLC's Java API exposes no video-adjust
  calls, but the engine's **adjust** video filter is compiled
  into the bundled library (verified in the binary), so VYRON
  drives it through media options (`:video-filter=adjust` plus
  `:brightness=` / `:contrast=` / `:saturation=` for each value
  that leaves 100%). At all-default values no filter is added
  to the chain at all.
- **Live application** — values persist per-app; releasing a
  slider while a video plays reloads the media at the current
  position (the same mechanism as the subtitle style change),
  so the new picture is visible immediately. While paused, the
  values apply to the next VLC media.
- **Framework mode** — the framework engine has no equivalent
  filter, so the row simply does not appear there; nothing is
  faked.

## What's in 3.3 (audio: no-sound fix + 200% volume)

- **No sound on open — fixed.** A full audit of the audio path
  found the player's real defect: it never requested **audio
  focus** (the background service did; the player itself did
  not), so nothing coordinated its audio with the rest of the
  device. The player now requests audio focus when playback
  starts, pauses on a permanent or transient loss, resumes
  after a transient loss it interrupted, and releases focus
  when it hands playback to the background service or closes.
  The audit also hardened **remembered audio tracks**: a saved
  track index is now re-applied only when it still names an
  audio track in the current file's track list, so a stale
  index (a remuxed file, a restored backup) can no longer be
  selected blind. Everything else on the path checked out and
  is unchanged: the VLC engine sets no muting options and
  auto-selects its default audio track, the equalizer is flat
  and off by default in both engines, the audio/subtitle
  delays default to 0, playback starts at the system volume,
  and the bundled engine decodes AC3 / EAC3 / DTS / AAC / MP3 /
  Opus / FLAC / Vorbis (FFmpeg avcodec plus native modules).
- **Volume to 200%.** The right-third volume swipe now sweeps
  **0–200%** and the pill shows the percent (e.g. "150%").
  0–100% is the system media stream, exactly as before. Above
  100% the stream stays at max and the engine adds gain: the
  framework engine uses a **LoudnessEnhancer** on the player's
  audio session (up to +600 mB at 200% ≈ ×2 amplitude, created
  only while boosted and released with the player), and the
  VLC engine uses its own volume up to 125 plus its equalizer
  **preamp** for the remainder (at 200%: ×1.25 × +4.08 dB ≈
  ×2.0) — the preamp is independent of the EQ band gains, so a
  custom equalizer curve is untouched. The chosen percent is
  remembered per-app and restored on the next open. Hardware
  volume keys are unchanged: they drive the system stream (the
  0–100% part).

## What's in 3.4 (settings pages + flat player redesign)

- **Settings are category pages now.** The Settings tab opens
  an index — Appearance, Media library, Player, Gestures,
  Audio, Subtitle, General, About — and each category is a
  full page with its own rows. The old single scrolling list
  is gone. Every pre-3.4 setting still exists and keeps its
  saved value; the in-player quick settings sheet is unchanged
  and still handles delays, filters, EQ and tracks.
- **Appearance.** Theme is now **System default / Light /
  Dark** (System follows the phone's night mode; the player
  itself stays dark over video), plus a **High contrast dark
  theme** (pure-black surfaces) and **Dynamic color** on
  Android 12+ (accent from the wallpaper palette). The accent
  picker and Glass intensity stay, joined by **Seasonal mode**
  (below) and the Home tabs toggles.
- **Seasonal mode** grows out of the old Season effects:
  Auto / Summer / Monsoon (Rainy) / Autumn / Winter / Spring /
  Off. Each season brings its own library-screen particles —
  snow, rising embers, **rain streaks**, **falling leaves**,
  **drifting petals** — and its own **accent tint applied
  app-wide** (icy blue, amber, teal, rust, fresh green),
  which overrides the manual accent while a season is in
  force. Auto follows the Bangladesh six-season calendar
  (Summer mid-Apr–mid-Jun, Monsoon mid-Jun–mid-Aug, Autumn
  mid-Aug–mid-Dec incl. Late Autumn, Winter mid-Dec–mid-Feb,
  Spring mid-Feb–mid-Apr). Particles never appear over video.
- **Media library.** *Mark last played media* (a LAST PLAYED
  badge on the most recent video), *Mark newly added as new*
  (the NEW badge is now date-based: added within N days,
  0 = off), **Manage folders** (exclude folders from the
  library scan), **Watch history** and **Network watch
  history** switches, and **Thumbnail generation** (Beginning
  10% / Middle 50% — the frame VYRON grabs itself when a
  video has no system thumbnail).
- **Player.** Controller timeout (1–10 s), Resume always /
  Never, Default playback speed (0.5–2.0), Autoplay next,
  Picture-in-Picture on Home, Background play, **Remember
  brightness level**, **Remember selections** (the per-video
  audio/subtitle/aspect memory's master switch), Screen
  orientation (the player's starting orientation), Hardware
  decoding, Minimal player UI.
- **Gestures.** The seek / brightness / volume swipes each
  get a **sensitivity slider** (0.25–1.5; 0.50 is the classic
  feel) next to their existing switches; pinch **Zoom** and
  **Pan** toggles; a **Double-tap action** choice (Seek /
  Play-Pause / Disabled); the **Long-press** 2× boost toggle;
  and the Seek increment as a 5–60 s slider.
- **Audio.** **Preferred audio language** (auto-selects the
  matching track at playback start, both engines), Require
  audio focus, **Pause on disconnect** (headphones unplugged
  / Bluetooth drop), System volume panel, and a **Volume
  boost** switch for the 200% range from 3.3 (off caps the
  volume gesture at 100%).
- **Subtitle.** **Preferred subtitle language** (same
  auto-select), **Subtitle text encoding** for the subtitle
  files VYRON reads itself (the VLC engine detects encoding
  on its own), a **System caption style** shortcut (opens
  Android's captioning preferences), the subtitle font picker
  (the 2.6 import, now also here), **Bold subtitle text**,
  Subtitle text size, **Subtitle background**, **Embedded
  styles** (off renders styled subtitles as plain text —
  in VLC mode VYRON switches to VLC's plain text renderer),
  and Reset subtitle position.
- **General / About.** Export / Import settings (the backup
  now also carries the 3.4 settings), **Reset settings**,
  App lock, Share over Wi-Fi, Clear playback history, Check
  for updates; About shows version, package, the playback
  engines (MediaPlayer · LibVLC 3.6.4) and the source link.
- **The player screen is flat — 100% the reference layout
  (vc20).** Every control floats directly over the video
  with **no background at all** — no bands, no centre pill,
  no accent tint (the text carries a drop shadow instead);
  glass survives only in the in-player sheet and the
  optional glass seekbar, per the panel settings. Top bar:
  back, the filename (tap = Media info), the **decoder
  badge** — HW or SW for the decode path actually running;
  tapping it opens a menu with the three real choices
  (Framework engine / VLC hardware / VLC software) and
  switches live at the current position — then Queue,
  Audio track and Subtitles (a caption-box glyph). The
  hamburger menu (the old ⋮ menu, PiP included) sits at
  the right edge just below the top bar. Centre: previous
  · big play/pause · next as plain white glyphs. Double-tap
  seek stays, using the seek increment. Above the seekbar:
  "00:01 / 25:40" combined time, speed as plain text
  (tap = picker), a rotate button and an edge chevron that
  fades the controls out. The seekbar is a thin line with a
  round white thumb and keeps its thumbnail-preview bubble.
  Bottom row, six grouped at the left: Lock, Aspect, Zoom
  (100→125→150→200% presets), Background play, Shuffle,
  Repeat. Minimal UI now hides the top-right icon group and
  the bottom row, leaving filename, centre, time and
  seekbar.
- **Videos fill the screen.** The default aspect is now
  **Crop**: a video fills the display, centre-cropping the
  overflow, instead of opening with black side bars. Only an
  aspect you explicitly picked for a video (the Aspect
  button stores it per video) overrides the default — a
  video you chose Fit or Stretch for still opens that way,
  and the Aspect button still cycles all three modes.
- **Episodes line up in order.** Name ordering is now
  **natural (numeric-aware)**: embedded numbers compare by
  value, so E2 comes before E10 — in the Home name sort,
  search results, network browsing and folder names. The
  **folder view has its own sort setting** whose default is
  Name ascending, so a series folder opens already lined up
  E01, E02, E03…; its Sort/Order controls work exactly like
  Home's (Date / Size / Duration stay available), and Home
  keeps its own separate choice. Smart collections keep
  their defining order and playlists keep the order you
  arranged, as before.
- **Settings audit fix.** The High contrast dark theme now
  also applies on the lock, Wi-Fi share and server-browsing
  screens (it previously reached only the main screen).
- **Honest exclusions.** There is **no "Tunneled playback"
  setting**: neither the framework engine nor LibVLC's
  Android API exposes tunneled playback, so the row does not
  exist rather than pretend. There is **no "Delete thumbnail
  cache" row**: VYRON keeps no on-disk thumbnail cache (its
  self-generated frames live in memory only), so there is
  nothing to delete. Subtitle encoding applies only where
  VYRON parses the file itself — the VLC engine always
  detects encoding itself, and the row says so. Bold and
  background style plain subtitles in VLC mode; styled ASS
  subtitles keep their own look there unless Embedded styles
  is off.

## Phase status (honest) — updated for 3.2

All six phases are complete and shipped: 2.0 (architecture, five
tabs, library, full player), 2.1 (playlists, Shorts, file
operations, themes), 2.2 (new logo, update checker), 2.3 (subtitle
engine, per-video track/aspect memory, pinch zoom, frame
stepping), 2.4 (FTP/WebDAV with proxied playback, background
audio with mini player, per-video speed memory, settings
export/import), 2.5 (Jellyfin, local web share, app lock, tab
visibility) and 2.6 (subtitle font import, background-play fix
with automatic handoff, the glass interface, season effects
and a full settings audit).

3.1 then resolved the three items that earlier versions had to
leave out, by bundling the official LibVLC engine:

- **SMB/CIFS browsing** — present since 3.1 through the VLC
  engine's own SMB support (see the 3.1 section). The framework
  still has no SMB client; FTP, WebDAV and Jellyfin remain as
  before.
- **A universal playback engine** — libmpv itself is still not
  used, but the bundled LibVLC engine covers the same ground:
  any format the framework engine cannot play is played by the
  VLC engine inside VYRON (see the 3.1 section).
- **ASS/SSA subtitle styling** — since 3.1, ASS/SSA subtitles
  render with their real styling in VLC mode. On the framework
  engine they are still shown as plain text (timing and text
  real; styling not rendered), as documented in the 2.3 section.

3.2 then closed the last gap: **video Filters** are present in
VLC mode (brightness / contrast / saturation sliders in the
player settings), applied through the engine's built-in adjust
filter via media options — LibVLC's Java API still exposes no
video-adjust controls, but the filter module is compiled into
the bundled library (verified in the binary) and honours the
options. The framework engine has no equivalent, so the
controls appear only in VLC mode.

## Download

Install `Vyron.apk` on any Android 7.0+ phone (enable "Install from unknown
sources" for your browser/file manager when Android asks). 3.4 installs as
an update over 1.x / 2.0 / 2.1 / 2.2 / 2.3 / 2.4 / 2.5 / 2.6 / 2.7 / 2.8 / 2.9 / 3.0 / 3.1 / 3.2 / 3.3 — same package, same
signing key, your resume positions are migrated and the database upgrades
itself in place (schema v4, unchanged since 2.5). Note the 3.1 APK is
~43 MB (the bundled VLC engine); earlier versions were ~0.3 MB.
From 3.1 the APK is distributed **only via Releases**: at ~43 MB it
exceeds GitHub's 25 MB web-upload limit for files stored in the repo
itself, so there is no longer a copy of `Vyron.apk` in the repo root.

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
  from Google's Maven repo by the root `build.gradle`. The app's one library
  dependency is LibVLC 3.6.4 (`org.videolan.android:libvlc-all` from Maven
  Central). The distributed APK is actually produced by a manual
  aapt2 / javac / d8 pipeline that places LibVLC's `classes.jar` and its
  native libraries (arm64-v8a + armeabi-v7a) into the APK; the AAR itself
  is not part of this source tree.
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
                         Playlists, Network (URL + servers incl.
                         Jellyfin, share entry point), Settings (incl.
                         backup export/import, app lock, visible
                         tabs), mini player
    VyronDb.java         SQLite layer (schema v4): play_state,
                         playlists, URL history, saved servers
                         (FTP / WebDAV / Jellyfin + token cache)
    AppSettings.java     SharedPreferences-backed app settings
    SettingsPages.java   The Settings tab's category pages (3.4)
    NaturalSort.java     Numeric-aware name ordering ("E2" < "E10")
    PlayerActivity.java  Full-screen player: queue, gestures, repeat/
                         shuffle, A-B loop, tracks, PiP, sleep timer,
                         external subtitles, pinch zoom, frame step,
                         background-play handoff
    Subtitles.java       External subtitle parser: SRT, WebVTT, ASS/SSA
                         (plain text), UTF-8/Latin-1 decoding
    FtpClient.java       Pure-Java FTP client: login, PASV, LIST,
                         SIZE, RETR with REST resume
    FtpListParser.java   FTP LIST parser (Unix + DOS formats)
    WebDavClient.java    WebDAV client: PROPFIND browsing over a raw
                         socket (Basic auth), ranged GETs for playback
    WebDavParser.java    PROPFIND multistatus XML parser
    StreamProxy.java     Loopback HTTP proxy: serves registered
                         remote files to MediaPlayer with Range support
    ProxyUpstreams.java  FTP / WebDAV upstreams for the proxy
    ServerBrowseActivity.java  Folder browser for saved servers
    ServerSource.java    Saved server -> client / upstream / play key
    PlaybackService.java Background audio: foreground service, media
                         notification, mini-player session state
    JellyfinClient.java  Jellyfin API client: sign-in (token cache +
                         401 re-auth), views/items browsing, direct
                         stream URLs (org.json, pure Java)
    ShareServer.java     Web-share HTTP core: video listing page +
                         Range streaming (pure Java, stream-level)
    ShareService.java    Web-share foreground service: LAN socket,
                         MediaStore catalog, notification with Stop
    ShareActivity.java   Web-share screen: toggle, URL text + QR,
                         same-Wi-Fi warning
    QrCode.java          From-scratch QR encoder (byte mode, all
                         versions/levels, Reed–Solomon, mask penalty
                         evaluation) — verified against the Python
                         `qrcode` package, module for module
    AppLock.java         App-lock state: cold-start gate, 30 s
                         background grace, process-level statics
    VyronApp.java        Application class driving the app lock via
                         activity lifecycle callbacks
    LockActivity.java    Lock screen: PIN entry + framework
                         BiometricPrompt unlock (API 28+)
    PinLock.java         Salted iterated SHA-256 PIN hashing
                         (pure Java)
    BackupJson.java      Settings/playlists/servers export + import
                         (server passwords are never exported)
    NetEntry.java / NetFiles.java / NetSockets.java
                         Remote-listing model, file helpers, and the
                         socket factory the network clients share
    ShortsActivity.java  Shorts feed: vertical playback, swipe navigation,
                         favorite/share/info/speed rail
    ScopedOps.java       Android 10+ MediaStore consent (rename/delete)
    AspectVideoView.java VideoView subclass enabling the Stretch aspect mode
    VlcEngine.java       LibVLC engine wrapper (3.1): lazy instance,
                         media setup, track lists, subtitle/audio
                         delays, equalizer, hardware-decoding options
    UnsupportedPlayback.java  Pre-flight container/codec check that
                         routes each file to the right engine (3.1)
    SmbActivity.java     SMB share browser over the VLC engine (3.1)
    DuplicatesActivity.java  Duplicate-video finder and cleanup (3.1)
    VinylView.java       Rotating vinyl-disc view for audio play (3.1)
    AudioItem.java       Audio model for the Music tab (3.1)
    PopupSession.java    Session holder for the popup mini player (3.1)
    VideoAdapter.java    Plain video-row adapter (folders, playlists)
    GridAdapter.java     Grid-cell adapter (Home/folder grid views)
    SectionAdapter.java  Home list adapter (section headers + video rows)
    Thumbs.java          Shared async thumbnail loading
    VideoItem.java       Video model + duration/size formatting
app/src/main/res/        Layouts, dark + light themes, launcher icons
```
