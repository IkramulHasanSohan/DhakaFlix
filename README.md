# DhakaFlix Android App

A Netflix-style Android streaming client tailored for **DhakaFlix** (`http://172.16.50.4/` and its `h5ai v0.29.0` storage nodes `172.16.50.7`, `.10`, `.12`, and `.14`).

## What's Inside
- **Direct `h5ai` JSON API + HTML Fallback (`H5aiClient.kt`)**: Queries DhakaFlix storage nodes via `h5ai`'s fast JSON API and automatically falls back to parsing `#fallback table` if a node rejects `POST`.
- **Year-Bucket Sorting**: Automatically drills into the newest year folders (`(2026)`, `(2025)`, etc.) for Home carousels while keeping full folder-tree browsing in the **Browse** tab.
- **TMDB Metadata Enrichment**: Paste a free TMDB v3 API key in **Settings** to load HD posters, backdrops, ratings, and overviews (cached locally in Room).
- **Built-in Player + External Fallback**: Streams directly over HTTP with **AndroidX Media3 (ExoPlayer)**, auto-detects `.srt`/`.vtt` subtitles in the same folder, saves **Continue Watching** progress in Room, and includes a one-tap **VLC / MX Player** fallback button.
