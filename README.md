# iPlay

<p align="center">
  <img src="icon.png" alt="iPlay Logo" width="140" />
</p>

<p align="center">
  <strong>No Track • No Ads • 100% Free &amp; Open Source Android Video &amp; Music Player</strong><br/>
  Dolby Atmos 7.1 Surround • 🔒 4-Digit PIN Private Vault • Pop-up PiP Video • Seekbar Frame Preview • 3D Wave Music Player
</p>

**iPlay** is a fast, lightweight, privacy-first (**No Tracking • No Ads**) Android HD video & music player featuring a **PIN-Locked 🔒 Private Video Vault**, YouTube-style **Pop-up Floating Mini Video (PiP)**, live **Seekbar Frame Preview**, an integrated **Dolby Atmos 7.1** virtual surround audio engine with a live **7.1 Room Surround Visualizer**, **Music Player 3D Virtual Soundstage**, **Background Music Playback** with notification & lock-screen controls, **Video Enhance HD Studio**, **Direct GitHub Auto-Update**, 12 themes, and **Zero Background Battery Saver**.

- **App Name:** `iPlay` (`com.buddyapps.atmosplayer`)
- **Current Version:** `v8.4` (`versionCode 37` • Ultra-Smooth ANR-Free Engine + Verified Working Hindi/Bhojpuri & Star Sports IPTV)
- **Privacy Guarantee:** **No Track • No Ads • Offline-First • Open Source (MIT)**
- **Min SDK:** Android 8.0 (API 26) | **Target SDK:** API 36 (ARM64 Universal Codec Engine)
- **Developer:** Santosh Thakur (`skt019@gmail.com`)

---

## Download & Official Website

