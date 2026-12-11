# Product

<!-- impeccable:product-schema 1 -->

## Platform

android

## Users

Everyday music listeners and sing-along / lyrics-focused listeners seeking ad-free, full-length music streaming on Android. Currently aimed at a personal and small beta audience ahead of any broader public Play Store release.

## Product Purpose

Deliver a high-performance, zero-ad Android music streaming experience with full-length playback, synchronized karaoke lyrics, studio-grade audio customization, and effortless library and playlist management.

## Positioning

Unlike mainstream ad-supported or subscription-gated streaming apps, Echoic combines zero-ad, no-paywall full-length streaming out of the box with built-in 5-band Studio EQ and speed controls, a smart sleep timer, synchronized karaoke lyrics, shareable Listening Snapshot / Echoic Replay cards, voice search, and external playlist import (including Amazon Music playlists).

## Operating Context

Used on Android phones (Android 8.0 / API 26 through API 36) across active browsing, hands-free voice search, background/lockscreen listening via Media3 notifications and smartwatch controls, home-screen mini-player widget control, bedtime listening (Smart Sleep Timer), and sharing playlists or Listening Snapshot / Echoic Replay cards.

## Capabilities and Constraints

- **Core playback & audio**: Media3 ExoPlayer-backed background `PlaybackService`, full-length zero-ad streaming, 5-band Studio Equalizer & playback speed controls, Smart Sleep Timer, Audio Quality & Data Saver settings.
- **Discovery & library**: Taste onboarding (`TasteOnboardingScreen`), Moods & Activities, Top Charts & Trending, Liked Tracks, local Room/DataStore persistence, voice search, Amazon Music playlist import, and incoming Android share-intent handling.
- **Lyrics & social sharing**: Synchronized karaoke lyrics (`Synced Lyrics` tab), Listening Snapshot card, and shareable Echoic Replay sheet.
- **System surfaces**: Home-screen `MiniPlayerWidgetProvider`, `EchoicMediaNotificationProvider` lockscreen/notification controls, and Firebase Auth/Firestore/AI integration.
- **Technical & business constraints**: Native Android Jetpack Compose + Material 3 app (`minSdk = 26`, `targetSdk = 36`); must remain ad-free with no intrusive paywalls.

## Brand Commitments

- **Product name**: Echoic (clean up leftover legacy `Somify` references such as theme/package naming in UI-facing contexts if surfaced; keep Android `applicationId` intact for existing builds).
- **Existing brand & typography assets**: `app/src/main/res/drawable/spiral_logo.png`, `app/src/main/res/font/inter.ttf`, `plus_jakarta_sans.ttf`, and `jetbrains_mono.ttf`.

## Evidence on Hand

- Product summary and capabilities in `app/src/main/res/values/strings.xml`.
- Existing Android Compose screens and components in `app/src/main/java/com/example/ui/` (`HomeScreen.kt`, `LibraryTabScreen.kt`, `TasteOnboardingScreen.kt`, `PlayerComponents.kt`, `StudioEqualizerComponents.kt`, `AudioQualitySettingsCard.kt`, `EchoicReplaySheet.kt`, `ListeningSnapshotCard.kt`) and home-screen widget in `app/src/main/res/layout/widget_mini_player.xml`.

## Product Principles

1. **Zero-ad, un-gated listening**: Keep full-length playback and core listening tools free of ads and intrusive paywalls.
2. **Sing-along and sound control built in**: Treat synchronized lyrics, 5-band Studio EQ, speed control, and the Smart Sleep Timer as first-class listening controls rather than hidden extras.
3. **Instant continuation everywhere**: Keep playback seamless across the app, home-screen mini-player widget, lockscreen notification controls, and incoming share links.
4. **Personal taste and low-friction library building**: Respect listener preferences from onboarding through fast voice search and external playlist import.
