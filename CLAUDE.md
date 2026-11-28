# Kids TV Shelf — project notes for Claude

Android TV app. A parent edits a plain-text list of video links on their phone.
The TV parses the list, shows folders and videos, streams them, and keeps what it streamed.

## Repo layout

| Path | Layer | What it holds |
|------|-------|---------------|
| `app/src/main/java/dev/kidstv/shelf/model/` | model | Immutable data: `Library`, `Folder`, `Video`, `Subtitle` |
| `app/src/main/java/dev/kidstv/shelf/parser/` | service (pure Kotlin) | `ListParser`: messy text → `Library`. No Android imports here. |
| `app/src/main/java/dev/kidstv/shelf/data/` | repository | List file, watch progress, pairing secrets (files + SharedPreferences) |
| `app/src/main/java/dev/kidstv/shelf/media/` | infrastructure | Media3 cache, browser-like HTTP, downloads, storage stats |
| `app/src/main/java/dev/kidstv/shelf/server/` | controller | `EditorServer`: tiny HTTP server on the TV for the phone editor |
| `app/src/main/assets/editor/index.html` | view (phone) | The phone editor page. Plain HTML/JS, no build step. |
| `app/src/main/java/dev/kidstv/shelf/ui/` | view (TV) | Compose for TV screens and the Media3 `PlayerActivity` |
| `app/src/main/java/dev/kidstv/shelf/AppContainer.kt` | app wiring | Manual dependency injection. No DI framework. |
| `app/src/main/java/dev/kidstv/shelf/CrashReporter.kt` | app / infrastructure | Saves crashes to files; shown by `ui/CrashActivity.kt` and `GET /api/crash` |
| `app/src/main/java/dev/kidstv/shelf/ui/CrashActivity.kt` | view (TV) | Error screen with QR code. Plain Android views on purpose (works when Compose crashes). |
| `app/src/test/` | tests | JVM unit tests (parser, crash report) |

## Commands

```bash
./gradlew :app:testDebugUnitTest     # unit tests (fast, JVM only)
./gradlew :app:lintDebug             # Android Lint; catches calls too new for minSdk 21
./gradlew :app:assembleDebug         # APK at app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Needs JDK 17+ and an Android SDK (`local.properties` with `sdk.dir=...`, or `ANDROID_HOME`).

## Conventions

- Kotlin only. Compose for TV (`androidx.tv.material3`) for TV screens.
- Media3 for playback, caching and downloads. One shared `SimpleCache`; never create a second instance on the same folder.
- A video's URL is its ID everywhere: cache key, download ID, watch-progress key.
- Mark Media3 unstable API use with `@file:OptIn(UnstableApi::class)` (androidx.annotation.OptIn).
- Keep `parser/` free of Android classes so tests run on the JVM.
- When the list format changes, update: `ListParser`, `ListParserTest`, the help text in `editor/index.html`, and `README.md`.
- User-facing text must be simple English. Short sentences. Parents and kids read it.

## Pitfalls

- minSdk is 21 (Android 5.0). Many TVs run old Android. Use `ContextCompat` helpers; run Lint (`NewApi`) after UI changes.
- Never call `MutableList.removeFirst()/removeLast()` on Java lists: it resolves to an API 35 method and crashes on older devices.
- `PlayerActivity` extends `android.app.Activity`, not `ComponentActivity`: overriding `ComponentActivity.dispatchKeyEvent` is a restricted API.
- `ShelfApplication.container` throws if startup failed. Code that can run before the home screen must use `containerOrNull`.
- `DownloadManager` methods must run on the main thread. Read `downloadIndex` and the cache on `Dispatchers.IO`.
- The editor server is plain HTTP on the home network. Every `/api/*` call except `/api/pair` must check the token.
- Large cache folders: never list every cache key in the UI. HLS streams create one key per segment.
- Do not add a Google Play/Leanback-only dependency without need; Compose for TV covers the UI.

## Roadmap (not built yet)

- Cloudflare Worker + KV backend so parents can edit from anywhere (see README "Next steps").
- Posters/thumbnails, parent PIN, "continue watching" row.
