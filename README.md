# 📺 IPTVMine Pro

<p align="center">
  <img src="https://img.shields.io/badge/Version-v1.1.6-00C2E0.svg?style=for-the-badge" alt="Version v1.1.6" />
  <img src="https://img.shields.io/badge/Unit_Tests-108_%2F_108_Passing-10B981.svg?style=for-the-badge" alt="Unit Tests 108 / 108 Passing" />
  <a href="https://developer.android.com/"><img src="https://img.shields.io/badge/Android-API_24%2B-3DDC84.svg?style=for-the-badge&logo=android&logoColor=white" alt="Android API 24+" /></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-MIT-16A34A.svg?style=for-the-badge" alt="License MIT" /></a>
  <br />
  <a href="https://kotlinlang.org/"><img src="https://img.shields.io/badge/Kotlin-2.4.21-7F52FF.svg?style=for-the-badge&logo=kotlin&logoColor=white" alt="Kotlin 2.4.21" /></a>
  <a href="https://developer.android.com/jetpack/compose"><img src="https://img.shields.io/badge/Jetpack_Compose-BOM_2026.09.00-0D9488.svg?style=for-the-badge&logo=android&logoColor=white" alt="Jetpack Compose BOM 2026.09.00" /></a>
  <a href="https://developer.android.com/guide/topics/media/media3"><img src="https://img.shields.io/badge/AndroidX_Media3-1.11.1-2563EB.svg?style=for-the-badge&logo=exoplayer&logoColor=white" alt="AndroidX Media3 1.11.1" /></a>
</p>

> [!WARNING]
> **This project is currently under construction.** Features are being actively developed, and some parts of the codebase might be unstable.

> [!IMPORTANT]
> **Disclaimer**: IPTVMine Pro App does not host, store, or provide any media content. It is not affiliated with or connected to any external providers or extensions. All content accessed through the app is managed and sourced directly by the user via third-party tools or integrations. IPTVMine Pro has no control over it.

IPTVMine Pro is a premium, versatile, and high-performance Android IPTV application built with modern Android development paradigms. It enables users to stream Live TV, Movies, and TV Shows by integrating standard M3U playlists and advanced Vega-compatible JavaScript/TypeScript provider extensions.

