# Task: Import one book per audio file in a selected folder

## Goal

Add an import action that lets the user choose a folder and creates one new library book for each supported audio file directly inside that folder. Nested subfolders are not scanned, non-audio and playlist files are ignored, duplicate file imports are skipped, and the existing bulk preview pattern is used before any database rows are written.

## Target Files

- `app/src/main/java/io/github/prairietree/bookmediaplayer/MainActivity.kt`
  - Add the folder picker launcher and wire a fifth Add-book sheet action.
  - Add or adapt a preview dialog for individual-file candidates.
- `app/src/main/java/io/github/prairietree/bookmediaplayer/library/LibraryViewModel.kt`
  - Add discovery/import entry points for a selected individual-files folder.
  - Reuse `BulkImportCandidate`, existing duplicate filtering, and `BookDao.insertBulkImports`.
- `app/src/main/java/io/github/prairietree/bookmediaplayer/library/BulkImporter.kt`
  - Add a direct-child discovery function that returns one `BulkImportCandidate` per supported audio file.
- `app/src/main/java/io/github/prairietree/bookmediaplayer/library/BookDatabase.kt`
  - Keep the existing `insertBulkImports` transaction shape, or add a small candidate type-specific adjustment only if `"FILE"` candidates need it.
- `app/src/main/java/io/github/prairietree/bookmediaplayer/library/PlaylistImporter.kt`
  - Reuse `isAudioName(name: String)` and `probeDurationMs`.
- `app/src/main/res/values/strings.xml`
  - Add menu, preview, empty-folder, help, and importing labels.
- `app/src/test/java/io/github/prairietree/bookmediaplayer/library/BulkImporterTest.kt`
  - Add pure-plan tests for direct-child file candidates and duplicate filtering.
- `app/src/androidTest/java/io/github/prairietree/bookmediaplayer/library/BookDatabaseTest.kt`
  - Add an instrumented transaction test for importing a list of one-track `"FILE"` candidates if the existing test fixtures support it.

## Step-by-Step Implementation

1. In `BulkImporter.kt`, add an internal pure planning function with this signature:

   `internal fun planSingleFileCandidates(documents: List<TreeDocument>, root: TreeDocument? = null): List<BulkImportCandidate>`

   - `documents` must represent direct or walked SAF descendants.
   - Add only direct children of the selected folder: if `root == null`, include documents whose `path` has no `/`; if `root != null`, include files whose `path` has no `/` and whose URI is not a directory.
   - Ignore every directory and every filename rejected by `isAudioName(name)`.
   - Sort included audio documents with `naturalFilenameOrder.compare(left.name, right.name)`.
   - Return one candidate per file with:
     - `sourceUri = document.uri`
     - `title = document.name`
     - `sourceType = "FILE"`
     - `folderUri = root?.uri ?: ""`
     - `tags = emptyList()`
     - `tracks = listOf(BookTrack(bookId = 0, trackIndex = 0, uri = document.uri, title = document.name, durationMs = null))`

2. In `BulkImporter.kt`, add:

   `internal fun discoverSingleFileImports(resolver: ContentResolver, treeUri: Uri): List<BulkImportCandidate>`

   - Validate `treeUri` and obtain direct children only. Do not call `walkTree`, because it recursively enumerates subfolders.
   - Reuse the existing SAF projection pattern: `DocumentsContract.Document.COLUMN_DOCUMENT_ID`, `COLUMN_DISPLAY_NAME`, and `COLUMN_MIME_TYPE`.
   - Resolve the selected root ID with `DocumentsContract.getTreeDocumentId(treeUri)` and the child URI with `buildChildDocumentsUriUsingTree(treeUri, rootId)`.
   - For each direct child, reject directories and names not recognized by `isAudioName`.
   - Build `TreeDocument` entries with `path = name`, `isDirectory = false`, and a URI created by `buildDocumentUriUsingTree(treeUri, documentId)`.
   - Query the root display name for `folderUri`; if metadata is unavailable, use `treeUri.toString()` as `folderUri` but do not fail the scan.
   - Probe each candidate duration once with `probeDurationMs(resolver, Uri.parse(track.uri))`, which must remain non-fatal for unsupported metadata.
   - Return the planned candidates in natural filename order.

