# Contributing to Echoic

Thank you for your interest in contributing to **Echoic**! Bug reports, feature ideas, UI improvements, translations, and pull requests are all welcome.

## How to Contribute

1. **Fork the repository** and create a feature branch from `main`:
   ```bash
   git checkout -b feat/your-feature-name
   ```
2. **Make your changes** following the existing Kotlin & Jetpack Compose architecture:
   * UI screens live in `app/src/main/java/com/example/ui/screens/`
   * Reusable components live in `app/src/main/java/com/example/ui/components/`
   * Playback & audio DSP live in `app/src/main/java/com/example/service/PlaybackService.kt`
   * State & persistence live in `app/src/main/java/com/example/ui/viewmodel/` and `data/`
3. **Run unit & UI tests** before opening a PR:
   ```bash
   ./gradlew testDebugUnitTest
   ```
4. **Open a Pull Request** describing what changed, why it helps, and attach before/after screenshots for UI updates.

## Reporting Bugs & Requesting Features

* Check existing [Issues](https://github.com/Esca-Byte/Echoic/issues) first so we don't duplicate reports.
* Use the provided Bug Report or Feature Request issue templates and include your Android version, device model, and steps to reproduce.

## Design & Product Guidelines

* Keep Echoic **zero-ad, tracker-free, and fast**.
* Keep UI copy simple, human, and free of unnecessary jargon.
* Maintain accessible touch targets (`48dp` minimum) and smooth 90/120Hz scrolling.
