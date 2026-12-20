<div align="center">
  <img src="app/src/main/res/mipmap-xxxhdpi/ic_launcher_round.png" alt="Echoic App Logo" width="124" height="124" />
  <h1>Echoic</h1>
  <p><strong>Ultra-lightweight (~4 MB), ad-free, open-source Android music player with multi-phone Room Jam sync, SoundCloud &amp; local audio, Android Auto, and a 5-band studio equalizer.</strong></p>

  <p>
    <a href="https://github.com/Esca-Byte/Echoic/releases/latest">
      <img src="https://img.shields.io/github/v/release/Esca-Byte/Echoic?label=Latest%20Release&style=for-the-badge&color=00E676" alt="Latest Release" />
    </a>
    <a href="https://github.com/Esca-Byte/Echoic/releases">
      <img src="https://img.shields.io/github/downloads/Esca-Byte/Echoic/total?label=Downloads&style=for-the-badge&color=2BC5B4" alt="Downloads" />
    </a>
    <a href="LICENSE">
      <img src="https://img.shields.io/github/license/Esca-Byte/Echoic?style=for-the-badge&color=A855F7" alt="License" />
    </a>
    <img src="https://img.shields.io/badge/Android-8.0%2B-3DDC84?style=for-the-badge&logo=android&logoColor=white" alt="Android 8.0+" />
    <img src="https://img.shields.io/badge/APK-~4.2%20MB-00B0FF?style=for-the-badge" alt="Compact Release APK" />
  </p>

  <p>
    <a href="https://github.com/Esca-Byte/Echoic/releases/latest"><strong>Download Latest Signed APK</strong></a>
    &nbsp;&middot;&nbsp;
    <a href="#features">Features</a>
    &nbsp;&middot;&nbsp;
    <a href="#installation">Install Guide</a>
    &nbsp;&middot;&nbsp;
    <a href="https://github.com/Esca-Byte/Echoic/issues/new/choose">Report Bug</a>
    &nbsp;&middot;&nbsp;
    <a href="CONTRIBUTING.md">Contribute</a>
  </p>
</div>

---

## Why Echoic?

Most music streaming apps weigh **100+ MB**, require accounts, run background trackers, and gate basic features like offline playback or synced listening behind subscriptions.

**Echoic** is a 100% client-side, native Kotlin + Jetpack Compose music player optimized with R8 down to **~4.2 MB** — zero ads, zero servers, zero logins, and packed with power-user audio features:

| Highlight | What You Get |
|---|---|
| **Zero-Bloat Native Build** | ~4.2 MB R8-optimized signed release APK, 120 Hz smooth Compose UI, no WebView shells or ad SDKs. |
| **Room Jam (Multi-Speaker Sync)** | Sync multiple phones in the same room over **Wi-Fi / Hotspot** or **Bluetooth Direct** (bypasses hostel/public Wi-Fi blocks) with sub-25 ms beat lock. |
| **Multi-Source + Local Audio** | Stream from JioSaavn, YouTube Music, Deezer &amp; **SoundCloud**, plus play your phone's local **MP3 / FLAC / M4A / OGG** library. |
| **Import Anything** | 1-tap public playlist &amp; track import from **Spotify**, **Apple Music**, **SoundCloud**, **YouTube Music**, **Amazon Music**, **JioSaavn**, and **Deezer**. |
| **Built for Driving &amp; Systems** | Native **Android Auto**, high-contrast **Driving Mode**, **Bluetooth Auto-Resume**, Quick Settings Tile, and Home Widget. |

---

## Screenshots

<div align="center">
  <table>
    <tr>
      <td align="center">
        <img src="docs/screenshots/homepage.jpeg" alt="Echoic Home Screen" width="210" /><br />
        <sub><b>Home</b></sub>
      </td>
      <td align="center">
        <img src="docs/screenshots/playerpage.jpeg" alt="Echoic Now Playing Screen" width="210" /><br />
        <sub><b>Now Playing</b></sub>
      </td>
      <td align="center">
        <img src="docs/screenshots/lyricspage.jpeg" alt="Echoic Live Synced Lyrics" width="210" /><br />
        <sub><b>Synced Lyrics &amp; Karaoke</b></sub>
      </td>
      <td align="center">
        <img src="docs/screenshots/queuepage.jpeg" alt="Echoic Up Next Queue" width="210" /><br />
        <sub><b>Up Next Queue</b></sub>
      </td>
    </tr>
  </table>
  <table>
    <tr>
      <td align="center">
        <img src="docs/screenshots/searchpage.jpeg" alt="Echoic Search and Artist Results" width="210" /><br />
        <sub><b>Search &amp; Voice</b></sub>
      </td>
      <td align="center">
        <img src="docs/screenshots/librarypage.jpeg" alt="Echoic Library and Replay" width="210" /><br />
        <sub><b>Library &amp; Replay</b></sub>
      </td>
      <td align="center">
        <img src="docs/screenshots/settingpage.jpeg" alt="Echoic Settings, Updates and Themes" width="210" /><br />
        <sub><b>Settings &amp; Themes</b></sub>
      </td>
    </tr>
  </table>
</div>

---

## Features