3. In `LibraryViewModel.kt`, add state for the preview without replacing the existing bulk-import state:

   - Add fields `singleFileCandidates: List<BulkImportCandidate> = emptyList()`, `isFindingSingleFiles: Boolean = false`, and `isSingleFilePreviewVisible: Boolean = false`.
   - Add `sharedSingleFileTag: String = ""` if the UI reuses tag assignment for this import mode.
   - Add `fun findSingleFileImports(uri: Uri, flags: Int)`.
   - Guard against `isImporting`, `isFindingPlaylists`, `isFindingBulkImports`, or `isFindingSingleFiles`.
   - On the IO dispatcher, persist read permission, discover candidates, and filter through `filterImportedBulkCandidates` using `dao.findAllSourceUris()` and `dao.findAllTrackUris()`.
   - If no candidates remain, set `R.string.no_single_file_imports_error`; otherwise set the candidates and show the preview.
   - Catch `SecurityException` as `import_permission_error`, `IOException` as `import_error`, `IllegalArgumentException` as `import_error`, and `SQLiteException` as `library_save_error`.
   - Always reset `isFindingSingleFiles` in `finally`.

4. In `LibraryViewModel.kt`, add `fun importSingleFileCandidates()`:

   - Reuse a snapshot of `singleFileCandidates`.
   - Hide the preview and set `isImporting = true` before starting.
   - On `Dispatchers.IO`, call `filterImportedBulkCandidates` again against current database URIs and pass the result to `dao.insertBulkImports(candidates = filtered, useFolderTags = false, sharedTag = sharedSingleFileTag.trim().ifEmpty { null }, ...)`.
   - Reuse the existing `tagDao` find/insert/assign function arguments from `importBulkCandidates`.
   - Catch and set the same permission, I/O, argument, and SQLite errors as the bulk implementation.
   - Clear all single-file preview state and reset `isImporting` in `finally`.

5. In `BookDatabase.kt`, no schema or migration change is required. Do not modify database tables or create an `"individual files"` source type. Use `sourceType = "FILE"` and one existing `BookTrack` for each candidate. In `insertBulkImports`, its existing loop already accepts that shape and inserts each candidate through `insertBookWithTracks`.

6. In `MainActivity.kt`, add:

   - `val singleFileFolderPicker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { ... }` that calls `viewModel.findSingleFileImports(uri, data.flags)`, with the same null/error handling as the existing launchers.
   - `onAddSingleFiles` parameter and sheet item for a new resource label such as `"Add individual files from folder"`.
   - Launch `Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)`.
   - Add a preview dialog or reuse `BulkImportPreviewDialog` in a mode that only shows `"FILE"` candidate names and an optional shared tag, without the folder-tag checkbox.
   - Keep `canImport` false while `isFindingSingleFiles` is true.

7. In `MainActivity.kt`, render a dedicated preview after existing dialogs:

   - Title: `Review individual files to import`.
   - List each candidate title and `1 track`.
   - Include an optional shared-tag `OutlinedTextField`.
   - Confirm button text: `Import N books`.
   - Cancel and dismiss behavior must not be enabled while an import is running.

8. In `strings.xml`, add user-facing strings for:

   - the new menu label and description
   - `"Review individual files to import"`
   - `"No new audio files were found in that folder. Subfolders, non-audio files, and files already in your library are skipped."`
   - a help entry describing direct children only and natural-name ordering
   - optional shared tag and import count reuse existing `bulk_import_shared_tag_label` and `bulk_import_continue` resources where wording remains accurate.

9. Update the About and Help copy only as needed so users know the library supports a fifth import mode. Keep existing descriptions for combining folder tracks, playlists, and recursive bulk import unchanged unless the new option is being summarized.

