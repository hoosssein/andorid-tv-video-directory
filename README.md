# Kids TV Shelf

An Android TV app for kids. A parent edits a simple list of video links on their phone.
The TV shows the videos in folders, streams them, and keeps them on the device.

This is the proof of concept (POC). The list is stored **on the TV itself**.
The phone edits it over the home Wi-Fi.

## Download

Latest APK (open this link on the TV with a downloader app):

https://github.com/hoosssein/andorid-tv-video-directory/releases/latest/download/kidstv.apk

All versions: [Releases](https://github.com/hoosssein/andorid-tv-video-directory/releases).
To publish a new version, push a tag like `v0.0.2`. The `Release APK` workflow builds and attaches the APK.

## How it works

1. Open the app on the TV. It shows a QR code, a short address, and a 6-digit code.
2. Scan the QR code with your phone (or open the address and type the code).
3. Paste video links into the text box. The TV updates while you type.
4. The kid picks a folder, then a video. It plays in the native Media3 player.
5. Every part of a video that was streamed is saved. Next time it plays from the TV's storage.

To edit later, press **Edit list** on the TV's home screen.

## Install

Build the APK (needs JDK 17+ and the Android SDK):

```bash
./gradlew :app:assembleDebug
```

Install it on the TV over the network (turn on *Developer options → ADB debugging* on the TV first):

```bash
adb connect <tv-ip-address>
```

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

You can also copy the APK to a USB stick and open it with a file manager on the TV.

Works on Android 5.0 (API 21) and newer. If an update says "App not installed",
uninstall the old version first (early test builds used a different signing key).

## The list format

Messy text is fine. **Any line with a link becomes a video.** Everything else is a folder name or is ignored.

```text
# Cartoons
## Short ones
- Episode 1 – The Puddle  https://example.com/ep1.mp4
https://example.com/ep2.mp4 | Episode 2
[Episode 3](https://example.com/ep3.mp4)
   sub: https://example.com/ep3.en.srt
https://example.com/Bluey_S01E04.mkv        ← title becomes "Bluey S01E04"

The Puddle Song                              ← title for the bare link below
https://example.com/x/download

Science:                                     ← a short line ending in ":" is a folder
Volcanoes for kids https://cdn.site/volcano.webm,
// a note for yourself                       ← ignored
```

| You write | Result |
|-----------|--------|
| `# Name` / `## Name` | Folder / folder inside the folder above |
| `Name:` or `[Name]` | Folder (same as `# Name`) |
| `# Movies / Animals` | Folder path Movies → Animals |
| Text + link on one line | Video with that title. Bullets, numbers, `\|`, dashes and `[title](url)` are cleaned. |
| Text line, then a bare link | The text line is the title |
| Only a link | Title from the file name |
| `.srt` `.vtt` `.ass` `.ssa` `.ttml` link | Subtitle for the video above. Language from names like `ep3.en.srt` |
| `sub:` / `sub en:` / `cc fa:` before a link | Subtitle, with an optional language |
| Dropbox `?dl=0`, Google Drive `/file/d/…/view` | Changed to direct download links |
| `www.site.com/a.mp4`, `hxxps://…`, `&amp;` | Repaired |
| YouTube / Vimeo / TikTok pages | Shown with a warning. They are web pages, not video files. |
| Image links | Skipped (not used yet) |
| Lines starting with `//` | Ignored |

The editor shows a live preview: what the TV will show, and which lines were skipped and why.

## Features

- **Player:** AndroidX Media3 ExoPlayer with the standard TV controls. Play/pause, seek ±10 s, next/previous, speed, audio and subtitle track picker.
- **Up next:** when a video ends, a panel shows the next video in the folder with **Play next** and **Back to list**. It plays by itself after 10 seconds, unless someone moves to a button. At the end of the folder it offers **Watch again**.
- **Error report:** if the app crashes, the next start shows the error and a QR code. Scan it with your phone and send the text to the developer. The phone editor also shows the last error with a **Copy error** button. Playback errors show a short reason and an error code on screen.
- **Resume:** remembers where the kid stopped in each video.
- **Stream once, keep it:** all playback goes through one shared disk cache. Half-watched files keep their saved part.
- **Download to keep:** long-press a video (or press it if it has a warning) and choose *Download to keep*. Downloads run in the background and use the same storage as streaming.
- **Storage screen:** size and % saved per video, delete one or all, free space on the TV.
- **Browser-like requests:** Chrome User-Agent, `Accept`, `Accept-Language`, `Referer`, cookies, and range requests. This helps with hosts that block unknown apps. It cannot pass captchas, logins, or DRM.
- **Subtitles:** SRT, VTT, ASS/SSA, TTML side-loaded from the list, plus tracks inside MKV/MP4. The first listed subtitle is on by default. Larger text for kids.
- **Formats:** MP4, MKV, WebM, MOV, HLS (`.m3u8`) and anything else Media3 supports on the device.

## Project layout

See [CLAUDE.md](CLAUDE.md) for the layer map, conventions, and pitfalls.

```text
app/src/main/java/dev/kidstv/shelf/
  model/      Library, Folder, Video, Subtitle (model)
  parser/     ListParser: messy text → Library (service, pure Kotlin)
  data/       list file, watch progress, pairing secrets (repository)
  media/      cache, HTTP, downloads, storage stats (infrastructure)
  server/     EditorServer: HTTP API for the phone editor (controller)
  ui/         Compose for TV screens + PlayerActivity (view)
app/src/main/assets/editor/index.html   phone editor page (view)
```

## Security notes

- The editor server is plain HTTP on the home network, on port 8765 (or the next free port).
- The QR link holds a 32-character secret. The 6-digit code is for typing the address by hand. After 5 wrong codes in 5 minutes, pairing is blocked for a while.
- *Edit list → New code* makes new secrets. Phones paired before must scan again.
- Anyone on the same Wi-Fi who sees the TV screen can pair. That is fine for a home POC.

## Next steps

- **Cloudflare Worker + KV backend** so parents can edit from anywhere, not only on home Wi-Fi.
  The TV would create a list on the service and show a QR code to an editor page there.
  The free tier allows 100,000 reads and 1,000 writes per day.
- Posters/thumbnails from image links, a "continue watching" row, a parent PIN for settings.
- Optional `@include <url>` lines to pull a list from a Gist or a Google Doc.