### Room Jam (In-Room Multi-Speaker Sync)
* **Local Wi-Fi / Hotspot LAN P2P**: Embedded peer-to-peer WebSocket sync with 1-tap nearby auto-discovery (Android NSD/mDNS), on-device QR codes, and `echoic://jam/...` deep links.
* **Bluetooth Direct RFCOMM**: Syncs phones directly over Bluetooth (~15–35 ms RTT) so Room Jam still works on hostel, college, or public Wi-Fi routers with AP Client Isolation while every phone streams music normally.
* **Sub-25 ms PLL Beat Lock**: Reads Media3's live hardware audio clock, calibrates clocks with a 6-sample NTP burst, snaps immediately after buffering, and runs a smooth proportional speed PLL plus a `-250 ms` to `+250 ms` **Speaker Sync Fine-Tune** slider.
* **Collaborative Room Queue**: Host controls playback by default (with a live toggle to allow guest playback control), while every connected phone can add songs to the room queue.

### Studio Audio & Playback
* **Media3 ExoPlayer Engine**: Full-length background streaming with LRU disk caching, lockscreen controls, and smartwatch/Bluetooth media buttons.
* **5-Band Equalizer &amp; Bass Boost**: Interactive frequency graph, vertical faders, 7 acoustic presets, and hardware Bass Boost.
* **Loudness Normalization**: Keeps quiet acoustic tracks and loud masters level via Android `DynamicsProcessing` (with `LoudnessEnhancer` fallback on Android 8.0–8.1).
* **SponsorBlock Auto-Skip**: Automatically skips non-music intros, outros, and off-topic segments on YouTube tracks.
* **Crossfade, Gapless, Speed &amp; Pitch**: 0–12 s crossfade, gapless playback, independent speed (`0.5x–2.0x`) and pitch (`0.75x–1.5x`), Sleep Timer with fade-out, and Auto / High (320 kbps) / Data Saver (96 kbps) modes.

### Discovery, Imports & Offline Library
* **Multi-Source Search + SoundCloud**: Live search across JioSaavn, YouTube Music, Deezer, and **SoundCloud** (direct progressive streaming &amp; playlist import) plus zero-permission Voice Search.
* **Universal Link Import**: Paste or share public links from **Apple Music**, **Spotify**, **SoundCloud**, **YouTube Music**, **Amazon Music**, **JioSaavn**, and **Deezer**.
* **On-Device Local Audio**: Plays local `MP3`, `FLAC`, `M4A`, `OGG`, and `WAV` tracks via Scoped Storage `MediaStore` in **Downloads → On Device**.
* **Offline Vault &amp; Portable Backups**: Download tracks or entire playlists for offline listening, and export/restore your library as **JSON** or standard **M3U/M3U8** files.

### Car, Scrobbling & Polish
* **Android Auto &amp; Driving Mode**: Native `MediaLibraryService` car browse tree (`Recently Played`, `Liked Songs`, `Playlists`, `Downloads`), car voice search, high-contrast Driving Mode overlay, and **Bluetooth Auto-Resume / Auto-Drive**.
* **ListenBrainz &amp; Last.fm Scrobbling**: Direct client-side scrobbling with an offline retry queue.
* **Synced Lyrics, Replay &amp; System Tiles**: Live tap-to-seek karaoke lyrics with Vocal Ducking, shareable Lyric &amp; Replay cards, Quick Settings Tile, and resizable Home-Screen Widget.
* **Clean 7-Category Settings Hub**: Borderless Settings menu with 6 themes (*Dark*, *Warm*, *Violet*, *Ocean*, *Crimson*, *Light*), Pure Black OLED mode, dynamic artwork tinting, and a one-tap GitHub Releases APK updater.

---

## Installation

1. Open the [**Latest Release**](https://github.com/Esca-Byte/Echoic/releases/latest) page and download the signed `Echoic-*.apk` file (~4.2 MB).
2. Open the downloaded APK on your Android 8.0+ phone and allow **Install unknown apps** if prompted.
3. *(Upgrading from an older `debug` build?)* Uninstall the old debug APK once before installing the signed release APK — all future signed releases will update cleanly in place.

> **Why is the APK only ~4 MB?**
> Release builds are compiled with **R8 full-mode code shrinking &amp; resource optimization** (`isMinifyEnabled = true`, `isShrinkResources = true`). Every feature is included — only unused library classes, debug symbols, and redundant resources are stripped out.

---

## Privacy & Open Source

* **No ads** — ever
* **No accounts, subscriptions, or custom backend servers**
* **No telemetry, analytics, or tracking SDKs**
* **100% open source** under the [MIT License](LICENSE)

---

## Tech Stack & Building From Source

* **UI**: Kotlin, Jetpack Compose, Material 3
* **Audio**: AndroidX Media3 (`ExoPlayer`, `MediaLibraryService`, `MediaSession`, `SimpleCache`), Android AudioFX
* **Sync &amp; Networking**: OkHttp, Kotlinx Serialization, Android NSD (mDNS), Bluetooth RFCOMM, ZXing Core (on-device QR)
* **Storage &amp; Media**: Room, Android `MediaStore`, Coil
* **Testing**: JUnit 4, Robolectric, Compose UI Test

Requires **Android SDK 36** and **JDK 17+**:

```bash
# Run all unit & Compose UI tests
./gradlew :app:testDebugUnitTest

# Build a signed release APK (requires keystore env vars)
./gradlew :app:assembleRelease
```

---

## Contributing & License

Pull requests, bug reports, and feature ideas are welcome — see [CONTRIBUTING.md](CONTRIBUTING.md).
Released under the [MIT License](LICENSE).
