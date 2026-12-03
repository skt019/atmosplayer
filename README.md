# iPlay

<p align="center">
  <img src="icon.png" alt="iPlay Logo" width="140" />
</p>

<p align="center">
  <strong>No Track • No Ads • 100% Free &amp; Open Source Android Video &amp; Music Player</strong><br/>
  Dolby Atmos 7.1 Surround • 🔒 4-Digit PIN Private Vault • Pop-up PiP Video • Seekbar Frame Preview • 3D Wave Music Player
</p>

**iPlay** is a fast, lightweight, privacy-first (**No Tracking • No Ads**) Android HD video & music player featuring a **PIN-Locked 🔒 Private Video Vault**, YouTube-style **Pop-up Floating Mini Video (PiP)**, live **Seekbar Frame Preview**, an integrated **Dolby Atmos 7.1** virtual surround audio engine with a live **7.1 Room Surround Visualizer**, **Music Player 3D Virtual Soundstage**, **Background Music Playback** with notification & lock-screen controls, **Video Enhance HD Studio**, an optional **GitHub Update Notifier** (opens the official download page — no in-app APK installer), 13 premium themes, and **Zero Background Battery Saver**.

- **App Name:** `iPlay` (`com.buddyapps.iplay`)
- **Current Version:** `v9.6` (`versionCode 49` • Instant-Start IPTV + Play-Store-Friendly Install (no in-app APK installer, no Bluetooth/location permissions) + Full-Screen Music Share Studio with 6-Digit Code, Offline Wi-Fi/Browser & Online Room Sync)
- **Privacy Guarantee:** **No Track • No Ads • Offline-First • Open Source (MIT)**
- **Min SDK:** Android 8.0 (API 26) | **Target SDK:** API 36 (ARM64 Universal Codec Engine)
- **Developer:** Santosh Thakur (`skt019@gmail.com`)

---

## Download & Official Website

