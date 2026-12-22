# IPTVMine Pro — Release Notes

## Version 1.1.7 (versionCode 17)

### What's New

#### Player UI Redesign & Overlays
- **Side-Panel Overlays**: Redesigned the Media3 controller with right-side overlays for **Speed**, **Subtitle / Audio** (with normalized language labels via `TrackLabelFormatter`), **Quality** (`QualityChoice` multi-quality switching), and **Episodes**, and removed the redundant top-bar audio/subtitle buttons.
- **Per-Episode Screenshots & Synopses**: Forwarded episode thumbnails and descriptions from providers, Cinemeta, and TVMaze into `PlayerActivity`'s **Episodes** overlay with an `LruCache` bitmap cache.
- **Google Cast Support**: Added `CastOptionsProvider`, `media3-cast` (`CastPlayer`), MediaRoute button wiring, and volume/session synchronization.

#### Playback & Provider Engine
- **NextLib 1.12.0-rc01-0.20.0**: Upgraded `nextlib-media3ext` with FFmpeg decoder, subtitle, and container fallbacks.
- **JS Module Self-Healing**: Added `VegaCookieUtils.isValidJsModule` checks, atomic `.tmp` cache writes, `__vegaExecModule` error eviction, and `__vegaResolveExport` guards to eliminate corrupted cache `SyntaxError` / `TypeError: fn is not a function` failures.

#### Documentation & Community
- **Download Badges**: Added Obtainium and F-Droid download badges in `README.md` (`assets/badge_obtainium.png`, `assets/badge_fdroid.png`).
- **Contributors Polish**: Styled the Bug Hunter badge with an amber shine and unified contributor pill sizing.

---

## Version 1.1.6 (versionCode 16)

### What's New

#### Shizuku System Integrations (Rootless Privileged Tools)
- **System-Wide Private DNS (DoT)**: Configure Android's global Private DNS (`one.one.one.one`, `dns.google`, `dns.adguard-dns.com`, or a validated custom hostname) directly from **Settings > More Settings > DNS over HTTPS** via Shizuku—extending encrypted DNS to WebView and Android TV without root.
- **Unrestricted Background & Doze Whitelist**: Toggle battery optimization exemption (`deviceidle` whitelist and `RUN_ANY_IN_BACKGROUND`) under **Settings > More Settings > Power & Background (Shizuku)** to keep background downloads and streaming active.
- **Playback & System Diagnostics**: Attach recent `logcat` logs (with automatic redaction for tokens, cookies, passwords, and authorization headers) directly in **Settings > Help > Report a Bug**.
- **ABI-Aware Silent Updater**: `ShizukuAppUpdater` now selects release APKs matching the device's `SUPPORTED_ABIS` with a `universal` fallback and enforces `https://` download URLs.

#### Favourites, Playlist & Settings Redesign
- **Quick-Access Row**: Added a 3-card quick-access row at the top of **Settings** for **Downloads**, **Watch History**, and **Playlist**.
- **Playlist & Favourites**: Added **Playlist** and **Favourites** screens plus a Favourite heart toggle next to the `MOVIE` / `SERIES` badge on movie and series detail screens.
- **Cleaner Settings Organization**: Organized settings into dedicated **Theme Settings**, **More Settings**, **Legal**, **Help**, and **Contributors** / **Developer Profile** screens, and removed the inline Startup Tab card and `IMDb:` badge clutter.
- **Automatic Provider Labels**: Added structural `ProviderLabelResolver` detection for user-added provider URLs.

---

### Fixes & Improvements
- **Automatic Playback Recovery (`BUG-019`)**: Added network connectivity monitoring and automatic recovery when connection drops during playback.
- **Download Slot Cleanup (`BUG-021`)**: Cancelling downloads now properly aborts active network calls and frees queue slots.
- **Series Watch Progress & Resume**: Improved overall series watch progress calculation, per-episode progress badges, next-episode advancement, and Resume action placement.
- **Bug Reporting & Theme Polish**: Improved Dark Mode switch/card contrast and structured email bug reports.

---

### Build & APK Optimization
- **R8 Code & Resource Shrinking**: Enabled `isMinifyEnabled`, `isShrinkResources`, R8 optimization, and `en` resource locale filtering for release builds.
- **ABI Product Flavors**: Added `universal`, `arm64`, and `x86_64` flavors outputting `IPTVMinePro-<versionName>-<baseName>.apk`.
