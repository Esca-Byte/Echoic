<div align="center">
  <img src="app/src/main/res/mipmap-xxxhdpi/ic_launcher_round.png" alt="Echoic App Logo" width="120" height="120" />
  <h1>Echoic</h1>
  <p><strong>Free, open-source, ad-free Android music player with multi-phone Room Jam sync, SoundCloud &amp; local audio support, synced lyrics, Android Auto, and a 5-band equalizer.</strong></p>

  <p>
    <a href="https://github.com/Esca-Byte/Echoic/releases/latest">
      <img src="https://img.shields.io/github/v/release/Esca-Byte/Echoic?label=Latest%20Release&style=for-the-badge&color=00E676" alt="Latest Release" />
    </a>
    <a href="https://github.com/Esca-Byte/Echoic/releases">
      <img src="https://img.shields.io/github/downloads/Esca-Byte/Echoic/total?label=Downloads&style=for-the-badge&color=2BC5B4" alt="Downloads" />
    </a>
    <a href="LICENSE">
      <img src="https://img.shields.io/license/Esca-Byte/Echoic?style=for-the-badge&color=A855F7" alt="License" />
    </a>
    <img src="https://img.shields.io/badge/Android-8.0%2B-3DDC84?style=for-the-badge&logo=android&logoColor=white" alt="Android 8.0+" />
  </p>

  <p>
    <a href="https://github.com/Esca-Byte/Echoic/releases/latest"><strong>Download Latest APK</strong></a>
    &nbsp;&middot;&nbsp;
    <a href="https://github.com/Esca-Byte/Echoic/issues/new/choose">Report Bug / Request Feature</a>
    &nbsp;&middot;&nbsp;
    <a href="CONTRIBUTING.md">Contribute</a>
  </p>
</div>

---

**Echoic** is an open-source, 100% client-side Android music player built with Jetpack Compose, Material 3, and Media3 ExoPlayer. Stream ad-free full-length tracks, play local FLAC/MP3 files, sync multiple phones in the same room with **Room Jam**, scrobble to ListenBrainz or Last.fm, and enjoy full Android Auto & Driving Mode support — with zero servers, zero accounts, and zero trackers.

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

## Features

### Room Jam (Multi-Phone Speaker Sync)
* **Local Wi-Fi / Hotspot LAN P2P**: Turn multiple phones in the same room into one synchronized sound system with 1-tap nearby auto-discovery (mDNS/NSD), QR codes, and `echoic://jam/...` invite links.
* **Bluetooth Direct RFCOMM Sync**: Syncs phones directly over Bluetooth (~15–35 ms RTT) to bypass hostel, college, or public Wi-Fi router isolation while each phone streams audio normally.
* **Sub-25 ms Beat Lock**: Live ExoPlayer hardware clock sync, 6-sample NTP calibration, instant post-buffer snap, proportional micro-PLL drift correction, and a per-device **Speaker Sync Fine-Tune** (`-250 ms` to `+250 ms`).
* **Collaborative Room Queue**: Host controls playback by default (with a live toggle to allow guest playback control), while everyone in the room can add songs to the shared queue.

### Playback, Audio & SponsorBlock
* **Zero-Ad Full-Length Streaming**: Background playback powered by AndroidX Media3 (`MediaLibraryService` + ExoPlayer) with lockscreen, Bluetooth, and smartwatch controls.
* **SponsorBlock Auto-Skip**: Automatically skips non-music intros, outros, and off-topic segments on YouTube tracks (toggleable in Settings).
* **5-Band Equalizer & Bass Boost**: Live frequency curve, vertical faders, built-in sound presets, and adjustable Bass Boost.
* **Loudness Normalization**: Keeps quiet acoustic songs and loud masters consistent using Android `DynamicsProcessing` (with `LoudnessEnhancer` fallback on Android 8.0–8.1).
* **Crossfade, Gapless, Speed & Pitch**: 0–12 second crossfade transitions, gapless playback, independent speed (`0.5x–2.0x`) & pitch (`0.75x–1.5x`), Sleep Timer, and Auto / High (320 kbps) / Data Saver (96 kbps) modes.

### Multi-Platform Discovery, Imports & Local Audio
* **Multi-Source Search & SoundCloud**: Search across JioSaavn, YouTube Music, Deezer, and **SoundCloud** (live client-side search, direct streaming, and playlist import) plus zero-permission Voice Search.
* **1-Tap Playlist & Track Import**: Import public playlists or songs from **Apple Music**, **Spotify**, **SoundCloud**, **YouTube Music**, **Amazon Music**, **JioSaavn**, and **Deezer** — or share links directly into Echoic.
* **On-Device Local Audio**: Scan and play `MP3`, `FLAC`, `M4A`, `OGG`, and `WAV` files stored on your phone via Android `MediaStore` right from the **Downloads → On Device** tab.
* **Offline Downloads & Backup/Restore**: Save tracks or entire playlists for offline listening, and export/import your library as **JSON** backups or standard **M3U/M3U8** playlists.

### Car, System Integration & Scrobbling
* **Android Auto**: Native Media3 `MediaLibraryService` browse tree (`Recently Played`, `Liked Songs`, `Playlists`, `Downloads`) and car voice search.
* **Driving Mode & Bluetooth Automation**: High-contrast, screen-awake car overlay with oversized controls & swipe-to-skip, plus optional **Auto-Resume** and **Auto Driving Mode** when Bluetooth headphones or car audio connect.
* **Quick Settings Tile & Home Widget**: Toggle playback straight from the Android Quick Settings shade or the resizable home-screen mini-player widget.
* **ListenBrainz & Last.fm Scrobbling**: Direct client-side scrobbling with an offline retry queue for plays when you're without internet.
* **Synced Karaoke Lyrics & Replay**: Live time-synced lyrics with tap-to-seek, Vocal Ducking mode, shareable lyric cards, and Echoic Replay listening stats.

### Settings, Themes & Updates
* **Clean Settings Hub**: Organized 7-category list (Appearance, Playback, Equalizer, Audio quality, Car and Bluetooth, Jam and scrobbling, Backup and about) with dedicated sub-screens.
* **Themes**: Choose *Dark*, *Warm*, *Violet*, *Ocean*, *Crimson*, or *Light*, plus *Pure Black* for OLED screens and dynamic *Artwork Colors*.
* **One-Tap GitHub Release Updater**: Checks GitHub Releases automatically and downloads the latest `.apk` directly from Settings.

## Privacy

* **No ads**
* **No accounts, servers, or paywalls required**
* **No analytics or tracking SDKs**
* **100% open source** under the [MIT License](LICENSE)

## Tech Stack

* **UI**: Kotlin, Jetpack Compose, Material 3
* **Audio**: AndroidX Media3 (`ExoPlayer`, `MediaLibraryService`, `MediaSession`, `SimpleCache`), Android AudioFX (`Equalizer`, `BassBoost`, `DynamicsProcessing`, `LoudnessEnhancer`)
* **Sync & Networking**: OkHttp, Kotlinx Serialization, Android NSD (mDNS), Bluetooth RFCOMM, ZXing Core (on-device QR)
* **Data**: Room, Android `MediaStore`, Coil
* **Testing**: JUnit 4, Robolectric, Compose UI Test

## Build & Test

Requires Android SDK 36 and JDK 17+.

```bash
./gradlew testDebugUnitTest
./gradlew assembleRelease
```

## Contributing

Contributions are welcome! Check out [CONTRIBUTING.md](CONTRIBUTING.md) to get started with pull requests, bug reports, or feature suggestions.

## License

Echoic is released under the [MIT License](LICENSE).