10. Add JVM tests:

   - Direct-folder planning creates exactly one `"FILE"` candidate per audio file.
   - Subdirectories are ignored.
   - Playlist and non-audio files are ignored.
   - Natural filename order is preserved.
   - A malformed or unnamed direct child is handled as the existing scanner specifies, and does not silently become a book.
   - `filterImportedBulkCandidates` rejects any candidate whose track URI was already imported, and rejects later duplicate batch entries.

11. If instrumentation coverage is practical, add a database test that inserts two `"FILE"` candidates and verifies one track for each book and that both titles/source URIs persist. Otherwise run the existing local database tests and state that instrumented coverage was not added.

## Guardrails & Edge Cases

- Scan only direct children of the selected SAF tree. Do not reuse recursive `walkTree` for discovery.
- Import a supported audio file as exactly one book with exactly one track and no accidental chapter grouping.
- Use natural filename order only for preview/discovery consistency; database insertion order may remain explicit and deterministic.
- Skip directories, M3U/M3U8 files, unsupported extensions, already imported source URIs, and already imported track URIs.
- Recheck duplicates immediately before writing, because the library can change while the preview is open.
- Persist only the read permission grant for the selected tree; do not persist file/child grants separately.
- Do not hold an `Activity` or `Context` reference in `LibraryViewModel`.
- Keep database writes and duration probing off `Dispatchers.Main`; use `withContext(Dispatchers.IO)`.
- Wrap SAF metadata failures, revoked permissions, and unsupported duration probes as the existing import error categories.
- Do not add Room migration or legacy SDK compatibility.
- Keep all Room insert/query work in `@Transaction`/suspend paths.
- Preserve existing file, folder, playlist, and recursive bulk imports unchanged.

## Progress Checklist

- [x] 1. `BulkImporter.kt`: add `planSingleFileCandidates` (pure planning function)
- [x] 2. `BulkImporter.kt`: add `discoverSingleFileImports` (direct SAF children only)
- [x] 3. `LibraryViewModel.kt`: add single-file state fields + `findSingleFileImports`
- [x] 4. `LibraryViewModel.kt`: add `importSingleFileCandidates`
- [x] 5. `MainActivity.kt`: add `singleFileFolderPicker` launcher + sheet item + `canImport` guard
- [x] 6. `MainActivity.kt`: add dedicated single-file preview dialog
- [x] 7. `strings.xml`: add menu/preview/error/help strings
- [x] 8. `BulkImporterTest.kt`: add JVM tests for planning + duplicate filtering
- [x] 9. `BookDatabaseTest.kt`: add instrumented FILE-candidate test (if practical)
- [x] 10. Run `./gradlew compileDebugKotlin` and unit tests; fix issues
- [x] 11. Update Summary / Modified Files / Implementation Notes sections

## Summary

Added a fifth import mode: pick a folder via SAF and each supported audio file directly inside it becomes its own one-track library book (sourceType "FILE"). Discovery scans direct children only, skips directories/non-audio/already-imported files, previews candidates with an optional shared tag, and re-checks duplicates before writing.

## Modified Files

- app/src/main/java/io/github/prairietree/bookmediaplayer/library/BulkImporter.kt — added planSingleFileCandidates (pure planning) and discoverSingleFileImports (direct SAF children only, non-fatal duration probing).
- app/src/main/java/io/github/prairietree/bookmediaplayer/library/LibraryViewModel.kt — added single-file state fields, findSingleFileImports, setSharedSingleFileTag, dismissSingleFilePreview, importSingleFileCandidates (reuses insertBulkImports transaction).
- app/src/main/java/io/github/prairietree/bookmediaplayer/MainActivity.kt — folder picker launcher, fifth Add-book sheet item, SingleFileImportPreviewDialog, canImport guard, Help topic.
- app/src/main/java/io/github/prairietree/bookmediaplayer/library/PlaylistImporter.kt — MAX_DOCUMENTS visibility widened to internal for reuse by single-file discovery.
- app/src/main/res/values/strings.xml — add_single_files, add_single_file_description, single_file_import_preview_title, help_single_files_description.
- app/src/test/java/io/github/prairietree/bookmediaplayer/library/BulkImporterTest.kt — 3 new JVM tests (planning order, non-audio/directory skipping, dedup by trackUri).
- app/src/androidTest/java/io/github/prairietree/bookmediaplayer/library/BookDatabaseTest.kt — instrumented test: insertBulkImports creates one-track FILE books and applies the shared tag.

