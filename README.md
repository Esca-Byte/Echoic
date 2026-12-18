<div align="center">
  <img src="app/src/main/res/mipmap-xxxhdpi/ic_launcher_round.png" alt="Echoic App Logo" width="120" height="120" />
  <h1>Echoic</h1>
  <p><strong>Free, open-source, ad-free Android music streaming with synced lyrics, equalizer, offline downloads, and Driving Mode.</strong></p>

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

**Echoic** is an open-source, native Android music player built with Jetpack Compose, Material 3, and Media3 ExoPlayer. Enjoy full-length music streaming with zero ads, synced karaoke lyrics, a 5-band equalizer, loudness normalization, offline downloads, and quick playlist imports.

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

### Playback & Audio
* **Zero-Ad Full-Length Streaming**: Background playback powered by AndroidX Media3 ExoPlayer with lockscreen, Bluetooth, and smartwatch controls.
* **5-Band Equalizer & Bass Boost**: Live frequency curve, vertical faders, built-in sound presets, and adjustable Bass Boost.
* **Loudness Normalization**: Keeps quiet acoustic songs and loud masters at a steady volume using Android `DynamicsProcessing` (with `LoudnessEnhancer` fallback on Android 8.0–8.1).
* **Crossfade & Gapless Playback**: Smooth 0–12 second crossfade transitions or seamless gapless playback.
* **Playback Speed & Pitch**: Independent speed (`0.5x–2.0x`) and pitch (`0.75x–1.5x`) controls from Settings or right inside the player.
* **Sleep Timer**: Countdown or end-of-track stop with smooth volume fade-out.
* **Audio Quality & Data Saver**: Choose Auto, High Quality (320 kbps), or Data Saver (96 kbps).

### Lyrics, Driving Mode & Sharing
* **Synced Karaoke Lyrics**: Live time-synced lyrics with tap-to-seek, Vocal Ducking mode, and shareable lyric cards.
* **Driving / Car Mode**: High-contrast, screen-awake overlay with oversized controls, swipe-to-skip gestures, Up Next preview, and one-tap Voice Search.
* **Listening Snapshot & Replay**: View your top tracks, top artists, and shareable listening recap cards.

### Library, Discovery & Offline
* **Fast Discovery & Voice Search**: Personalized Home feed, Moods & Charts, multi-source search, and zero-permission system Voice Search.
* **1-Tap Playlist Import**: Import public playlists from Amazon Music, Spotify, YouTube Music, JioSaavn, or Deezer—or share links directly into Echoic.
* **Full Playlist Tools**: Create, rename, pin, reorder, search within playlists, and multi-select tracks for batch download or removal.
* **Offline Downloads**: Download single songs or whole playlists for offline listening.

### Themes & System Integration
* **Clean Themes**: Choose from *Dark*, *Warm*, *Violet*, *Ocean*, *Crimson*, or *Light*, plus *Pure Black* for OLED screens and *Artwork Colors*.
* **Home-Screen Widget**: Resizable mini-player widget with artwork, Previous, Play/Pause, Next, and Favorite buttons.
* **Built-In Update Checker**: Automatically checks GitHub Releases for newer versions and lets you download updates right from Settings.

## Privacy

* **No ads**
* **No accounts or paywalls required**
* **No analytics or tracking SDKs**
* **100% open source** under the [MIT License](LICENSE)

## Tech Stack

* **UI**: Kotlin, Jetpack Compose, Material 3
* **Audio**: AndroidX Media3 (`ExoPlayer`, `MediaSession`, `SimpleCache`), Android AudioFX (`Equalizer`, `BassBoost`, `DynamicsProcessing`, `LoudnessEnhancer`)
* **Data & Networking**: Room, Kotlinx Serialization, OkHttp, Coil
* **Testing**: JUnit 4, Robolectric, Compose UI Test

## Build & Test

Requires Android SDK 36 and JDK 17+.

```bash
./gradlew testDebugUnitTest
```

## Contributing

Contributions are welcome! Check out [CONTRIBUTING.md](CONTRIBUTING.md) to get started with pull requests, bug reports, or feature suggestions.

## License

Echoic is released under the [MIT License](LICENSE).
