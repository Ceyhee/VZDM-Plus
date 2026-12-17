# Changelog

All notable changes to **VZDM+** (`com.vzdm.plus`) are documented in this file.

## [5.1+] - 2026-12-17
### Changed
- Applied refined default UI, theme, browser layout, dock, Control Center menu, player, and download engine configuration out of the box (verified 100% free of personal cookies, logins, shortcuts, bookmarks, history, or downloads).
- Updated reset actions (`Reset Tampilan`, `Reset UI Browser`, and `Clear Data` defaults) to match the new official v5.1+ profile.
- Externalized release signing configuration in `app/build.gradle` to read from `local.properties` or environment variables for secure open-source builds.

## [5.0+]
### Added
- **Backup & Restore v2**: Full export/import of 100+ settings, layout customizations, wallpaper (up to 4 MB), shortcuts/folders, bookmarks, whitelist, history, and downloads, plus sanitized **Default Preset** export & copy-to-clipboard JSON.
- **iOS Control Center-Style Browser Menu & Shield**: Redesigned browser menu and uBlock shield with Bento grid cards and live **Drag-and-Drop** customization for both the Browser Menu and Dock.
- **Unified Settings Hub + Sticky Live Preview**: Consolidated 11 settings folders into 6 structured hubs, led by **Tampilan, UI & Tata Letak** with a 3-mode live preview (`Beranda`, `Menu CC`, `Unduhan`) and root settings search.
- **Unified Browser Search**: Global search sheet plus inline search inside Tabs, Bookmarks, and History sheets.

## [4.10+ – 4.12+]
### Added
- 4-layer Android 11+ external app detection (`ExternalAppHelper`) with address-bar indicator, auto-detection banner, and a confirmation bottom sheet to prevent accidental external app launches.
### Fixed
- Crash-safe atomic writes + mirror recovery for homepage shortcuts (`BrowserStore`) and layout guards (`BrowserView`) so shortcuts never disappear after toggling homepage title/logo settings.

## [4.7+ – 4.8+]
### Added
- Native YouTube Innertube extractor (`YoutubeStreamExtractor`) with bounded-range HTTP 206 chunked streaming (`YoutubeChunkedDataSource`).
- Unified RFC 8484 DNS-over-HTTPS resolver (`HttpCore`) shared across Downloader, VZDM Player, YouTube extractor, and Favicon Cache.
- Automatic CDN token refresh (`X-VZDM-Trigger-Url`), private/partitioned cookie sync, and `H.264` priority with `AV1` decoder fallback.
### Fixed
- Resolved `ERROR_CODE_PARSING_MANIFEST_MALFORMED` and iframe header handling (`Referer`/`Origin`/`User-Agent`).
- Fixed YouTube fullscreen landscape rotation (`OrientationController`) without detaching GeckoView surfaces.
- Optimized VZDM Player with zero-copy `SurfaceView` hardware overlays.

## [4.3+ – 4.6+]
### Added
- Full MPEG-DASH (`.mpd`) parser and parallel fMP4 downloader (`DashPlaylist`), live video filters & audio booster in VZDM Player, fullscreen handoff banner, and pitch-black `#000000` AMOLED theme with custom toolbar colors.
- High-definition redrawn VZDM+ launcher adaptive icon and in-app brand logo.
- Instant pause responsiveness, transparent resume/skip progress reporting, and Non-Range confirmation dialogs.
- Consistent Select/Deselect + Drag-and-Drop shortcut and folder batch management.
