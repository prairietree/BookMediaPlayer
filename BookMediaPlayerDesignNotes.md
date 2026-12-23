# BookMediaPlayer — Design Notes and Implementation Status

## App Description

BookMediaPlayer is an Android app for long-form audio such as audiobooks,
lectures, and podcasts. The implemented foundation imports audio files, folders,
and M3U/M3U8 playlists, plays them with Media3, and saves playback position per
library entry.

**Current Library screen:** a `Scaffold` with the book list as content, a `+` FAB
(`floatingActionButton` slot) that opens a `ModalBottomSheet` with the three
import options, and — whenever a book is active — a mini-player `bottomBar`
showing the title, play/pause, -30s/+30s seek buttons, and a thin progress bar.
The active book is pinned first in the list; other books remain ordered by
most recently played, with never-played entries after played entries. Each
row is an `ElevatedCard` with a three-dot menu (reset progress / remove book,
with a confirmation dialog for removal) and, when duration is known, a
progress bar plus "time remaining" text. Displayed titles strip known audio
extensions and replace underscores with spaces. The app uses Material You
dynamic color (`dynamicLightColorScheme`/`dynamicDarkColorScheme`).

**Current import and playback flow:** users pick a single audio file, a
folder, or a playlist from the FAB's bottom sheet. Imports create library
entries but do not start playback. Selecting a library entry starts or
resumes it; the mini-player bar also lets the user toggle play/pause and seek
±30s without leaving the Library screen. The same source can be imported more
than once as independent entries. When switching books, the current position
is saved and the new book starts automatically.

Resume uses the saved track and position. After more than 3 hours, playback
backs up 5 seconds; after more than 3 days, it backs up 15 seconds. The target
is clamped to the start of the current track.

The current Player screen (full-screen, opened from a library row or the
mini-player bar) provides play/pause, replay after completion, and
current-track progress. Restart-to-track/chapter actions and chapter support
are not implemented there; seeking is only available via the mini-player's
±30s buttons.

### Not yet implemented / possible future features

