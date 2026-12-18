# BookMediaPlayer

An Android app for long-form audio. See [design notes](BookMediaPlayerDesignNotes.md)
for the planned features and architecture.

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

The library can import individual audio files or folders through the Android
document picker and remembers them across app restarts. Folder imports include
audio files directly inside the selected folder, ordered by natural filename
sort (for example, track 2 before track 10). Files in subfolders are not
included, and the track list is captured at import time; refresh is not yet
available. M3U/M3U8 playlists can be imported by selecting their containing
folder and choosing a playlist. Referenced tracks must be inside that folder
and accessible through the folder permission; only relative playlist paths are
supported. Absolute paths are rejected because Android's document picker does
not provide a reliable filesystem path for matching them to the selected folder.
The same file or folder can be added more than once.

Select a book to play it; its track and position are saved periodically and
when playback pauses or switches books. Use the sort menu above the library to
order books by last played, last added, or title. Unplayed books follow played
books when sorting by last played. Use the details icon on a book to see its
saved progress, edit its title, reset it, or remove the book. Its playback
controls can start or pause the book, skip 15 seconds, navigate tracks, and
adjust playback speed; speed is remembered separately for each book. The mini
player continues to control the currently loaded book while viewing details.
The sleep timer pauses the active book after the selected interval, continues
when leaving details, and is cancelled when switching books or stopping the
playback service.
The progress bar on each book uses the total duration across its tracks. The
app checks older books for missing durations in the background; if a duration
cannot be read, the bar remains empty.
Additional player controls such as custom skip intervals are
not implemented yet.

## Book Tags

BookMediaPlayer now supports tagging books with short text labels. A book can have zero or more tags, and a tag can belong to multiple books.

- Add, rename, and remove tags through the "Manage Tags" option in the navigation drawer
- Tags are persistent across app restarts
- Renaming a tag preserves its associations with books
- Deleting a tag removes its associations without deleting books from the library
- Existing books start with no tags
- Book-tag relationships are stored in the database and automatically managed by the app

### Implementation Details

**Database Changes:**
- Added `tags` table with columns for ID and label (unique)
- Added `book_tag` junction table to associate books with tags
- Implemented non-destructive migration from version 6 to 7
- Preserve existing books, tracks, and playback data during upgrade
- Existing books start with no tags

**Data Layer:**
- Added Room DAO operations for tags and book-tag relationships
- Prevent duplicate relationships using database constraints
- Data access methods for managing tags and associations

## Book Tags

BookMediaPlayer now supports tagging books with short text labels. A book can have zero or more tags, and a tag can belong to multiple books.

- Add, rename, and remove tags through the "Manage Tags" option in the navigation drawer
- Tags are persistent across app restarts
- Renaming a tag preserves its associations with books
- Deleting a tag removes its associations without deleting books from the library
- Existing books start with no tags
- Book-tag relationships are stored in the database and automatically managed by the app
