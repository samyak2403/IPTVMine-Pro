# Contributing to IPTVMine Pro

Thank you for your interest in contributing to **IPTVMine Pro**! This guide outlines how to set up the project, follow codebase conventions, and submit changes.

---

## Project Modules

The Gradle build is split into the following modules:

- `:app` — Mobile application UI (Jetpack Compose, navigation, providers, downloads, settings)
- `:television` — Android TV UI (Compose for TV, D-pad focus handling, OTT screens)
- `:Player` — Shared Media3/ExoPlayer playback, PiP, watch history, Dolby Atmos, and network helpers
- `:doubletapplayerview` — Double-tap seek overlay library
- `:iptvminetimebar` — Custom Media3 seek timebar with thumbnail preview support

---

## Getting Started

1. **Fork & Clone**
   ```bash
   git clone https://github.com/samyak2403/IPTVMine-Pro.git
   cd IPTVMine-Pro
   ```
2. **Requirements**
   - Android Studio (with Kotlin & Android SDK 37 installed)
   - JDK 11+
3. **Build & Run Tests**
   ```bash
   # Windows
   .\gradlew.bat :app:testDebugUnitTest :app:compileDebugKotlin

   # macOS / Linux
   ./gradlew :app:testDebugUnitTest :app:compileDebugKotlin
   ```

---

## Coding Guidelines

- **Keep changes surgical**: Modify only the files needed for your fix or feature, and match the existing Kotlin / Compose style in that file.
- **Respect theme modes**: Support Light, Dark, and Material Black (AMOLED `#000000`) themes where applicable.
- **TV & Mobile parity**: Ensure `:Player` changes remain compatible with both touch (`:app`) and D-pad (`:television`) navigation.
- **API compatibility**: `minSdk` is `24` and `targetSdk` is `36` — guard newer Android APIs with `Build.VERSION.SDK_INT` checks or `ContextCompat` helpers.
- **No hardcoded secrets or media**: Never commit API keys, signing keystores, or copyrighted stream URLs/playlists.

---

## Reporting Bugs

1. Check [BUGS.md](BUGS.md) to see if the issue is already tracked.
2. Open a GitHub Issue with:
   - App version (`versionName` / `versionCode`) and Android device/OS version
   - Steps to reproduce
   - Relevant Logcat output or screenshots (without personal credentials/stream tokens)

---

## Submitting a Pull Request

1. Create a feature or fix branch from `master`:
   ```bash
   git checkout -b fix/your-short-description
   ```
2. Add or update unit tests when changing parsing, network, or state logic.
3. Verify compilation and unit tests pass (`:app:testDebugUnitTest :app:compileDebugKotlin`).
4. Write a clear, concise commit message and PR description explaining **what** changed and **why**.
5. If your PR resolves an issue tracked in [BUGS.md](BUGS.md), update its status to `✅ Resolved` with the target version.