- Library sorting/filtering — alphabetical, in-progress vs. finished (currently only recency order).
- Search within the library.
- Configurable seek interval (currently fixed at 30s).
- What happens if a file is added to/removed from a folder after it's been added as a book (re-scan behavior).
- Handling moved/deleted/renamed source files gracefully (flag in library instead of crashing).
- Home screen widget for quick resume of the most recent book.
- Listening stats (optional) — total time listened, books finished.
- Icons in the add-book bottom sheet (currently text-only — audio/folder/playlist icons aren't in the lightweight `material-icons-core` set used by this project).

## Target Platform

- **Language:** Kotlin
- **UI:** Jetpack Compose
- **Min SDK:** 34 (Android 14) — only actively supported Android versions need support
- **Compile/Target SDK:** 35
- **Build system:** Gradle (Kotlin DSL, `build.gradle.kts`)

## Architecture

MVVM, single `:app` module:

```
Compose UI  -->  ViewModels  -->  Room DAO (book metadata/position)
                          \-->  MediaController -> MediaSessionService (Media3/ExoPlayer)
```

- **UI layer:** Compose Library and Player screens; ViewModels expose `StateFlow`.
  There is no Settings screen or navigation graph yet.
- **Playback layer:** `androidx.media3` (`media3-exoplayer`, `media3-session`, `media3-common`).
  A `MediaSessionService` runs playback in a foreground service (`foregroundServiceType="mediaPlayback"`),
  with audio focus & ducking enabled (`setAudioAttributes(..., handleAudioFocus = true)`), which gives us:
  - background playback
  - lock screen / notification controls
  - Bluetooth & headset button handling
  - audio focus handling and playback-position persistence
- **Data layer:** Room database for book library, tracks, and playback state.
  ViewModels currently use the DAO directly; a separate repository layer has not
  been added. DataStore is a dependency but is not yet used for settings.
- **DI:** Dependencies are currently created directly (including the Room
  singleton); no Hilt/Dagger setup.

## Implemented Data Model

`Book` entity (Room, schema version 4), as currently implemented:
| Field | Type | Notes |
|---|---|---|
| `id` | Long (PK, autogenerate) | Same source can be imported as multiple independent entries |
| `sourceUri` | String | Persisted SAF URI for a single file or playlist; folder URI for folder imports |
| `sourceType` | String | `FILE`, `FOLDER`, or `PLAYLIST` |
| `title` | String | Display name from the selected file, folder, or playlist |
| `createdAt` | Long (epoch) | Entry creation time; fallback for never-played ordering |
| `lastPlayedAt` | Long? (epoch) | Last saved playback time; null before playback |
| `positionMs` | Long | Saved position within the current track |
| `trackIndex` | Int | 0-based current track index |
| `isFinished` | Boolean | True after the complete item/playlist reaches the end |
| `durationMs` | Long? | Whole-book duration (sum of track durations, or single-file duration); null if unknown |
| `elapsedBeforeCurrentTrackMs` | Long | Sum of durations of tracks before `trackIndex`; 0 for single-file books |

`BookTrack` entity (Room, 1-to-many with `Book`):
| Field | Type | Notes |
|---|---|---|
| `bookId` | Long (part of PK/FK -> `Book.id`) | Owning book; tracks cascade-delete with the book |
| `trackIndex` | Int (part of PK) | 0-based playback order |
| `uri` | String | SAF content URI for the track |
| `title` | String | Filename or playlist entry title |
| `durationMs` | Long? | Probed via `MediaMetadataRetriever` at import time; null if probing failed |

Duration is probed once at import time (off the main thread) and cached;
it is not re-probed if it was unavailable. Whole-book elapsed/remaining
progress is computed as `elapsedBeforeCurrentTrackMs + positionMs` against
`durationMs`, maintained by `PlaybackService` on every position save. Author,
playback-speed overrides, and unavailable-file status are not currently stored.

## Playback Position Tracking

- One `(trackIndex, positionMs)` resume point is stored per book.
- The service saves playback state to Room when playback pauses, tracks change or finish,
  approximately every 10 seconds during playback, and during service teardown.
- Selecting a library entry opens and plays it without a confirmation prompt. If
  `lastPlayedAt != null` and the book is not finished, the seek target is backed up
  according to the elapsed time since `lastPlayedAt`:
  - `now - lastPlayedAt > 3 days` → back up 15s
  - `now - lastPlayedAt > 3 hours` → back up 5s
  - otherwise → resume at `trackPositionMs` exactly
  - The position is clamped to zero on the current track; it does not rewind into the previous track.
- A finished book starts from the beginning when opened again.
- Explicit restart controls, chapter navigation, bookmarks, and chapter metadata
  handling are not implemented.
- Folder imports use natural filename order (numeric-aware, e.g. `Track 2`
  before `Track 10`). Playlist imports preserve playlist order.

## File Access & Permissions

- Storage Access Framework (`ACTION_OPEN_DOCUMENT_TREE` / `ACTION_OPEN_DOCUMENT`) to
  let the user pick audio files and folders.
- Read access is persisted with `takePersistableUriPermission`. Playlist import
  scans the selected folder and uses its permission for referenced tracks.
- Folder imports scan direct children only. Playlist discovery scans nested
  folders, with limits on scan depth and document count.
- Playlist file-path entries must be relative and resolve inside the selected
  folder. An exact content URI for a document in that tree can also be matched.
  Absolute filesystem paths are rejected with an explanation because SAF does
  not provide a reliable filesystem path for matching them.
- No broad storage permission is declared. The manifest declares
  `FOREGROUND_SERVICE` and `FOREGROUND_SERVICE_MEDIA_PLAYBACK` for background
  audio playback. A runtime notification-permission flow has not been added.

## Key Libraries

| Purpose | Library |
|---|---|
| Playback engine | `androidx.media3:media3-exoplayer` |
| Background service / notification / media session | `androidx.media3:media3-session` |
| Shared media types | `androidx.media3:media3-common` |
| Local database | `androidx.room` |
| Async | Kotlin Coroutines & Flow |
| UI | Jetpack Compose (Material 3) |
| Icons | `androidx.compose.material:material-icons-core` (deliberately not the `-extended` pack, to stay lightweight) |

DataStore Preferences is currently declared as a dependency but is not yet used.

## Feature Decisions and Implementation Status

- **UI/UX flows**
  - **Implemented:** Single-activity Compose Library and Player screens, using a Material 3
    `Scaffold`. The Library's FAB opens a `ModalBottomSheet` with file/folder/playlist import
    options; selecting a row opens the full-screen Player. A mini-player `bottomBar` (title,
    play/pause, ±30s seek, progress bar) is shown whenever a book is active, without leaving
    the Library. Book rows are `ElevatedCard`s with a three-dot menu (reset progress / remove
    book) and per-book progress + remaining time. The active book is pinned first, with the
    remaining entries in recency order. The app uses Material You dynamic color.
  - **Not implemented:** Settings screen, navigation graph, and detailed wireframes.
- **Import/scanning flow**
  - **Implemented:** Explicit SAF imports for individual files, folders, and M3U/M3U8
    playlists. Folder imports scan direct children and sort tracks naturally. Playlist
    discovery scans the selected tree; relative entries resolve from the playlist's
    directory and must stay within the selected tree. Absolute paths are rejected with an
    explanatory message. Re-importing the same source creates a separate entry.
  - **Not implemented:** Automatic scanning or a refresh action. Imported track lists are
    snapshots; folder contents are not rescanned after import.
- **Audio formats**
  - **Implemented:** Imports recognize files with `.mp3`, `.m4a`, `.m4b`, `.aac`, `.ogg`,
    `.opus`, `.flac`, and `.wav` extensions. Actual decoding depends on Media3 and device
    support; formats are not validated during import.
  - **Not implemented:** Custom decoders and skipping corrupt/unsupported tracks with an
    import-time warning. Playback failures are surfaced to the user.
- **Playback features**
  - **Implemented:** Play/pause, replay after completion, position saving, and 5/15-second
    rewind after the documented idle periods.
  - **Not implemented:** Sleep timer, playback speed controls, configurable skip intervals,
    and skip-silence.
- **Multi-file books**
  - **Implemented:** Folder and playlist tracks are passed to Media3 as an ordered
    playlist. Resume state stores the current track index and position within that track.
    Per-track durations are cached at import time and used to compute whole-book
    elapsed/remaining progress shown on each library row.
  - **Not implemented:** Re-probing duration if it was unavailable at import time.
- **Backup/restore**
  - **Not implemented:** Library/settings export, import, and cloud sync. SAF permissions
    and content URIs may need to be re-established when moving to another device.
- **Error handling**
  - **Implemented:** Import, permission, playback, and playback-save failures are surfaced
    in the UI. Library entries can be removed (with confirmation) via the row's context menu.
  - **Not implemented:** Persistent unavailable status or a re-link flow for moved files.
- **Testing**
  - **Implemented:** JVM tests cover natural ordering, playlist parsing/path validation,
    and resume rewind thresholds. Instrumentation tests cover Room behavior/migrations and
    playback-service behavior.
  - **Not implemented:** A configured CI test workflow or dedicated Compose UI tests.
- **App icon / branding / naming**
  - **Current:** "BookMediaPlayer" is a working title. The app uses Material You dynamic
    color (light/dark follows system, palette follows wallpaper on Android 12+); there is
    no settings-based theme override or finalized icon/branding.
- **Release process**
  - **Not implemented:** Release signing, Play Store listing, and a release/testing-track
    process. Current Gradle version is `0.1.0` with version code `1`.
- **Accessibility**
  - **Current:** Standard Compose controls provide basic accessibility semantics.
    TalkBack behavior has not had a dedicated review; custom announcements and a formal
    accessibility test process are not implemented.
- **Performance**
  - **Implemented:** SAF import and scanning work runs off the main thread and displays an
    importing indicator. Playlist scans are bounded by document-count and nesting-depth
    limits.
  - **Not measured:** Cold-start targets and performance with very large libraries.

## Running in the Emulator

Android Studio is installed as a snap (`android-studio`, classic confinement) on
Kubuntu 26.04, with the SDK at `~/Android/Sdk` and an existing AVD named
`Medium_Phone_API_37.0`.

**One-time PATH setup** — add to `~/.bashrc`:
```bash
export ANDROID_HOME="$HOME/Android/Sdk"
export PATH="$PATH:$ANDROID_HOME/platform-tools:$ANDROID_HOME/emulator"
```

**Start the emulator** (separate terminal, left running):
```bash
emulator -avd Medium_Phone_API_37.0
```

**Build, install, and launch the app:**
```bash
./gradlew installDebug
adb shell am start -n io.github.prairietree.bookmediaplayer/.MainActivity
```

**View logs:**
```bash
adb logcat
```

### Known issue: black emulator window after boot

The emulator window can show solid black even after the guest OS has fully
booted (`adb shell getprop sys.boot_completed` returns `1`). This has been seen
with the snap-confined install under Wayland/KDE. Fixes, in order of likelihood:

1. Wake the display — the screen may just be asleep despite the guest being booted:
   ```bash
   adb shell input keyevent KEYCODE_WAKEUP
   ```
2. If still black, restart the emulator with software rendering instead of host GPU passthrough:
   ```bash
   emulator -avd Medium_Phone_API_37.0 -gpu swiftshader_indirect
   ```
3. If still black, force X11 (XWayland) instead of native Wayland for the emulator window:
   ```bash
   QT_QPA_PLATFORM=xcb emulator -avd Medium_Phone_API_37.0 -gpu swiftshader_indirect
   ```


## Project setup

- Install JDK 17 and Android Studio with the Android SDK Platform 35 and build
  tools. The app requires Android 14 (API 34) or newer.
- Open this directory in Android Studio and allow Gradle to sync, or set
  `ANDROID_HOME` to your SDK directory and run `./gradlew assembleDebug`.
- The debug APK is written to `app/build/outputs/apk/debug/`.

## Release builds

GitHub Actions builds a signed release APK on every push and makes it available
as an Actions artifact for 14 days. Pushing a version tag beginning with `v`
(for example, `v0.1.0`) also publishes the APK as a GitHub Release.
The workflow can also be started manually from the Actions tab.
Increase `versionCode` in `app/build.gradle.kts` for each new release so Android
can distinguish updates; update `versionName` to match the release version.

```
git tag v0.1.0
git push origin v0.1.0
```

The repository must have the Actions secrets `SIGNING_KEYSTORE_BASE64`
(the base64-encoded JKS file), `SIGNING_STORE_PASSWORD`, `SIGNING_KEY_ALIAS`,
and `SIGNING_KEY_PASSWORD`. Keep the original keystore and its passwords backed
up securely: updates must be signed with the same key. Never commit the
keystore or passwords to the repository.

Release builds currently do not use code or resource shrinking.

