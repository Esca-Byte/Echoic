<div align="center">
  <img src="app/src/main/res/mipmap-xxxhdpi/ic_launcher_round.png" alt="Echoic App Logo" width="120" height="120" />
  <h1>Echoic</h1>
  <p><strong>Ad-free native Android music streaming with synchronized karaoke lyrics, studio DSP, offline downloads, and Driving Mode.</strong></p>
</div>

**Echoic** is an ad-free, native Android music streaming app built with Jetpack Compose, Material 3, and Media3 ExoPlayer. It delivers full-length playback, synchronized karaoke lyrics, studio-grade audio DSP, offline downloads, and effortless playlist management out of the box.

---

## Features

### Playback & Studio Audio
* **Zero-Ad Full-Length Streaming**: Background playback powered by AndroidX Media3 ExoPlayer with a 500 MB LRU disk cache and lockscreen/smartwatch notification controls.
* **5-Band Studio Equalizer & Bass Boost**: Interactive cubic-spline frequency curve, vertical studio faders, curated acoustic presets (*Studio Warmth*, *Bass Boost*, *Desi Bass*, *Vocal Clarity*, *Treble Sparkle*, *Late Night*, *Flat*), and Bass Boost.
* **Loudness Normalization (Audio Dynamics)**: Balances quiet acoustic tracks and loud masters using Android 9+ `DynamicsProcessing` (compressor + limiter + makeup gain) with automatic `LoudnessEnhancer` fallback on Android 8.0–8.1.
* **Crossfade & Gapless Playback**: Equal-power dual-player crossfade (0–12 seconds) and 0ms gapless transitions.
* **Playback Speed & Pitch Control**: Independent speed (`0.5x–2.0x`) and pitch (`0.75x–1.5x`) controls accessible from Settings and the in-player Quick Audio sheet.
* **Smart Sleep Timer**: Countdown or end-of-track stop with smooth volume fade-out.
* **Audio Quality & Data Saver**: Switch between Auto, High Quality (320 kbps), and Data Saver (96 kbps).

### Lyrics, Driving & Sharing
* **Synchronized Karaoke Lyrics**: Live time-synced lyrics with tap-to-seek, Sing-Along Vocal Ducking mode, and shareable lyric cards.
* **Driving / Car Mode**: High-contrast full-screen overlay with oversized Play/Pause, Previous/Next, Favorite, and one-tap Voice Search buttons.
* **Listening Snapshot & Echoic Replay**: Track your top artists, top songs, listening persona, and shareable Replay summary cards.

### Discovery, Library & Offline
* **Personalized Home & Taste Onboarding**: Genre and artist onboarding, Moods & Activities, Top Charts, and Time-of-Day shelves.
* **Multi-Source Search & Voice Search**: Instant search across songs, artists, and playlists with zero-permission system voice search.
* **External Playlist Import & Share Handling**: Import public playlists from Amazon Music, Spotify, YouTube Music, JioSaavn, or Deezer—or share links directly into Echoic.
* **Library & Playlist Management**: Create, rename, pin, reorder, search within playlists, and multi-select tracks for batch downloads or removal.
* **Offline Downloads & Cache Manager**: Download individual songs or entire collections for offline playback, and monitor/clear audio & artwork caches without touching offline downloads.

### Personalization & System Surfaces
* **Studio Themes**: 6 curated palettes (*Obsidian Studio*, *Champagne Vinyl*, *Midnight Velvet*, *Nordic Frost*, *Crimson Velvet*, *Paper Daylight*), True OLED Pure Black mode, and Dynamic Artwork Tint.
* **Home-Screen Widget**: Resizable mini-player widget with artwork, Play/Pause, Previous, Next, and Favorite controls synced to your active Echoic theme.
* **In-App Update Checker**: Checks [GitHub Releases](https://github.com/Esca-Byte/Echoic/releases) for newer versions and surfaces release notes in Settings.

---

## Tech Stack

* **Language & UI**: Kotlin, Jetpack Compose, Material 3, dynamic 90/120/144Hz display support
* **Audio & Media**: AndroidX Media3 (`ExoPlayer`, `MediaSession`, `SimpleCache`), Android AudioFX (`Equalizer`, `BassBoost`, `DynamicsProcessing`, `LoudnessEnhancer`)
* **Persistence & Networking**: Room, SharedPreferences + Kotlinx Serialization, OkHttp, Coil
* **Testing**: JUnit 4, Robolectric, Compose UI Test (`testDebugUnitTest`)

---

## Requirements

* **Android**: API 26 (Android 8.0) – API 36
* **Build Tools**: JDK 17+ / Android Studio, Android SDK 36

---

## Running Tests & Building

Run unit and Compose UI tests:

```bash
./gradlew testDebugUnitTest
```

Latest APKs are published on the [Releases](https://github.com/Esca-Byte/Echoic/releases) page.
