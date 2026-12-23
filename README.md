# BookMediaPlayer

BookMediaPlayer is a free, open-source Android app for long-form audio such as
audiobooks, lectures, and talks. It keeps your library on your device — no
accounts, no cloud services — and remembers exactly where you stopped listening
in every book.

## Features

- Import single audio files, whole folders, or M3U/M3U8 playlists
- Remembers playback position per book, including the current track for
  multi-track books
- Mini player with play/pause and ±15-second seek from the library screen
- Full player with adjustable playback speed (remembered per book)
- Sleep timer that pauses playback after a chosen interval
- Sort your library by last played, last added, or title
- Book details: edit titles, reset progress, or remove books
- Tag books with custom labels (manage tags in the navigation drawer)
- Rename book tidels to whatever works best for you.
- Main play list is searchable by Titel and Tag. 

## How to Use

### Adding books

1. On the hombuger menu choose "Add books".
2. Choose what to import: a single audio file, a folder of audio files, or an
   M3U/M3U8 playlist.
3. Pick the file or folder with Android's document picker and grant access when
   asked.

Notes on imports:

- Folder imports include only audio files directly inside the chosen folder
  (subfolders are skipped), ordered by natural filename sort so track 2 comes
  before track 10. The track list is captured at import time.
- For playlists, select the folder that contains the playlist; referenced tracks
  must live inside that folder and only relative paths in the playlist are
  supported.
- The same file or folder can be added more than once as independent entries.

### Playing books

- Tap a book to start or resume it. Your position is saved automatically as you
  listen, so you can always pick up where you left off.
- Use the mini player bar at the bottom of the Library screen to play/pause or
  skip ±30 seconds without opening the player.
- Open a book's details (details icon) for playback controls: start/pause,
  skip 15 seconds, navigate tracks, and change playback speed.
- Set a sleep timer from the player to pause playback after an interval; it is
  cancelled automatically when you switch books or stop playback.

### Managing your library

- Use the sort menu above the library to order books by last played, last added,
  or title.
- The details icon on a book shows saved progress and lets you rename it, reset
  its progress, or remove it from the library (the audio files themselves are
  not deleted).
- Add, rename, and remove tags through **Manage Tags** in the navigation drawer.

## Installing

### Download the APK

1. Go to the [Releases page](https://github.com/prairietree/BookMediaPlayer/releases)
   and download `book-media-player-release.apk` from the latest release.
2. On your phone, allow installing apps from unknown sources when prompted
   (Settings → Apps → Install unknown apps, for your browser or file manager).
3. Open the downloaded APK and follow the prompts to install.

**Requirements:** Android 14 (API level 34) or newer.

### Build it yourself

You need [JDK 17](https://adoptium.net/) and the Android SDK (platform 35,
build-tools 35.0.0). Android Studio can install these for you; a plain Gradle
command-line setup works too.

```bash
git clone https://github.com/prairietree/BookMediaPlayer.git
cd BookMediaPlayer
./gradlew assembleDebug
```

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`. Copy
it to your device and install it the same way as above.

For a release build, run `./gradlew assembleRelease` instead. Unsigned release
APKs are fine for personal use; if you want a signed release locally, set the
`SIGNING_KEYSTORE_PATH`, `SIGNING_STORE_PASSWORD`, `SIGNING_KEY_ALIAS`, and
`SIGNING_KEY_PASSWORD` environment variables before building.

## License

BookMediaPlayer is open source under the license in [LICENSE](LICENSE).

For architecture and implementation details, see the
[design notes](BookMediaPlayerDesignNotes.md).
