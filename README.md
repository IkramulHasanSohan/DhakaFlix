# DhakaFlix (Android, Apple Silicon macOS, Windows x64)

A Netflix-style streaming client tailored for **DhakaFlix** (`http://172.16.50.4/` and its `h5ai v0.29.0` storage nodes `172.16.50.7`, `.10`, `.12`, and `.14`), rewritten with a unified core and native desktop UI in the [**Blood programming language**](https://github.com/anomalyco/blood).

## Downloads
Grab the latest release for your platform from [GitHub Releases](https://github.com/IkramulHasanSohan/DhakaFlix/releases):

- **Android (`DhakaFlix-vX.Y.Z.apk`)**: Signed release APK with in-place updates, built-in Media3 ExoPlayer, and embedded native `arm64-v8a` Blood core engine (`libdhakaflix_blood.so`).
- **macOS Apple Silicon (`DhakaFlix-vX.Y.Z-macos-arm64.zip`)**: Native Blood Metal GPU `.app` bundle for M1/M2/M3/M4 Macs.
- **Windows x64 (`DhakaFlix-vX.Y.Z-windows-x64.zip`)**: Native Blood Direct3D 12 + DirectWrite executable (`DhakaFlix.exe`) with zero external DLL dependencies.

## Blood Workspace Architecture (`blood/`)
- **`blood/core` (`dhakaflix_core`)**: Complete pure-Blood DhakaFlix engine — 13 library catalog definitions, `h5ai` JSON + HTML `#fallback table` client & live server search, title & bucket parser (including latest-16 `TV & Web Series` across all A–Z subfolders), TMDB v3 metadata client, `bsqlite` SQLite 3 persistence, full-library crawler, multi-season stream resolver, and hybrid ranked search.
- **`blood/desktop` (`dhakaflix_desktop`)**: Cross-platform native GPU desktop app (`pkg/ui` + `pkg/ui/app`) compiled natively for **Apple Silicon macOS (Metal)** and **Windows x64 (Direct3D 12)** with dark Netflix-style UI, Esc/Back history stack, Home/Browse/Search/Detail/Settings screens, and detached playback launch for IINA, VLC, mpv, or system default players with auto-detected `.srt`/`.vtt` subtitles.
- **`blood/ffi` (`dhakaflix_ffi`)**: C-ABI shared library (`--target android-arm64 --emit cdylib`) integrated into the Android app via JNI (`app/src/main/cpp/dhakaflix_jni.c` + `BloodBridge.kt`) with safe fallback on non-arm64 or API 24–27 devices.

## Features
- **Direct `h5ai` JSON API + HTML Fallback**: Fast JSON listing with automatic `#fallback table` HTML fallback and live server-side search.
- **Smart Home Previews**: Automatically drills into newest year folders (`(2026)`, `(2025)`, etc.) and expands all `TV & Web Series` A–Z subfolders combined to show the latest 16 series.
- **Thorough Full-Library Search**: Crawls all 13 DhakaFlix libraries into local SQLite (`bsqlite` on desktop / Room on Android), combines cached catalog + live `h5ai` server search, and ranks by multi-token & compact title relevance.
- **TMDB Metadata Enrichment**: Optional free TMDB v3 API key in **Settings** for HD posters, backdrops, synopses, and ratings.
- **Switch ISP FTP Server (Settings)**: Keeps DhakaFlix as default and lets users switch (with ISP-support confirmation) to other BDIX/ISP FTP servers (`CTG Fun`, `30.30.30.130/data`, `172.22.22.100`, `Mazeda Networks`, `Circle FTP Main`, `Circle FTP FTP4`, `103.77.252.113`, `Ebox Live`, `10.16.100.206/ftps3`, `10.16.100.202/ftps10`), dynamically discovering their `h5ai` JSON API categories, updating Home previews, and recataloging the local search index.
- **In-App Updates on Wi-Fi**: Automatically checks GitHub Releases when connected to a Wi-Fi network and prompts the user to download the latest update directly inside the app (with in-place APK install handoff on Android and in-app archive download + reveal on macOS/Windows).
- **Consistent Navigation & Icon**: Back / Esc steps back through Detail, Browse folders, and tab history back to Home; unified minimal monoline icon across Android (vector XML), macOS (`.icns`), and Windows (`.ico`).

## Building Locally (Blood `0.0.28`)
```bash
cd blood
blood check dhakaflix_core dhakaflix_ffi dhakaflix_desktop
blood test dhakaflix_core dhakaflix_ffi dhakaflix_desktop

# Native desktop build (macOS Apple Silicon or Windows x64)
blood build dhakaflix_desktop.main -o DhakaFlix
```
