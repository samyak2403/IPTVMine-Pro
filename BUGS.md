# Project Bug Analysis & Tracking Registry

This document records the results of static code analysis, security/compatibility review, and defect tracking for the IPTVMine Pro project.

---

## 📊 Project Health Overview

- **Current Version**: `1.1.5` (`versionCode = 15`)
- **Build & Unit Test Status**: 🟢 **SUCCESSFUL**
  - Verified via `.\gradlew.bat :app:testDebugUnitTest :app:compileDebugKotlin`.
- **Compile SDK Version**: `37`
- **Min SDK Version**: `24` (Android 7.0)
- **Target SDK Version**: `36`
- **Core Architectures**: MVVM, Jetpack Compose, Kotlin Coroutines, AndroidX Media3 (ExoPlayer) + `nextlib-media3ext`, Headless WebView JS Bridge.

---

## 🔍 Resolved Architectural & Compatibility Risks

The following previously identified risks have been fixed in the codebase:

1. **PiP Broadcast Registration Compatibility (`PlayerActivity.kt`)** — **Resolved**
   - [PlayerActivity.kt](file:///c:/Users/ADMIN/AndroidStudioProjects/IPTVMine-Pro/Player/src/main/java/com/samyak/player/PlayerActivity.kt#L3089) now uses `androidx.core.content.ContextCompat.registerReceiver(...)` so `RECEIVER_NOT_EXPORTED` is handled safely on Android 12 and lower (`minSdk 24`).
2. **Pending WebView JS Callbacks on Runner Destruction (`VegaProviderRunner.kt`)** — **Resolved**
   - [VegaProviderRunner.kt](file:///c:/Users/ADMIN/AndroidStudioProjects/IPTVMine-Pro/app/src/main/java/com/samyak/iptvminepro/provider/VegaProviderRunner.kt#L2533-L2577) now calls `bridge.clearPendingCallbacks()` inside `destroy()` so suspended `evalJsAsync` coroutines fail fast instead of waiting for the full timeout.
3. **Settings Navigation & Legal Screens (`SettingsScreen.kt`)** — **Resolved**
   - [SettingsScreen.kt](file:///c:/Users/ADMIN/AndroidStudioProjects/IPTVMine-Pro/app/src/main/java/com/samyak/iptvminepro/ui/screens/settings/SettingsScreen.kt#L377-L445) routes Bug Report to `BugReportScreen` and Privacy Policy / Terms & Conditions / Disclaimer to `LegalDocumentScreen` (`onNavigateToLegal("privacy" | "terms" | "disclaimer")`).

---

## 🛠 Remaining Functional Gaps

### 1. Network State Adaptability
*File location: [PlayerActivity.kt](file:///c:/Users/ADMIN/AndroidStudioProjects/IPTVMine-Pro/Player/src/main/java/com/samyak/player/PlayerActivity.kt#L1326)*
* **ExoPlayer Auto-Pause/Resume on Connectivity Change**:
  The player configures `setHandleAudioBecomingNoisy(true)` for audio output changes, but does not register a `ConnectivityManager.NetworkCallback` listener. If a user transitions between Wi-Fi and cellular or loses connectivity, active streams may stall without an immediate connectivity prompt or automatic retry when the network returns.

---

## 📋 Active Bug & Defect Registry

This table logs runtime errors, UI defects, and resolved issues.

| Bug ID | Description | Component | Severity | Status | Target Fix Version |
| :--- | :--- | :--- | :--- | :--- | :--- |
| BUG-001 | Clicking movie cards from HDHub4u extension opens empty details screen. | Scraper / VegaProviderRunner | High | Resolved | v1.0.1 |
| BUG-002 | "Decoder failed" playback error for 10-bit HEVC on devices lacking Main 10 hardware decoder. | Player / ExoPlayer | High | Resolved | v1.1.2 |
| BUG-003 | Tab-switching overlap on main navigation screens. | UI / Navigation | Medium | Resolved | v1.1.4 |
| BUG-004 | Multi-episode resolution failures in Vega Cheerio shim and provider runners. | Scraper / VegaProviderRunner | High | Resolved | v1.1.5 |
| BUG-005 | Low card and badge contrast in dark mode on `ExtensionsScreen` and `ProviderListScreen`. | UI / Theme | Low | Resolved | v1.1.5 |

---

### BUG-002 Details: 10-bit HEVC Playback Decoder Failure
- **Symptoms**: Videos encoded as HEVC Main 10 (10-bit, e.g., `video/hevc, hvc1.2.4.L93.90, 10bit Luma, 10bit Chroma`) fail with `ERROR_CODE_DECODING_FAILED` (`format_supported=NO_EXCEEDS_CAPABILITIES`, `MediaCodecVideoDecoderException: Decoder failed: c2.goldfish.hevc.decoder` / Error 0xe) on Android Emulator or devices without a hardware Main 10 decoder.
- **Root Cause**: Device hardware decoder (e.g., emulator goldfish HEVC codec or older chipset) does not support HEVC Main 10 (10-bit profile). Default Media3 setup lacked software fallback decoders and failed abruptly without fallback or graceful user error recovery.
- **Fix**:
  1. Integrated `nextlib-media3ext` FFmpeg software video decoder fallback (`NextRenderersFactory` with `EXTENSION_RENDERER_MODE_ON` and `setEnableDecoderFallback(true)`).
  2. Configured `DefaultTrackSelector` with `setExceedRendererCapabilitiesIfNecessary(false)` to prevent selecting unplayable video tracks when alternative playable tracks exist.
  3. Added `isHevcMain10Supported()` capability detector helper in `:Player`.
  4. Extended `Player.Listener.onPlayerError` and `handlePlayerError` in `PlayerActivity` to catch `ERROR_CODE_DECODING_FAILED`, `ERROR_CODE_DECODER_INIT_FAILED`, and `ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES`, logging with tag `PlayerActivity` and presenting a D-pad focusable dialog offering to open the stream in an external player (VLC/MX Player) or close.

---

## 📝 Bug Reporting Guidelines

To add a new bug to this registry:
1. Assign a sequential **Bug ID** (e.g., `BUG-001`).
2. Provide a descriptive summary, including specific steps to reproduce and the target device context.
3. Classify **Severity** (`Low`, `Medium`, `High`, `Critical`).
4. Set **Status** to `New`, `In Progress`, or `Resolved`.
5. Link relevant source code files or log traces where applicable.