## Implementation Notes & Edge Cases

- Discovery scans direct children only (SAF tree depth 1); directories and non-audio extensions are skipped, duration probing failures are non-fatal.
- planSingleFileCandidates filters with filterNot { it.isDirectory } — direct children have path == name (no '/'), so a path-separator filter would exclude everything (bug found and fixed during build).
- Import reuses the existing insertBulkImports Room transaction with sharedTag; duplicates are re-checked against the DB at import time.
- Verification: compileDebugKotlin OK; 35/35 unit tests pass; new instrumented test passes on emulator-5554 (11 other instrumented failures proven pre-existing via git-stash baseline).

## Code Review

To be completed by the reviewer.

## Code Review (2026-12-22)

Scope: 7 modified files + progress log. Not re-run (read-only audit); builder reports compile OK and 35/35 JVM tests passing.

### Critical
None.

### Warning

1. **Concurrent-scan guards are asymmetric** — `library/LibraryViewModel.kt:110`, `:144`, `:485`. The new `findSingleFileImports` (line 190) checks `isFindingBulkImports`, but `findPlaylists` (110), `findBulkImports` (144) and the import entry at 485 do not check `isFindingSingleFiles`. The UI `canImport` guard hides this, but the ViewModel is the source of truth; a picker result delivered while a single-file scan runs can start a second scan, and both write `error`/preview state and share the `isImporting` flag.
   ```kotlin
   // line 110
   if (s.isImporting || s.isFindingPlaylists || s.isFindingBulkImports || s.isFindingSingleFiles) return
   // line 144
   if (current.isImporting || current.isFindingPlaylists || current.isFindingBulkImports || current.isFindingSingleFiles) return
   // line 485: same addition
   ```
   Cleaner: add `val isBusy get() = isImporting || isFindingPlaylists || isFindingBulkImports || isFindingSingleFiles` to `LibraryState` and use it everywhere.

2. **Unbounded sequential duration probing in discovery** — `library/BulkImporter.kt` `discoverSingleFileImports` (`probeDurationMs` per file, up to `MAX_DOCUMENTS` = 10,000). `MediaMetadataRetriever` over SAF is slow (~tens–hundreds of ms/file), so a large flat folder can spin `isFindingSingleFiles` for minutes with no cancel/progress and the work is not cancellation-aware. Consider probing after the user confirms (the playback path already has `backfillBookDuration` for FILE books), or at least `ensureActive()` between files and a lower cap for this mode.
   ```kotlin
   // in importer: leave durationMs = null and rely on backfillBookDuration(), or
   candidate.tracks.map { track ->
       currentCoroutineContext().ensureActive()
       track.copy(durationMs = probeDurationMs(resolver, Uri.parse(track.uri)))
   }   // requires making discoverSingleFileImports suspend
   ```

3. **Uncaught `RuntimeException` types in `viewModelScope`** — `LibraryViewModel.kt` `findSingleFileImports` / `importSingleFileCandidates` catch only Security/IO/IllegalArgument/SQLite. SAF providers commonly throw `IllegalStateException`, `UnsupportedOperationException`, or `DeadObjectException` (RemoteException→RuntimeException) from `ContentResolver.query`; these would crash the app. (Same gap exists in the bulk path, so this is pre-existing pattern, but the new code should not copy it.) Add a final `catch (error: RuntimeException)` that rethrows `CancellationException` and maps to `R.string.import_error`.

### Suggestion

