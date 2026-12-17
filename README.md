<div align="center">

<img src="docs/logo.png" alt="VZDM+ Logo" width="128" height="128" />

# VZDM+

**Smart Multi-Thread Android Download Manager, GeckoView (Firefox) Privacy Browser & Hardware-Accelerated Media3 Player**

[![Release](https://img.shields.io/github/v/release/Ceyhee/VZDM-Plus?include_prereleases&style=for-the-badge&color=0ea5e9)](https://github.com/Ceyhee/VZDM-Plus/releases/latest)
[![Platform](https://img.shields.io/badge/Android-8.0%2B%20(API%2026%2B)-3DDC84?style=for-the-badge&logo=android&logoColor=white)](https://developer.android.com/)
[![Architecture](https://img.shields.io/badge/ABI-arm64--v8a-1f2937?style=for-the-badge)](https://github.com/Ceyhee/VZDM-Plus/releases/latest)
[![Engine](https://img.shields.io/badge/GeckoView-Firefox%20Engine-FF7139?style=for-the-badge&logo=firefox&logoColor=white)](https://mozilla.github.io/geckoview/)
[![License](https://img.shields.io/github/license/Ceyhee/VZDM-Plus?style=for-the-badge&color=6366f1)](LICENSE)

[Download Latest APK](https://github.com/Ceyhee/VZDM-Plus/releases/latest) • [Features](#-key-features) • [Architecture](#-architecture) • [Build from Source](#-building-from-source) • [Changelog](CHANGELOG.md)

</div>

---

## Overview

**VZDM+** (`com.vzdm.plus`) is an all-in-one Android download manager, privacy-focused web browser, and built-in media streaming player engineered in pure Android Java. It combines an adaptive multi-connection HTTP/HLS/DASH transfer engine with Mozilla **GeckoView** (bundled **uBlock Origin** + **DNS-over-HTTPS**) and an **AndroidX Media3 ExoPlayer** studio—designed around a clean, customizable AMOLED-ready UI with zero bloat.

---

## Key Features

### Adaptive Smart Download Engine
- **Dynamic Multi-Thread Chunking**: Splits supported files into parallel byte-range chunks (`ChunkPlanner` & `AdaptiveController`) with live per-segment progress visualization (`SegmentView`).
- **Universal Media & Stream Support**: Direct HTTP/HTTPS, **HLS (`.m3u8`)** encrypted/unencrypted playlists (`HlsPlaylist`), **MPEG-DASH (`.mpd`)** fMP4 streams (`DashPlaylist`), and direct **YouTube** stream resolution (`YoutubeStreamExtractor` with bounded-range chunked transfer).
- **Unified DNS-over-HTTPS (RFC 8484)**: Built-in wireformat DoH resolver (`HttpCore`) shared across Downloader, Player, Browser, and Favicon Cache—eliminating ISP DNS hijacking or `text/html` redirect traps.
- **Instant Pause & Transparent Resume**: Zero-delay pause UI, automatic CDN token refresh on `403/410`, live skip-progress status on non-Range servers, and safety confirmation dialogs before pausing/resuming non-Range transfers.
- **Intent & Share Integration**: Accepts links directly via Android Share (`ACTION_SEND`), text selection (`PROCESS_TEXT`), and browser download handoff (`ExternalDownloadActivity`).

### Built-In GeckoView (Firefox) Privacy Browser
- **Bundled uBlock Origin**: Full built-in uBlock Origin extension with 72 locales, quick shield toggle, per-site whitelist, and dashboard access.
- **Intelligent Media Sniffer & HD Image Resolver**: `vzdm-helper` WebExtension captures clean playable/downloadable video streams (filtering raw `.m4s`/`.ts` segments and HTML responses), forwards active tab `Cookie`, `Referer`, `Origin`, and `User-Agent` headers, and upgrades thumbnail images to full HD (`ImageHdResolver`).
- **iOS Control Center-Style Browser Menu**: Bento-grid control center menu with drag-and-drop customization, quick toggles, and instant shield controls.
- **Customizable Home & Shortcuts**: Drag-and-drop shortcut grid with 2x2 folders, multi-select batch actions (Edit / Move to Folder / Delete), atomic crash-safe storage with mirror recovery (`BrowserStore`), and custom wallpaper/blur/dimming support.
- **External App Detection with Safety Confirmation**: 4-layer Android 11+ external app detector (`ExternalAppHelper`) with an address-bar indicator and confirmation bottom sheet to prevent accidental app switches.
- **Unified Browser Search**: Quick search across open tabs, bookmarks, browsing history, and live web suggestions (`SearchSuggestClient`).

### Hardware-Accelerated VZDM Player (Media3 ExoPlayer)
- **Zero-Copy Hardware Overlay (`SurfaceView`)**: Lightweight playback with automatic `H.264` hardware priority and codec fallback.
- **Dual-Track & Adaptive Streaming**: Plays HLS, DASH, progressive MP4/WebM, and YouTube dual-track video+audio (`MergingMediaSource`) with bounded-range HTTP 206 streaming.
- **Live Video Filters & Audio Boost**: 8 visual presets (`Normal`, `Vivid`, `Bioskop`, `Anime`, `Hangat`, `Sejuk`, `Malam`, `Monokrom`), real-time sliders (Brightness, Contrast, Saturation, Color Temperature, Blue Light Filter), horizontal mirror flip, `LoudnessEnhancer` (100%–200%), playback speed (`0.25x–3.0x`), quality picker, sleep timer, and Picture-in-Picture (PiP).
- **Fullscreen Handoff**: Automatically suggests switching web fullscreen videos into VZDM Player at the exact current timestamp.

### Unified UI Studio & Complete Backup v2
- **True Pitch-Black AMOLED (`#000000`) & Full Color Customization**: 8 base themes, 22+ accent colors + custom HEX, full toolbar/dock/address-bar/card color overrides, and a sticky **3-mode Live Preview** (`Beranda` / `Menu CC` / `Unduhan`) inside the unified **Tampilan, UI & Tata Letak** settings hub.
- **Backup & Restore v2 (`BackupManager`)**: Exports and restores 100+ settings, layout presets, shortcuts/folders, bookmarks, whitelist, history, downloads, and custom wallpaper—plus a sanitized **Default Preset** export mode that strips personal cookies, logins, and browsing data.

---

## Installation

1. Open the [**Releases**](https://github.com/Ceyhee/VZDM-Plus/releases/latest) page.
2. Download **`VZDM+.apk`** (`arm64-v8a`, Android 8.0 / API 26+).
3. Allow installation from unknown sources if prompted, then install.

> **Verify APK Integrity**: Each release includes a `SHA-256` checksum so you can verify the downloaded APK before installing.

---

## Architecture

VZDM+ is organized as a lean, single-module Android application (`app/src/main/java/com/vzdm/plus/`) with zero heavy UI frameworks:

| Layer | Key Classes | Responsibility |
| :--- | :--- | :--- |
| **Download Core** | `DownloadEngine`, `SmartTransferRunner`, `HttpCore`, `ChunkPlanner`, `AdaptiveController`, `DownloadService`, `DownloadStore` | Parallel byte-range transfers, RFC 8484 DoH, adaptive thread scaling, foreground sync service, persistent queue |
| **Stream Parsers** | `HlsPlaylist`, `DashPlaylist`, `YoutubeStreamExtractor`, `ImageHdResolver` | HLS/DASH manifest parsing, YouTube Innertube extraction & bounded-range chunking, HD image resolution |
| **Browser Engine** | `BrowserEngine`, `BrowserView`, `BrowserStore`, `ExternalAppHelper`, `FaviconCache`, `SearchSuggestClient` | GeckoView runtime, uBlock Origin & `vzdm-helper` bridge, tabs/bookmarks/history/shortcuts, external app detection |
| **Media Player** | `VzdmPlayerActivity` | Media3 ExoPlayer, live color/filter controls, audio boost, quality selector, PiP |
| **UI & Settings** | `MainActivity`, `Settings`, `SettingsView`, `SettingsActivity`, `BackupManager`, `Ui`, `Icons`, `AppDialog`, `AddDownloadDialog` | Unified UI studio with live preview, theming/AMOLED engine, Backup/Restore v2, custom dialogs |

---

## Building from Source

### Prerequisites
- **JDK 11+** (recommended JDK 17 or 21)
- **Android SDK** with `compileSdk 37` (or matching installed SDK platform) and Build Tools
- **Gradle 9.9.3** (included via `./gradlew` / `gradlew.bat`)

### Build Steps

1. Clone the repository:
   ```bash
   git clone https://github.com/Ceyhee/VZDM-Plus.git
   cd VZDM-Plus
   ```
2. Configure your Android SDK path in `local.properties`:
   ```properties
   sdk.dir=/path/to/Android/Sdk
   ```
3. Build a debug APK:
   ```bash
   ./gradlew :app:assembleDebug
   ```
4. *(Optional)* Build a signed release APK by supplying keystore properties in `local.properties` (never committed) or environment variables (`VZDM_STORE_FILE`, `VZDM_STORE_PASSWORD`, `VZDM_KEY_ALIAS`, `VZDM_KEY_PASSWORD`):
   ```properties
   vzdm.storeFile=/path/to/your-release.jks
   vzdm.storePassword=your-store-password
   vzdm.keyAlias=your-key-alias
   vzdm.keyPassword=your-key-password
   ```
   Then run:
   ```bash
   ./gradlew :app:assembleRelease
   ```
   The generated APK is located at `app/build/outputs/apk/release/`.

---

## Tech Stack & Acknowledgments

- [**Mozilla GeckoView**](https://mozilla.github.io/geckoview/) — Modern Firefox rendering engine for Android
- [**uBlock Origin**](https://github.com/gorhill/uBlock) — Wide-spectrum content blocker bundled directly in browser assets
- [**AndroidX Media3 (ExoPlayer)**](https://developer.android.com/media/media3) — Adaptive HLS, DASH, and progressive media playback
- [**OkHttp 4**](https://square.github.io/okhttp/) — HTTP/2 networking backbone with custom DoH integration

---

## License

This project is licensed under the **MIT License** — see the [LICENSE](LICENSE) file for details.
