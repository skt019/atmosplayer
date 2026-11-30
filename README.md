# AtmosPlay

**AtmosPlay** is a lightweight, plain-Java Android video & music player featuring an integrated **Dolby Atmos 7.1** virtual surround audio engine, **7.1 Speaker Setup**, folder & playlist management, in-app media deletion, customizable themes, and **Zero Background Battery Saver**.

- **Package:** `com.buddyapps.atmosplayer`
- **Current Version:** `v3.6` (`versionCode 17`)
- **Min SDK:** Android 8.0 (API 26) | **Target SDK:** API 36
- **Developer:** Santosh Thakur (`skt019@gmail.com`)

---

## Download APK

- **Latest Release:** [Releases Page](https://github.com/skt019/atmosplayer/releases/latest)
- **Direct APK Download:** [AtmosPlay-v3.6.apk](https://github.com/skt019/atmosplayer/releases/latest/download/AtmosPlay-v3.6.apk)

---

## Features

- **Media Library Hub (`MainActivity`):**
  - Tabs for **Recent** (All, Downloads, 7 Days, Today), **Folders**, **Music**, **Playlists** (smart + custom playlists), and **All Videos**.
  - Live search across videos, music, and folders, plus sorting by date, name, size, and duration.
  - Scoped-storage safe **Delete from Device** in item menus and bulk **Delete Videos or Music** manager in Settings.
- **Full-Featured Player (`PlayerActivity`):**
  - Hardware-accelerated video playback and dedicated music artwork player card.
  - Gesture controls for brightness & volume swipes, double-tap seek, playback speed (`0.75x`–`2.0x`), aspect ratio (`Auto Fit`, `Fill`, `16:9`, `4:3`), orientation modes, audio track selection, and resume playback.
- **Dolby Atmos 7.1 Studio (`DolbyAudioEngine` & `DolbyDialogHelper`):**
  - Profiles: `Dynamic`, `Movie`, `Music`, `Voice`, `Custom`.
  - **Dolby Atmos 7.1 Surround** + **7.1 Speaker Setup** with interactive soundstage diagram and per-channel level controls (`FL`, `FR`, `C`, `LFE`, `SL`, `SR`, `RL`, `RR`) and speaker presets (`Cinema 7.1`, `Home Theater`, `Headphones 3D`, `Phone Stereo`, `Custom`).
  - Night Mode (Volume Leveler), Spatial Surround, Deep Bass Boost, Dialogue Clarity, Volume Boost (`100%`–`150%`), 3D Room Acoustics (Reverb), and 5-Band Equalizer.
- **Themes & Battery Saving (`SettingsActivity` & `SettingsStore`):**
  - 5 built-in themes: `Midnight Dark`, `AMOLED Black`, `Ocean Blue`, `Royal Purple`, `Light Clean`.
  - **Zero Background Battery Saver** (enabled by default): pauses playback, stops progress/clock timers, clears keep-screen-on flags, pauses thumbnail worker threads, and releases audio DSP effects whenever the app goes to the background.

---

## Screenshots

| Recent Videos Hub | Folders | Music Library | Playlists |
|---|---|---|---|
| ![Recent Videos Hub](screenshots/01-recent-videos.jpg) | ![Folders](screenshots/02-folders.jpg) | ![Music Library](screenshots/03-music-library.jpg) | ![Playlists](screenshots/04-playlists.jpg) |

| Settings (Appearance & Playback) | Settings (Audio & Dolby Atmos) | Dolby Atmos 7.1 Speaker Setup | Dolby Atmos Studio |
|---|---|---|---|
| ![Player Settings Appearance & Playback](screenshots/05-settings-playback.jpg) | ![Player Settings Audio & Dolby Atmos](screenshots/06-settings-audio.jpg) | ![Dolby Atmos 7.1 Speaker Setup](screenshots/07-speaker-setup-71.jpg) | ![Dolby Atmos Studio](screenshots/08-dolby-atmos-studio.jpg) |

---

## Version Timeline

| Version | Highlights |
|---|---|
| **v2.0** | Initial Library Hub (`Recent`, `Folders`, `Music`, `Playlists`, `All`), fullscreen player with gesture controls, resume playback, themes, and Dolby Atmos Studio (`Virtualizer`, `Equalizer`, `BassBoost`, `LoudnessEnhancer`, `PresetReverb`). |
| **v2.2** | Added developer & contact information (`Santosh Thakur`, `skt019@gmail.com`) and library/player polish. |
| **v2.3** | Added **Dolby Atmos 7.1 Surround** mode (`versionCode 5`) for wide 7.1 cinema soundstage virtualization. |
| **v2.4** | Added **Video & Music Delete** (Settings bulk manager + item menu delete via `MediaStore.createDeleteRequest`), **Dolby Atmos 7.1 Speaker Setup** (presets + 8-channel `FL/FR/C/LFE/SL/SR/RL/RR` levels & L/R balance), **Zero Background Battery Saver**, and compact small-text Developer/Contact info directly under `Rescan Videos & Music` in the 3-dot menu (`versionCode 6`–`8`). |
| **v2.5** | Added **ViewHolder list recycling**, **fling-aware thumbnail loading & negative-miss cache**, **160ms debounced search**, **fast-scroll**, **video Resume progress bar & badge**, **long-press & 1-tap Favourite (`★`)**, **Player Screen Lock (`🔒`)**, and **smooth control fade animations** (`versionCode 9`). |
| **v2.6** | Fixed **first-song music playback** (starts audio without waiting for SurfaceView), added **in-memory queue transfer** for 1,000+ track playlists, **Pro Music Studio** (bundled HD studio artwork, live 5-bar equalizer visualizer, Dolby 7.1 status pill, Up Next preview), **Pro Video Player** (gradient scrims, Sleep Timer `⏱`, `0.5x–2.0x` speed, live seek & brightness/volume bar HUD), and automatic **What's New** popup on every app update (`versionCode 10`). |
| **v3.0** | Upgraded **Digital Dolby Atmos 7.1 Virtualizer** (Auto 3D, Binaural 7.1, Transaural Stage modes, API 28+ `DynamicsProcessing` 3-band MBC & Limiter, Crystal Clarity exciter, `Cinema 7.1` profile), added real-time GPU **Video Enhance HD Studio** (`TextureView` + `ColorMatrix`: `HD Vivid`, `HDR Boost`, `Cinema Pro`, `Sports Crisp`, `Eye Care`, custom Brightness/Contrast/Color/Warmth), expanded to **12 App Themes**, and added **AudioFocus** handling + replay fixes (`versionCode 11`). |
| **v3.1** | Redesigned **Music Player** like YouTube Music / Spotify with **full-screen HD album art** that updates per track, cinematic gradient scrim, 1-tap **Favourite (`★`)**, and a dedicated **`🎧 3D Sound: ON/OFF`** button directly on the Music Player screen (`versionCode 12`). |
| **v3.2** | Fixed **`🎧 3D Sound: ON/OFF`** and **`⚡ 8/8 ch`** button tap interception (`touchLayer` ordering), fixed **full-screen Album Art loading** (`albumIds` + MediaStore URI lookup), moved **Prev / Play-Pause / Next** to upper circular icon buttons, redesigned **YouTube-style Video Player** (`TopBar` no longer squeezes title, `⛶ Fit/Full` on seekbar, quick `Audio / CC / Speed / Enhance HD / Timer / Queue` chips), and added full **Display Cutout & System Bar insets** so nothing crops at top/bottom (`versionCode 13`). |
| **v3.3–3.4** | Fixed **Full-Screen Stretch (`Full`)** in Video Player so videos stretch cleanly to fill the display without cropping top/bottom edges (`Crop` mode added separately), added `android:max_aspect=2.8` + `resizeableActivity=true` + post-layout `WindowInsetsController` edge-to-edge full-screen across all activities (`versionCode 15`). |
| **v3.5** | Moved **Timer (`⏱`)** & **Queue (`☰`)** to the **Top Bar** and removed bottom Timer & Audio options in Music Player; added custom frosted **Graphical Volume & Brightness OSD** (`SwipeOsdView` with vector sun/speaker waves & vertical gradient meter) (`versionCode 16`). |
| **v3.6** | Added **Background Music Playback** (`MusicPlaybackService` foreground service + `MediaSession` lock-screen & notification controls), 1-tap **`▶ Bg Play: ON/OFF`** pill in Music Player, and **Now-Playing Mini Bar** in library (`versionCode 17`). |

---

## Project Structure

- `AndroidManifest.xml` — App manifest and media/storage/audio permissions
- `app.properties` — App version (`versionCode=17`, `versionName=3.6`, `minSdk=26`)
- `java/com/buddyapps/atmosplayer/`
  - `MainActivity.java` — Library tabs, search, menus, playlists, and media deletion
  - `PlayerActivity.java` — Video/music playback, gestures, overlays, and battery-aware lifecycle
  - `DolbyAudioEngine.java` — Spatializer, 7.1 speaker setup, EQ, bass, loudness, and reverb engine
  - `DolbyDialogHelper.java` — Dolby Atmos Studio & 7.1 Speaker Setup UI panels
  - `SettingsActivity.java` — Preferences, 7.1 speaker setup, delete manager, battery saver, and footer
  - `SettingsStore.java` — SharedPreferences persistence
  - `MediaRepository.java` — MediaStore scanner, library loader, and Scoped Storage delete helper
  - `PlaylistStore.java` — JSON playlist persistence
  - `ThumbnailLoader.java` — LRU-cached async thumbnail/artwork loader
  - `UiHelper.java` — Dynamic theming and layout helpers
  - `FolderItem.java`, `VideoItem.java` — Media & folder data models