1. **Title includes file extension** — `BulkImporter.kt` `planSingleFileCandidates` sets `title = document.name` (e.g. `Chapter 1.mp3`). Strip the extension for library display: `document.name.substringBeforeLast('.', document.name)` (keep the full name for track title/natural sort if desired). Update `BulkImporterTest` expectations accordingly.
2. **Formatting** — `BulkImporter.kt` `discoverSingleFileImports`: `getColumnIndexOrThrow(` has its continuation line at column 0; `LibraryViewModel.kt` has a double blank line before `importSingleFileCandidates` and a >120-char guard line (190). Tidy to match the surrounding style.
3. **Duplicated code** — `findSingleFileImports`/`importSingleFileCandidates` and the dialog are near-copies of the bulk versions; and `discoverSingleFileImports` re-implements the child query that `discoverBulkImports` already has. Acceptable now; consider extracting a shared `listDirectChildren()` helper.
4. **Dialog UX** — `SingleFileImportPreviewDialog` could show the count/skipped info and uses `bulk_import_shared_tag_label`/`bulk_import_continue` strings (fine reuse, but verify wording reads correctly for single files).
5. **Test coverage** — no test asserts that `filterImportedBulkCandidates` drops already-imported single files via `sourceUri` vs `trackUri` for FILE candidates in the ViewModel path (covered only at planner level).

### Checklist results

- **Media3 & Foreground Service**: Passed — no playback/service/MediaController code touched.
- **Coroutine & Concurrency**: Issues — see Warnings 1–3. `Dispatchers.IO` used correctly for SAF/DB work; `insertBulkImports` is `@Transaction` (BookDatabase.kt:124), so multi-book + tag insertion is atomic.
- **Scoped Storage & Permissions**: Passed — `ACTION_OPEN_DOCUMENT_TREE` launched with READ + PERSISTABLE flags (MainActivity.kt:~392); `persistReadPermission` validates the read grant and calls `takePersistableUriPermission` on the tree URI before scanning; child document URIs are tree-derived so they inherit the persisted grant.
- **Compose State & Performance**: Passed — state read via `collectAsStateWithLifecycle`; dialog `LazyColumn` uses stable unique `key = { it.sourceUri }`; preview list is bounded by `heightIn(max = 320.dp)`.

## Review Fixes Applied (2026-12-22)

- **W1 (asymmetric guards)**: Added `isBusy` computed property to `LibraryState` (`isImporting || isFindingPlaylists || isFindingBulkImports || isFindingSingleFiles`). Replaced all ad-hoc guard conditions in `findPlaylists`, `findBulkImports`, `importDocument`, and `importSingleFileCandidates` with `if (state.isBusy) return`. `findSingleFileImports` already checked all four flags; now uses `isBusy` for consistency.
- **W2 (unbounded duration probing)**: `discoverSingleFileImports` is now a `suspend` function that calls `currentCoroutineContext().ensureActive()` at entry and before each `probeDurationMs` call, making the loop cancellation-aware. The call site in `LibraryViewModel.findSingleFileImports` already runs inside `withContext(Dispatchers.IO)`, so no call-site change was needed.
- **W3 (uncaught RuntimeException)**: Added `catch (error: CancellationException) { throw error }` followed by `catch (error: RuntimeException)` as the final catch blocks in both `findSingleFileImports` and `importSingleFileCandidates`. Cancellation is rethrown to preserve structured concurrency; all other `RuntimeException` subclasses are logged and mapped to `R.string.import_error`.

Verification: `./gradlew compileDebugKotlin` succeeds; `./gradlew testDebugUnitTest` passes 35/35 tests with 0 failures.

## Review Fixes Applied (2026-12-22, follow-up suggestions)

- **S1 (residual unguarded entry point)**: `importPlaylist` now checks `_state.value.isBusy` instead of only `isImporting`, matching the W1 guard pattern.
- **S2 (title includes file extension)**: `planSingleFileCandidates` now sets the book title to `document.name.substringBeforeLast('.', document.name)` (extension stripped); the track title keeps the full filename. `BulkImporterTest` expectations updated (book title `track2`/`track10`, track title still `track2.mp3`).
- **S3 (formatting leftovers)**: Fixed the `getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)` continuation line in `discoverSingleFileImports` and removed the double blank line before `importSingleFileCandidates` in `LibraryViewModel`.

