# Iplay

<p align="center">
  <img src="icon.png" alt="Iplay Logo" width="140" />
</p>

**Iplay** (in-place evolution of `com.buddyapps.atmosplayer`) is a lightweight, plain-Java Android video & music player featuring an integrated **Dolby Atmos 7.1** virtual surround audio engine, **7.1 Speaker Setup**, **Background Music Playback** with notification & lock-screen controls, **Video Enhance HD Studio**, **Direct GitHub Auto-Update**, customizable themes, and **Zero Background Battery Saver**.

- **App Name:** `Iplay` (`com.buddyapps.atmosplayer`)
- **Current Version:** `v3.7` (`versionCode 18`)
- **Min SDK:** Android 8.0 (API 26) | **Target SDK:** API 36
- **Developer:** Santosh Thakur (`skt019@gmail.com`)

---

## Download APK

- **Latest Release:** [Releases Page](https://github.com/skt019/atmosplayer/releases/latest)
- **Direct APK Download:** [Iplay-v3.7.apk](https://github.com/skt019/atmosplayer/releases/latest/download/Iplay-v3.7.apk)

---

## Key Features

- **Media Library Hub (`MainActivity`):**
  - Tabs for **Recent** (All, Downloads, 7 Days, Today), **Folders**, **Music**, **Playlists** (Smart + Custom), and **All Videos**.
  - Live debounced search, sorting, scoped-storage media deletion, and live **Now-Playing Mini Bar** above navigation tabs.
- **Full-Screen Video & Music Player (`PlayerActivity`):**
  - YouTube-style Video UI with **Fit / Full (Stretch) / Crop / 16:9 / 4:3**, **Video Enhance HD Studio** (`HD Vivid`, `HDR Boost`, `Cinema Pro`, `Sports Crisp`, `Eye Care`, custom sliders), and custom frosted graphical **Volume & Brightness Swipe OSD**.
  - YouTube Music / Spotify-inspired Music UI with full-screen album artwork, animated equalizer visualizer, top-bar **Timer (`⏱`)** & **Queue (`☰`)**, **`🎧 3D Sound: ON/OFF`**, and **`▶ Bg Play: ON/OFF`**.
- **Background Music Playback (`MusicPlaybackService`):**
  - Keeps music playing seamlessly when exiting or minimizing the app (`Back`, `Home`, app switch, or screen off) via a `mediaPlayback` foreground service + `MediaSession` notification & lock-screen controls.
- **Direct GitHub Auto-Update (`UpdateChecker` + `ApkFileProvider`):**
  - Automatically checks GitHub Releases (`skt019/atmosplayer`) on startup (with **Auto Update Check ON/OFF** toggle & manual **Check for Updates Now** in Settings), shows a release popup with **Update Now** / **Not Now**, and downloads & installs the APK directly from GitHub.
- **Digital Dolby Atmos 7.1 Engine (`DolbyAudioEngine`):**
  - Profiles (`Dynamic`, `Movie`, `Music`, `Cinema 7.1`, `Voice`, `Custom`), 3D Virtualizer (`Auto 3D`, `Binaural 7.1`, `Transaural Stage`), API 28+ `DynamicsProcessing`, 8-channel Speaker Setup (`FL/FR/C/LFE/SL/SR/RL/RR`), 5-Band EQ, Bass Boost, Loudness, Night Mode, and 3D Reverb.

---

## Recent Updates

| Version | Highlights |
| --- | --- |
| **v3.5** | Moved **Timer (`⏱`)** & **Queue (`☰`)** to **Top Bar** in Music Player; added custom frosted **Graphical Volume & Brightness OSD**. |
| **v3.6** | Added **Background Music Playback** (`MusicPlaybackService` foreground service + `MediaSession` lock-screen & notification controls), 1-tap **`▶ Bg Play: ON/OFF`** toggle & **Now-Playing Mini Bar**. |
| **v3.7** | Rebranded in-place to **Iplay** with custom glowing prism logo & adaptive launcher icon; added **Direct GitHub Auto-Update** (`UpdateChecker` + `ApkFileProvider`, ON/OFF switch in Settings, startup popup with **Update Now / Not Now**). |