- **Official Website:** [https://skt019.github.io/iPlay/](https://skt019.github.io/iPlay/)
- **Latest Release:** [Releases Page](https://github.com/skt019/iPlay/releases/latest)
- **Direct APK Download:** [iPlay-v8.4.apk](https://github.com/skt019/iPlay/releases/latest/download/iPlay-v8.4.apk)
- **Obtainium Config:** [`obtainium.json`](obtainium.json) · **Source URL for Obtainium:** `https://github.com/skt019/iPlay`
- **License:** [MIT License](LICENSE)

<a href="https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22com.buddyapps.atmosplayer%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2Fskt019%2FiPlay%22%2C%22author%22%3A%22skt019%22%2C%22name%22%3A%22iPlay%22%7D">
  <img src="assets/badges/badge_obtainium.png" alt="Get it on Obtainium" height="52" />
</a>

---

## Key Features

- **Privacy & Simplicity (`No Track • No Ads`):**
  - 100% free & open source (MIT). **Zero tracking, zero analytics, zero ads, and offline-first playback**—only optional GitHub Release update checking controlled in Settings.
- **Media Library Hub (`MainActivity`):**
  - Tabs for **Recent** (All, Downloads, 7 Days, Today), **Folders**, **Music**, **Playlists** (Smart + Custom + **🔒 Private 4-Digit PIN Vault**), and **All Videos**.
  - **🔒 Private Vault:** Lock private videos inside `🔒 Private` behind a 4-digit PIN—moved videos are stored internally so they stay hidden from phone Gallery, File Managers & public tabs, and can be restored anytime.
  - Live debounced search, sorting, scoped-storage media deletion, and live **Now-Playing Mini Bar** above navigation tabs.
- **Universal All-Format Engine (`UniversalPlayer` — LibVLC FFmpeg + Hardware MediaPlayer):**
  - Plays **every major & exotic video/audio format** seamlessly: `.mp4`, `.mkv`, `.avi`, `.flv`, `.wmv`, `.mov`, `.webm`, `.ts`, `.m2ts`, `.vob`, `.mpg`, `.mpeg`, `.rmvb`, `.divx`, `.xvid`, `.3gp`, `.ogv`, `.hevc`, `.av1`, **plus audio:** `.mp3`, `.m4a`, `.aac`, `.flac`, `.alac`, `.wma`, `.ac3`, `.eac3`, `.dts`, `.truehd`, `.opus`, `.ogg`, `.wav`, `.aiff`, `.ape`, `.wv`, `.dsf`, `.mka`, `.amr`.
  - Automatically handles `.mkv`/`.mp4` files with AC3/DTS/E-AC3 audio tracks and falls back seamlessly whenever system hardware decoders lack a codec.
- **Full-Screen Pro Video & Music Player (`PlayerActivity`):**
  - **Pro Video Player:** Long-press **2.0x Hold-to-Speed**, **Pinch-to-Zoom (1.0x–3.0x) & Mirror Flip**, **📸 HD Frame Snapshot** saved straight to `Pictures/iPlay/`, **⏱ Jump to Timestamp & Frame Step**, **🔖 Video Bookmarks**, **🔁 A-B Loop**, **🎧 Listen Audio Only**, YouTube-style **Pop-up Floating Mini Video (PiP)**, **live Seekbar Thumbnail Frame Preview**, **Fit / Full / Crop / 16:9 / 4:3**, **Video Enhance HD Studio**, speed `0.25x–3.0x`, multi-track audio & subtitles, and graphical **Volume & Brightness Swipe OSD**.
  - **Pro Music Player & Mood Studio:** Full-screen album art with **25 bundled HD Studio Cover Artworks** (`🎨`), **🎛 Speed, Pitch & Mood Studio** (*Slowed + Reverb*, *Nightcore*, *Deep Vocal*), **🎤 `.lrc` Lyrics & Audio Codec Analyzer**, **3 Switchable Visualizers** (*7.1 Orbit Stage*, *Pulse Rings*, *Minimal Cover*), **Up & Down Waveform Seekbar**, **Stop After Current Track** Sleep Timer, **Pro Queue Manager** (Play Next / Remove / Shuffle), **`🎧 3D Sound: ON/OFF`**, and **`▶ Bg Play: ON/OFF`**.
- **Dolby Atmos 7.1 Surround & Interactive Room Visualizer (`DolbyAudioEngine` + `DolbyDialogHelper`):**
  - Interactive **7.1 Surround Stage Graphic** showing a seated listener in the center surrounded by 7 directional speakers (`FL`, `FR`, `C`, `SL`, `SR`, `RL`, `RR`) + `LFE` Subwoofer emitting animated directional sound waves based on live speaker levels and Virtual Effect Mode (`Auto 3D`, `Binaural 7.1`, `Transaural Stage`).
  - Sound profiles (`Dynamic`, `Movie`, `Music`, `Cinema 7.1`, `Voice`, `Custom`), API 28+ `DynamicsProcessing` 3-band MBC & Limiter, 5-Band EQ, Deep Bass Boost, Crystal Clarity, Dialogue Clarity, Night Mode, and 3D Reverb.
- **Background Music Playback (`MusicPlaybackService`):**
  - Keeps music playing seamlessly when exiting or minimizing the app (`Back`, `Home`, app switch, or screen off) via a `mediaPlayback` foreground service + `MediaSession` notification & lock-screen controls.
- **Direct GitHub Auto-Update (`UpdateChecker` + `ApkFileProvider`):**
  - Automatically checks GitHub Releases (`skt019/iPlay`) on startup (with **Auto Update Check ON/OFF** toggle & manual **Check for Updates Now** in Settings), displays a release popup with **Update Now** / **Not Now**, and downloads & installs the APK directly from GitHub.

---

## Screenshots

| Library & Playlists | Movie Collection | Music Player (3D Virtual Effect & Wave Bar) |
| :---: | :---: | :---: |
| <img src="screenshots/01-library-playlists.jpg" width="230" alt="iPlay Playlists" /> | <img src="screenshots/02-movie-playlist.jpg" width="230" alt="iPlay Movie List" /> | <img src="screenshots/03-music-player-3d.jpg" width="230" alt="iPlay Music Player" /> |

| Fullscreen Video Player | Dolby Atmos 7.1 Surround Room | iPlay Settings |
| :---: | :---: | :---: |
| <img src="screenshots/04-video-player.jpg" width="320" alt="iPlay Video Player" /> | <img src="screenshots/05-dolby-7-1-surround.jpg" width="230" alt="Dolby Atmos 7.1 Speaker Setup" /> | <img src="screenshots/06-settings.jpg" width="230" alt="iPlay Settings" /> |