Verification: `./gradlew compileDebugKotlin` succeeds; `BulkImporterTest` passes.

## Known Issues

- None.

## Code Review (2026-12-22, follow-up after review fixes)

Scope: re-audit of `git diff` (7 modified files) after W1–W3 fixes. Read-only; builder reports `compileDebugKotlin` OK and 35/35 JVM tests passing (not re-run).

### Critical
None.

### Warning
None. Previous Warnings verified resolved:
- **W1 resolved** — `LibraryState.isBusy` (`LibraryViewModel.kt:45`) is used by `findPlaylists` (115), `findBulkImports` (149), `findSingleFileImports` (195), `importBulkCandidates` (283), `importSingleFileCandidates` (330) and `importDocument` (500).
- **W2 resolved** — `discoverSingleFileImports` (`BulkImporter.kt`) is `suspend`, calls `currentCoroutineContext().ensureActive()` on entry and before each `probeDurationMs`; the only caller runs inside `withContext(Dispatchers.IO)`, and `map` is inline so the suspend call is legal. `probeDurationMs` itself is still a blocking call, so cancellation takes effect between files (acceptable).
- **W3 resolved** — both single-file coroutines catch `CancellationException` (rethrown) before the new `RuntimeException` fallback. Catch order is correct: `CancellationException` is an `IllegalStateException`, not an `IllegalArgumentException`/`SQLiteException`, so it is not swallowed by the earlier handlers; `finally` still resets `isFindingSingleFiles`/`isImporting`.

### Suggestion
1. **Residual unguarded entry point** — `LibraryViewModel.kt:458` `importPlaylist` still checks only `isImporting`. Practically unreachable (the playlist picker is modal and only shown after a scan finishes), but for consistency with W1: `if (_state.value.isBusy) return`. Pre-existing code, not part of this feature.
2. **Title includes file extension** (carried over) — `planSingleFileCandidates` sets `title = document.name` (`Chapter 1.mp3`). Prefer `document.name.substringBeforeLast('.', document.name)` for the book title and keep the full name for the track; update `BulkImporterTest` expectations.
3. **Formatting leftovers** — `BulkImporter.kt` `discoverSingleFileImports`: `getColumnIndexOrThrow(` continuation line `DocumentsContract.Document.COLUMN_DISPLAY_NAME)` sits at column 0; `LibraryViewModel.kt` has a double blank line before `importSingleFileCandidates`. Fix:
   ```kotlin
   val nameColumn = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
   ```
4. **Duplication** (carried over) — child-listing cursor loop duplicates `discoverBulkImports`/`queryRootDocument`; consider a shared `listDirectChildren()` helper.
5. **Test coverage** (carried over) — no JVM test covers the `suspend` cancellation path or the ViewModel's `isBusy` guards; a small `LibraryViewModel` test (or a `runTest` cancelling `discoverSingleFileImports` with a fake resolver) would lock in W1/W2.

### Checklist results
- **Media3 & Foreground Service**: Passed — no playback/service/MediaController code touched.
- **Coroutine & Concurrency**: Passed — blocking SAF/DB work on `Dispatchers.IO`; cancellation rethrown; `insertBulkImports` is `@Transaction`; busy-guards now symmetric across all scan/import entry points except the note in Suggestion 1.
- **Scoped Storage & Permissions**: Passed — `ACTION_OPEN_DOCUMENT_TREE` with READ + PERSISTABLE flags; `persistReadPermission` runs before scanning; child URIs derive from the tree URI.
- **Compose State & Performance**: Passed — dialog `LazyColumn` uses stable `key = { it.sourceUri }`, bounded height; `canImport` includes `!isFindingSingleFiles`; dialog controls disabled while `isImporting`.