- **Official Website:** [https://skt019.github.io/iPlay/](https://skt019.github.io/iPlay/)
- **Latest Release:** [Releases Page](https://github.com/skt019/iPlay/releases/latest)
- **Direct APK Download:** [iPlay-v9.6.apk](https://github.com/skt019/iPlay/releases/latest/download/iPlay-v9.6.apk)
- **Obtainium Config:** [`obtainium.json`](obtainium.json) · **Source URL for Obtainium:** `https://github.com/skt019/iPlay`
- **License:** [MIT License](LICENSE)

<a href="https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22com.buddyapps.iplay%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2Fskt019%2FiPlay%22%2C%22author%22%3A%22skt019%22%2C%22name%22%3A%22iPlay%22%7D">
  <img src="assets/badges/badge_obtainium.png" alt="Get it on Obtainium" height="52" />
</a>

### Install note (Play Protect)

iPlay is **not published on Google Play**, so Android shows its standard one-time
“install unknown apps / Play Protect” confirmation for any downloaded APK. Tap **Install**
or **Install anyway**. Starting with `v9.6` the app no longer requests
`REQUEST_INSTALL_PACKAGES`, no longer installs APKs itself, and no longer asks for
Bluetooth or location permissions — updates simply open the official download page in your
browser. For silent auto-updates without repeat prompts, add the repository URL in
**Obtainium**.

### Open-source store status

| Store | Status |
| :--- | :--- |
| **GitHub Releases** | ✅ Live (APK + Fastlane metadata) |
| **Obtainium (direct link)** | ✅ Live via `obtainium.json` |
| **IzzyOnDroid** | 🟡 Request filed: [repodata#1025](https://codeberg.org/IzzyOnDroid/repodata/issues/1025) (pending review) |
| **F-Droid (official)** | 🟡 Needs a Gradle build migration (F-Droid compiles from source; this repo builds with `build.sh`) |
| **OpenAPK** | 🟡 Submitted via their form, pending review — see [`STORE_SUBMISSION.md`](STORE_SUBMISSION.md) |
| **Google Play** | 🟡 Needs a Play Console account, signed AAB upload and review |

---

## Key Features

- **Privacy & Simplicity (`No Track • No Ads`):**
  - 100% free & open source (MIT). **Zero tracking, zero analytics, zero ads, and offline-first playback**—only optional GitHub Release update checking controlled in Settings.
- **Media Library Hub & Pro Liquid Glass (`MainActivity`):**
  - Floating 3D glossy bottom dock for **Recent**, **Folders**, **Music**, **Playlists**, **📡 IPTV**, and **All Videos**, plus smart step-by-step **Tab Back History**.
  - **🔒 Private PIN Vault:** Lock private videos inside `🔒 Private` behind a 4-digit PIN—moved videos are stored internally so they stay hidden from phone Gallery, File Managers & public tabs, and can be restored anytime.
  - **Multi-Phone Live Music Share (`PartySyncManager`):** Host & automatically mirror your active Music Player song (Play/Pause/Next/Prev/Seek) across multiple iPlay phones simultaneously over **Wi-Fi / Hotspot** (active DHCP Gateway auto-probe + `/24` LAN scan), a **Browser Link** for phones without iPlay, and an **Online 6-Digit Room Code** over 4G/5G. Bluetooth sharing has been removed for a simpler, permission-light experience.
- **📡 Live Indian, Hindi & Bhojpuri IPTV Hub (`PrismCatalogSync` + `IptvStore` + `IptvLogoLoader`):**
  - **Prism-TV (`iptv-org.github.io/api`) Powered Engine:** Syncs live Hindi (`hin`), Bhojpuri (`bho`) & Indian Sports feeds directly from the structured `iptv-org` API database with geo-block filtering, user-agent/referrer headers, and automatic channel updates.
  - **Official Channel Logos (`tvg-logo` + `logos.json`):** Downloads, caches, and displays official HD PNG channel logos on crisp light rounded tiles in front of every channel (with monogram fallback).
  - **★ Favourites Pinned Top:** Favourite IPTV channels automatically pin at the top of the IPTV tab for instant 1-tap playback.
  - **IPTV-Only Quality Switcher + Live Verifier:** Multi-threaded live link verifier plus YouTube-style **1080p Full HD / 720p HD / 480p SD / 360p Low Data** quality switcher shown **exclusively during IPTV streaming** (clean cinema UI without resolution clutter on local phone videos).
  - **Dual Mode + JioTV Login:** Dedicated tabs for **Live IPTV M3U** and optional **JioTV Login (`Mobile + OTP`)**.
  - **Editable Playlist Manager in Settings:** Customize, Edit URL, Update directly from GitHub (`iptv-org`), or Delete IPTV URLs anytime inside Settings (never locked!).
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
  - Automatically checks GitHub Releases (`skt019/iPlay`) on startup (with **Auto Update Check ON/OFF** toggle & manual **Check for Updates Now** in Settings), displays a release popup with **Download Update** / **Not Now**, and opens the official APK download page in your browser (no in-app installer, no `REQUEST_INSTALL_PACKAGES`).

---

## Feature Showcase Screenshots (Synthetic Studio Captures)

| Library • 3D Dock & Pro Glass | Live Indian IPTV Hub & ★ Favourites | Pro Video Player • 1080p Quality & Stretch | Pro Music Player • 8D Orbit & Sync Share |
| :---: | :---: | :---: | :---: |
| <img src="screenshots/01-library-playlists.png" width="210" alt="iPlay Library 3D Glass" /> | <img src="screenshots/02-iptv-indian-channels.png" width="210" alt="Live Indian IPTV Hub" /> | <img src="screenshots/03-video-player-quality.png" width="260" alt="Fullscreen Video Quality & Stretch" /> | <img src="screenshots/04-music-player-3d.png" width="210" alt="Music Player 8D Orbit" /> |

| Multi-Phone Music Sync (Wi-Fi & Online) | Dolby Atmos 7.1 Surround Stage | PIN-Locked 🔒 Private Video Vault | Settings • IPTV Manager & Auto-Update |
| :---: | :---: | :---: | :---: |
| <img src="screenshots/05-music-share-sync.png" width="210" alt="Multi-Phone Music Share" /> | <img src="screenshots/06-dolby-7-1-surround.png" width="210" alt="Dolby Atmos 7.1 Speaker Setup" /> | <img src="screenshots/07-private-vault-pin.png" width="210" alt="Private PIN Vault" /> | <img src="screenshots/08-settings-iptv-update.png" width="210" alt="Settings & IPTV Updater" /> |
