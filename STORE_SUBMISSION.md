# Publishing iPlay on open-source app stores

This file holds ready-to-paste submission text. GitHub Releases, Obtainium and the
project website are already automated; the stores below need an account only you can
sign into (or a build-system migration).

- **Package:** `com.buddyapps.iplay`
- **Version:** `9.6` (`versionCode 49`)
- **License:** MIT
- **Source:** https://github.com/skt019/iPlay
- **Website:** https://skt019.github.io/iPlay/
- **Release APK:** https://github.com/skt019/iPlay/releases/download/v9.6/iPlay-v9.6.apk
- **Min SDK:** 26 (Android 8.0) • **Target SDK:** 36
- **Size:** ~24 MB (arm64-v8a, LibVLC)

---

## 1. IzzyOnDroid (recommended FOSS store — appears in Droid-ify, Neo Store & F-Droid clients)

Submit at: <https://gitlab.com/IzzyOnDroid/repo/-/issues/new>

**Title**

```
[App] iPlay (com.buddyapps.iplay)
```

**Body**

```markdown
### Application Information
- **Name:** iPlay
- **Package Name:** `com.buddyapps.iplay`
- **Summary:** No Track, No Ads Video & Music Player + Hindi/Bhojpuri IPTV & Multi-Phone Sync
- **License:** MIT
- **Source Repository:** https://github.com/skt019/iPlay
- **Issue Tracker:** https://github.com/skt019/iPlay/issues
- **Release APK Tag:** v9.6
- **Direct Download Asset:** https://github.com/skt019/iPlay/releases/download/v9.6/iPlay-v9.6.apk
- **Fastlane metadata:** `fastlane/metadata/android/en-US/` (title, short/full description, icon, 8 phone screenshots, changelogs)
- **Anti-Features:** none (no ads, no trackers, no non-free dependencies)
- **Update checking:** optional, opens the GitHub release page in the browser (no silent install)

### Description
iPlay is an open-source, offline-first Android Video & Music Player with zero trackers
and zero ads (MIT). LibVLC + MediaPlayer play MKV, AVI, FLV, WMV, TS, VOB, FLAC, AC3,
DTS, WMA and more. Features: category-wise Indian/Hindi/Bhojpuri IPTV with official
channel logos and instant-start playback, multi-phone offline music sync over
Wi-Fi/Hotspot (plus browser link and online room code), 4-digit PIN Private Video Vault,
PiP floating player, and a Dolby Atmos 7.1 surround stage.
```

---

## 2. OpenAPK

Submit at: <https://www.openapk.net/submit/>

- **App name:** iPlay
- **Category:** Multimedia / Video Players & Editors
- **Repository:** https://github.com/skt019/iPlay
- **Website:** https://skt019.github.io/iPlay/
- **License:** MIT
- **Description:** paste the contents of `fastlane/metadata/android/en-US/full_description.txt`

---

## 3. F-Droid (official)

Official F-Droid does **not** accept prebuilt APKs: its builders run
`gradlew assembleRelease` from source and reject checked-in prebuilt binaries.
This project currently builds with `build.sh` and ships `libs/libvlc-core.jar` +
`libs/arm64-v8a/*.so`.

To become eligible we need to:

1. Add a standard Gradle project (`build.gradle`, `settings.gradle`, wrapper).
2. Move LibVLC to a Maven dependency (`org.videolan.android:libvlc-all`).
3. Remove checked-in binaries and keep only `assets/custom_iptv_playlist.m3u`.
4. Add `metadata/<package>/en-US/` F-Droid metadata.
5. Open a Request For Packaging at <https://gitlab.com/fdroid/rfp/-/issues>.

Say the word and this migration can be done as the next task.

---

## 4. Obtainium app directory

Directory: <https://github.com/ImranR98/apps.obtainium.imranr.dev>

Criteria (from `APP_CRITERIA.md`): at least **35 GitHub stars** and roughly **4 months**
of repository age. Direct-link installs already work today via `obtainium.json`; the
directory listing can be requested once those thresholds are met.

---

## 5. Google Play

Needs a Google Play Console account (one-time US$25), an `.aab` upload, the Play App
Signing key, Data Safety answers (no data collected), and review. The app is already
target-SDK 36, has no trackers/ads, and v9.6 dropped the risky permissions that usually
trigger policy questions (`REQUEST_INSTALL_PACKAGES`, Bluetooth, fine location).