> [!NOTE]
> **Origin Project**: Looking for a simple standalone M3U8 player? Check out [samyak2403/M3U8-video-Player](https://github.com/samyak2403/M3U8-video-Player) — my very first project built for M3U8 video playback, which laid the groundwork for **IPTVMine Pro**.

<p align="center">
  <a href="https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22com.samyak.iptvminepro%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2Fsamyak2403%2FIPTVMine-Pro%22%2C%22author%22%3A%22samyak2403%22%2C%22name%22%3A%22IPTVMine%20Pro%22%7D"><img src="assets/badge_obtainium.png" height="64" alt="Get it on Obtainium" /></a>
  <a href="https://f-droid.org/packages/com.samyak.iptvminepro/"><img src="assets/badge_fdroid.png" height="64" alt="Get it on F-Droid" /></a>
</p>

---

## 🎨 Screenshot Galleries

### Mobile App UI
<p align="center">
  <img src="Screenshot/mobile/1.png" width="30%" alt="Home Screen" />
  <img src="Screenshot/mobile/2.png" width="30%" alt="Provider Selection" />
  <img src="Screenshot/mobile/3.png" width="30%" alt="Movie Detail" />
</p>

### Android TV UI
<p align="center">
  <img src="Screenshot/television/1.png" width="48%" alt="TV Dashboard" />
  <img src="Screenshot/television/2.png" width="48%" alt="TV Playback & Series Details" />
</p>

---

## ⚙️ Architecture & Module Breakdown

The project is structured as a multi-module Gradle project to enforce clean separation of concerns, improve build speeds, and share playback/scraping modules between the Mobile and Android TV apps.

```mermaid
graph TD
    subgraph UI Modules
        App[Mobile App Module :app]
        TV[Android TV Module :television]
    end
    
    subgraph Shared Core
        Player[Media Playback Module :Player]
        DTPV[Double-Tap Seek library :doubletapplayerview]
    end

    subgraph Content Engines
        M3U[M3U Parser / Playlists]
        Vega[Vega JavaScript Extension Runner]
    end

    App --> Player
    TV --> Player
    Player --> DTPV
    App --> Vega
    TV --> Vega
    App --> M3U
    TV --> M3U
```

### Module Descriptions
- **[:app](file:///c:/Users/ADMIN/AndroidStudioProjects/IPTVMine-Pro/app/)**: The main phone/tablet client built using Jetpack Compose, containing provider configurations, watch history, downloads, search, and device pairing setups.
- **[:television](file:///c:/Users/ADMIN/AndroidStudioProjects/IPTVMine-Pro/television/)**: A tailored Android TV Leanback/TV-Compose app optimized for D-pad navigation, featuring weather forecast screens, custom pairing receivers, and dynamic layouts.
- **[:Player](file:///c:/Users/ADMIN/AndroidStudioProjects/IPTVMine-Pro/Player/)**: A shared media playback library wrapper for AndroidX Media3 (ExoPlayer) with PiP (Picture-in-Picture) lifecycle support.
- **[:doubletapplayerview](file:///c:/Users/ADMIN/AndroidStudioProjects/IPTVMine-Pro/doubletapplayerview/)**: Custom Compose component providing YouTube-like double-tap-to-seek overlays on top of the media controller.

---

## 🚀 Key Features

### 📱 Mobile Experience
- **Live TV Streaming**: Load massive M3U playlists with rapid group filtering, quick search, and category list UI.
- **VOD Catalogs**: Categorized movies and TV shows gathered from active provider channels.
- **Local Downloads**: Manage offline VOD downloads with progress tracking and storage control.
- **Watch History & Bookmarks**: Keep track of recently played channels, movies, and current playback resume positions.
- **Mobile-TV Pairing**: Scan and pair with your Android TV module to synchronize and cast provider content.
- **Optional Shizuku System Integrations**: When [Shizuku](https://shizuku.rikka.app/) is active, IPTVMine Pro unlocks rootless privileged capabilities beyond standard app permissions:
  - **System-Wide Private DNS (DoT)** (`Settings > More Settings > DNS over HTTPS`): Apply Cloudflare, Google, AdGuard, or custom DNS-over-TLS hostnames globally across WebView and Android TV (where system Private DNS settings are often hidden).
  - **Doze & Background Whitelist** (`Settings > More Settings > Unrestricted Background`): Exempt background downloads and streaming from Doze/AppOps throttling without root.
  - **Playback & System Diagnostics** (`Settings > Help > Report a Bug`): Capture redacted recent `logcat` output across media/network layers for bug reports.
  - **Silent In-App Updates** (`Settings > About App`): Stream GitHub Release APKs via Shizuku without installer prompts (falls back to browser download when Shizuku is inactive).

### 📺 Android TV Experience (`television`)
- **Leanback Engine & Compose**: Fluid 10ft user interface tailored for standard remote control D-pads.
- **Universal Search**: On-screen keyboard for looking up channels and series across all scrapers.
- **Integrated Speed Test**: Measure real-time network download speeds and latency straight from your TV.
- **Weather Dashboard**: Full Compose-based weather forecast widget showing current weather parameters and upcoming days' outlook.
- **Smart Episode Filtering**: Clean, filtered lists of episodes that automatically hide warning messages and dead scraper links.

### 🌐 Advanced Extension Engine (Vega Scrapers)
- Uses a headless JS/TS WebView bridge to execute custom external scrapers securely.
- **Automatic Playback**: Resolves streams dynamically and starts the highest-quality source first.
- **Resilient Execution**: Implements a 3-attempt JS evaluation retry loop with automatic WebView re-creation on scrapes that timeout.
- For performance benchmarks, speed improvements, and old vs new code comparisons, see [SPEED_COMPARISON.md](SPEED_COMPARISON.md).

---

## 🛠 Tech Stack

- **Language**: [Kotlin](https://kotlinlang.org/)
- **UI Framework**: [Jetpack Compose](https://developer.android.com/jetpack/compose) & [Compose for TV](https://developer.android.com/develop/ui/compose/tv)
- **Media Engine**: [AndroidX Media3 (ExoPlayer)](https://developer.android.com/guide/topics/media/media3)
- **Networking**: [OkHttp](https://square.github.io/okhttp/) & [Gson](https://github.com/google/gson)
- **Async Execution**: [Kotlin Coroutines](https://kotlinlang.org/docs/coroutines-overview.html) & Flow
- **Image Loading**: [Coil](https://coil-kt.github.io/coil/)
- **Animations**: [Lottie for Compose](https://github.com/airbnb/lottie-android)
- **Privileged System Integration (Optional)**: [Shizuku API](https://github.com/RikkaApps/Shizuku-API) (System Private DNS, Doze Whitelist, Logcat Diagnostics, Silent Updates)

---

## 🏁 Getting Started

### Prerequisites
- Android Studio Ladybug/Meerkat or newer.
- JDK 17 configured in Android Studio Gradle settings.
- Android SDK 24+ (Minimum SDK) / SDK 36 (Target SDK).

### Installation & Run

1. Clone this repository:
   ```bash
   git clone https://github.com/samyak2403/IPTVMine-Pro.git
   ```
2. Open Android Studio and import the directory.
3. Gradle Sync the project.
4. Select your run configuration target:
   - **`app`**: To run the mobile/tablet client.
   - **`television`**: To run the Android TV client (use an Android TV Emulator or physical TV box with Developer Options enabled).

---

## 🐞 Bugs, Testing & Contributions

We track active defects and code health details in [BUGS.md](BUGS.md). Feel free to refer to it for API compatibility considerations and known lifecycle issues.

- To submit bug reports, navigate to **Settings > Bug Report** in the mobile app, or open a GitHub issue.
- Maintainers can review ongoing issues in [BUGS.md](BUGS.md)'s defect registry before submitting Pull Requests.

---
*Built with ❤️ for the Android & IPTV Developer Community.*
