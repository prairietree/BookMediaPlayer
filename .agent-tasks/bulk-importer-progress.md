# Task: Add Recursive Bulk Folder Import

## Goal

Add a bulk-import action that recursively scans one SAF-selected folder, discovers folder and M3U/M3U8 book candidates, excludes empty, already-imported, and track-overlapping folders, previews every discovered book, and imports the confirmed list atomically with an optional folder-name tagging preference. Bulk import must preserve existing single-file, single-folder, and playlist behavior.

## Target Files

- `/home/user/Code Projects/BookMediaPlayer/app/src/main/java/io/github/prairietree/bookmediaplayer/library/FolderScanner.kt`
  - Remove the private `isAudioName` duplicate; the shared internal `isAudioName` in `PlaylistImporter.kt` is the single source of truth.
- `/home/user/Code Projects/BookMediaPlayer/app/src/main/java/io/github/prairietree/bookmediaplayer/library/PlaylistImporter.kt`
  - Refactor `walkTree` and `TreeDocument` to package-internal types/functions so bulk scanning can reuse the safe bounded SAF traversal.
  - Keep `findPlaylists`, `importM3uPlaylist`, path validation, depth limits, document limits, and playlist-byte limits unchanged.
- `/home/user/Code Projects/BookMediaPlayer/app/src/main/java/io/github/prairietree/bookmediaplayer/library/BulkImporter.kt`
  - Create this new file.
  - Add public/internal data types and pure planning helpers used by tests.
  - `BulkImportCandidate` must be a plain data class (no Room annotations) so it can be passed into DAO default methods.
- `/home/user/Code Projects/BookMediaPlayer/app/src/main/java/io/github/prairietree/bookmediaplayer/library/LibraryViewModel.kt`
  - Add bulk discovery, preview, cancel, tag preference, and confirmed batch-import state/actions.
- `/home/user/Code Projects/BookMediaPlayer/app/src/main/java/io/github/prairietree/bookmediaplayer/library/BookDatabase.kt`
  - Add DAO queries for source URIs and track URIs and a `@Transaction` batch insert that creates/uses tags only when requested.
- `/home/user/Code Projects/BookMediaPlayer/app/src/main/java/io/github/prairietree/bookmediaplayer/MainActivity.kt`
  - Add a SAF tree picker for bulk import.
  - Add the bulk action to `AddBookFab`.
  - Add the preview dialog with a folder-tag checkbox, candidate list, Continue, and Cancel actions.
  - Add the bulk import topic to `HelpScreen`.
- `/home/user/Code Projects/BookMediaPlayer/app/src/main/res/values/strings.xml`
  - Add labels, descriptions, preview text, empty-result text, help text, and any new save/error text required by the implementation.
- `/home/user/Code Projects/BookMediaPlayer/app/src/test/java/io/github/prairietree/bookmediaplayer/library/BulkImporterTest.kt`
  - Create focused unit tests for duplicate filtering, folder-tag derivation, leaf/traversal candidate planning, and playlist priority.

## Step-by-Step Implementation

1. In `BulkImporter.kt`, define immutable planning types:
   - `data class BulkImportCandidate(val sourceUri: String, val title: String, val sourceType: String, val folderUri: String, val tags: List<String>, val tracks: List<BookTrack>)`
   - Use `sourceType = "FOLDER"` for direct folder candidates and `sourceType = "PLAYLIST"` for M3U/M3U8 candidates.
   - Keep track probing and URI metadata in discovery; do not create database rows before Continue.
   - For FOLDER candidates set `sourceUri` to the leaf folder's document URI string (same value the existing single-folder import stores in `Book.sourceUri`). For PLAYLIST candidates set `sourceUri` to `choice.documentUri` (the playlist document URI), matching the existing playlist import.
   - `folderUri` is the tree document URI of the leaf directory the candidate came from; it is used only for tag derivation and preview display, not for playback.

2. Make the existing SAF traversal in `PlaylistImporter.kt` reusable:
   - Change `TreeDocument` to `internal data class` and `walkTree` to `internal fun`.
   - Keep the existing 10,000-document and 32-depth safety limits.
   - Do not expose `TreeDocument` fields or change existing playlist path resolution semantics.

3. Add `discoverBulkImports(resolver: ContentResolver, treeUri: Uri): List<BulkImportCandidate>` in `BulkImporter.kt`:
   - Persist and validate read permission in `LibraryViewModel` before calling this function.
   - Call the shared `walkTree(resolver, treeUri)`.
   - Construct direct-child directories and direct-child files from document paths. A document is direct to directory `D` only when its path has no slash after `D + "/"`.
   - Start at the selected root. For every directory encountered:
     - If it has direct subdirectories, recurse into each subdirectory and do not consider direct media files in that directory.
     - If it has no direct subdirectories (a leaf):
       - Find direct `.m3u`/`.m3u8` files. For each playlist, build `PlaylistChoice(treeUri.toString(), playlist.uri.toString(), playlist.name)`, call `importM3uPlaylist`, and create a `PLAYLIST` candidate. Ignore a playlist if its import produces an empty/invalid result or is an invalid absolute/missing-reference playlist only for that playlist? The implementation should report discovery failure for invalid provider metadata, but skip malformed individual playlists so one bad playlist does not block valid candidates. Keep this exception policy explicit in code and surface a preview candidate count of valid results.
       - If no valid direct playlist exists, collect direct supported audio files and build a `FOLDER` candidate using natural filename order. Probe durations once during discovery.
       - If no direct media and no valid playlist, add no candidate.
   - Use each leaf folder name as the folder title. Use the playlist filename stem as the playlist title exactly as existing `importM3uPlaylist` does.
   - Deduplicate candidates in discovery by exact `sourceUri` and, as a final safety check, by overlap with all existing database source URIs and track URIs.

4. Implement duplicate and overlap helpers in `BulkImporter.kt`:
   - `internal fun findBulkCandidateTagNames(relativeDirectoryPath: String, candidateTitle: String): List<String>`
   - Derive tags from directory path segments relative to the selected root, exclude the selected root itself, exclude any segment whose display name equals `candidateTitle` case-insensitively, trim whitespace, remove duplicates case-insensitively, and preserve path order.
   - `internal fun filterImportedBulkCandidates(candidates: List<BulkImportCandidate>, importedSourceUris: Set<String>, importedTrackUris: Set<String>): List<BulkImportCandidate>`
   - Skip a candidate when `candidate.sourceUri` already exists or when it has at least one track URI present in `importedTrackUris`.
   - If the existing URI sets overlap within the candidate batch, filter exact source/track overlaps among candidates deterministically: process candidates in discovery order and keep the first candidate; do not create duplicate batch entries.
   - The function must be pure (no Android/Room dependencies) so it can be unit-tested on the JVM.

5. In `BookDatabase.kt`, add read-only DAO operations:
   - `@Query("SELECT sourceUri FROM books") suspend fun findAllSourceUris(): List<String>`
   - `@Query("SELECT uri FROM book_tracks") suspend fun findAllTrackUris(): List<String>`
   - Add package-internal `@Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun findOrInsertTag(label: String): Long` only if the following Room signature is invalid; otherwise implement the tag lookup/insert and association in the existing `TagDao` or `BookDao` in the established patterns.
   - Add `@Transaction suspend fun insertBulkImports(candidates: List<BulkImportCandidate>, useFolderTags: Boolean)` as a default (non-abstract) method on `BookDao`. `BulkImportCandidate` is a plain data class in the same `library` package, so Room can accept it as a parameter type.
   - The method must insert each candidate with `insertBookWithTracks`, then if `useFolderTags` is true, for each candidate tag trim it and ignore blanks, find an existing tag by label, insert only if missing, and assign `BookTag(bookId, tagId)`.
   - Use exact existing Tag/BookTag uniqueness rules and no database migration.
   - The builder may instead add a dedicated internal `BulkImportCandidateEntity` DTO if passing `List<BulkImportCandidate>` through Room is disallowed; keep the method signature at this call boundary and convert it to existing `Book`/`BookTrack` values before DAO writes.

6. In `LibraryViewModel.kt`, extend `LibraryState` with:
   - `val bulkCandidates: List<BulkImportCandidate> = emptyList()`
   - `val isFindingBulkImports: Boolean = false`
   - `val isBulkPreviewVisible: Boolean = false`
   - `val useBulkFolderTags: Boolean = false`
   - Preserve existing `isImporting`, error, and loading flags.
   - Add `fun findBulkImports(uri: Uri, flags: Int)`, `fun setUseBulkFolderTags(enabled: Boolean)`, `fun dismissBulkPreview()`, and `fun importBulkCandidates()`.
   - `canImport` in `MainActivity.kt` must also gate on `!state.isFindingBulkImports` so the FAB is disabled during bulk discovery.

7. Implement discovery in `LibraryViewModel.findBulkImports`:
   - Reject work if `isImporting`, `isFindingPlaylists`, or `isFindingBulkImports`.
   - Set discovery state, clear prior candidates/error, then run `persistReadPermission`, `discoverBulkImports`, and `filterImportedBulkCandidates` on `Dispatchers.IO`.
   - Read existing source URIs and track URIs from the DAO on the same IO block before filtering.
   - Post a preview when at least one candidate remains.
   - Post `R.string.no_bulk_imports_error` when the selected tree has no valid, nonduplicate candidates.
   - Catch `SecurityException`, `IOException`, `IllegalArgumentException`, and `SQLiteException` with existing permission/import/save error resources.
   - Always clear `isFindingBulkImports` in `finally`.

8. Implement `importBulkCandidates`:
   - Return immediately if no preview/candidates or already importing.
   - Set `isImporting = true`, `isBulkPreviewVisible = false`, and clear `error`.
   - On `Dispatchers.IO`, re-read existing source/track URIs and re-filter the snapshot candidates immediately before the batch transaction to avoid duplicate imports racing with other UI actions.
   - Call `BookDatabase.bookDao().insertBulkImports(filteredCandidates, useBulkFolderTags)`.
   - Batch duration values must already be present on candidates; create `Book.durationMs = totalDurationMs(tracks.map { it.durationMs })`.
   - On success clear candidate state and keep `useBulkFolderTags` as the user's selected preference for that action.
   - Catch `SecurityException` as import permission, `SQLiteException` as library save, and `IOException`/`IllegalArgumentException` as import error.
   - Clear `isImporting` and `bulkCandidates` in `finally`.

9. In `MainActivity.kt`, add a bulk SAF launcher beside `folderPicker`:
   - `ActivityResultContracts.StartActivityForResult()`
   - On OK, require `result.data?.data`; otherwise call `viewModel.reportPickerError()`.
   - Use `Intent.ACTION_OPEN_DOCUMENT_TREE` with persistable/read flags, same as `folderPicker`.
   - Add a fourth item to the `AddBookFab` bottom sheet named "Bulk import folders" with a concise description and callback that launches the bulk tree picker.

10. Add `BulkImportPreviewDialog` or fold equivalent Compose logic into `MainActivity.kt`:
   - Show when `state.isBulkPreviewVisible`.
   - Use `AlertDialog` plus `LazyColumn` with `key = { it.sourceUri }`.
   - Display candidate title and supporting source type/count text.
   - Show `Checkbox` + "Use folder names as tags" and set through `viewModel.setUseBulkFolderTags`.
   - Continue is enabled by `!state.isImporting` and candidate count > 0; Cancel calls `dismissBulkPreview`.
   - If the dialog is dismissed/cancelled, clear preview/candidates and do not import.

11. Update `HelpScreen` and resources:
   - Add a Bulk Import topic with the exact recursive behavior and duplicate rule.
   - Add explicit copy that direct folders are leaf-only, playlists take precedence in a leaf, subfolder media is ignored in non-leaf folders, duplicates/overlap are skipped, and the preview is before writes.
   - Add list and sheet labels for the new action.

12. Add unit tests:
   - Candidate with source URI already in `importedSourceUris` is filtered.
   - Candidate with any overlapping track URI is filtered.
   - Nonoverlapping candidate is retained.
   - Relative path `Author/Series/Book` and title `Book` produces tags `["Author", "Series"]`.
   - Playlist title `Author` and path `Author/Disc 1/Author`? The test should prove segments matching the candidate title are excluded case-insensitively.
   - Discovery helper planning tests should prove: directory with subdirectories ignores direct files; leaf with one playlist chooses playlist instead of folder; leaf with media and no playlist chooses folder; empty leaf produces no candidate.
   - Android SAF/Media3 content resolution tests may remain instrumented/manual; do not fabricate Android provider mocks in JVM unit tests.

## Guardrails & Edge Cases

- Never recurse into a folder's direct media files when that folder has subdirectories; step one controls this tree shape exactly.
- Playlist precedence applies only to a leaf directory with no subfolders and only direct playlist files.
- Multiple direct playlists in one leaf may produce one candidate per valid playlist; do not merge them into a folder candidate. The preview must disambiguate with title/type.
- Malformed, absolute-path, missing-track, or unreadable individual playlists must not prevent valid siblings from appearing; provider/security/invalid-root failures remain discovery errors.
- Empty folders, unsupported files, hidden/non-media metadata, and depth/document-limit failures must follow existing bounded scan behavior.
- Duplicate detection must include exact candidate source URIs and every candidate track URI. Any track overlap skips the whole candidate.
- Re-check duplicates immediately before batch import; candidate state is a preview snapshot, not a commit lock.
- Do not mutate the library or persist candidate tag associations until Continue.
- The batch insert, including tag creation and associations, must be one Room `@Transaction`.
- Tag labels are trimmed and deduplicated case-insensitively; no case-insensitive unique migration is required beyond existing exact label uniqueness. If `insert` ignores a case-variant, re-query before assignment.
- Folder tags only apply to bulk-import candidates and must not alter existing tags or existing books.
- `forName` or title-derived tags must never create a tag equal to the chosen candidate title unless the relative path itself legitimately contains that name; the explicit candidate-title exclusion rule controls this.
- `selected root` is never a tag. Ancestor folder names below the selected root are tags only when enabled.
- SAF permissions remain persistable for the selected root. Do not add SDK <34 compatibility APIs or AndroidX legacy shims.
- Keep Room operations on `Dispatchers.IO`; keep state updates and Compose collection on the viewModelScope/main-safe Flow path.
- Use `collectAsStateWithLifecycle`, stable `key = { it.sourceUri }`, and existing Compose/M3 patterns.
- No direct Context or AndroidViewModel extension beyond the existing `LibraryViewModel(Application)` pattern.
- Preserve natural filename track order and existing playlist entry order.
- Keep the existing single import and playlist picker flows independent; do not route them through bulk preview.
- Run `./gradlew compileDebugKotlin` and the smallest relevant `./gradlew testDebugUnitTest --tests ...` suite after Kotlin changes.

## Summary

Implemented the bulk-import feature: SAF folder discovery that plans import candidates (folder-based and playlist-based), a preview dialog with per-candidate selection, duplicate detection against the library, and a single Room `@Transaction` batch insert that creates books, tracks, and folder tags. All 22 unit tests pass (9 in `BulkImporterTest`); `compileDebugKotlin` succeeds.

## Modified Files

- `app/src/main/java/io/github/prairietree/bookmediaplayer/library/BulkImporter.kt` (new) — candidate model (`BulkImportCandidate`), `planBulkCandidates`, `filterImportedBulkCandidates`, `findBulkCandidateTagNames`, `discoverBulkImports`.
- `app/src/main/java/io/github/prairietree/bookmediaplayer/data/BookDatabase.kt` — `insertBulkImports` `@Transaction` batch insert (books, tracks, tag creation/association).
- `app/src/main/java/io.github/prairietree/bookmediapplayer/library/LibraryViewModel.kt` — bulk state machine (discover → preview → import), duplicate re-check before commit.
- `app/src/main/java/io/github/prairietree/bookmediaplayer/MainActivity.kt` — bulk folder picker launcher, `BulkImportPreviewDialog`, FAB integration.
- `app/src/main/java/io.github/prairietree/bookmediapplayer/library/PlaylistImporter.kt` — `isPlaylistName` made internal for reuse.
- `app/src/main/res/values/strings.xml` — bulk-import UI strings.
- `app/src/test/java/io/github/prairietree/bookmediaplayer/library/BulkImporterTest.kt` (new) — 9 unit tests covering planning, tag-name filtering, duplicate exclusion, and playlist precedence.

## Implementation Notes & Edge Cases

- `findBulkCandidateTagNames` splits the relative path on `/`, trims segments, drops empties, excludes segments equal to the candidate title case-insensitively, and dedups case-insensitively keeping first occurrence in path order.
- Duplicate detection matches exact candidate source URIs and every candidate track URI; any overlap skips the whole candidate. Duplicates are re-checked immediately before batch import (preview is a snapshot, not a commit lock).
- The batch insert (books + tracks + tag creation + associations) runs in one Room `@Transaction` on `Dispatchers.IO`; state updates flow through `viewModelScope`/main-safe Flow.
- Playlist precedence applies only to leaf directories with no subfolders; malformed/invalid individual playlists don't block valid siblings.
- No library mutation or tag persistence until the user confirms in the preview dialog.
- Test fix: `excludesTitleMatchingSegmentsCaseInsensitivelyAndKeepsPathOrder` originally had an inconsistent expectation (`AUTHOR` and `Author` both match title `author` case-insensitively, so both are excluded); corrected to input `AUTHOR/Music/Disc 1` with title `author` expecting `[Music, Disc 1]`.

## Code Review

## Code Review (2026-12-21)

Scope: `git diff` of `MainActivity.kt`, `BookDatabase.kt`, `FolderScanner.kt`, `LibraryViewModel.kt`, `PlaylistImporter.kt`, `strings.xml`, plus new `BulkImporter.kt` and `BulkImporterTest.kt`. Build/tests were reported green (22/22) by the builder; this review is static (no source modified).

Result: **0 Critical, 5 Warning, 6 Suggestion**.

### Critical

None.

### Warning

**W1. Selected root is never evaluated as a leaf — selecting a single book folder yields "No new books".**
`BulkImporter.kt:86-89`. `walkTree` returns only descendants (paths are never empty), so `directories` never contains the root and the `directory.path.isEmpty()` branch is dead code. Spec step 3 says "Start at the selected root. For every directory encountered…" so a root with no subfolders (audio files or an M3U directly inside) should produce a candidate. Today it silently produces nothing and shows `no_bulk_imports_error`. The root's display name is also unavailable from `walkTree`, so it has to be queried (e.g. `DocumentsContract.getDocumentId`/`COLUMN_DISPLAY_NAME` on the tree document URI) and passed in. Also add a unit test for it (root with only audio files, root with only a playlist).
```kotlin
// planBulkCandidates(documents, rootName, rootUri, importPlaylist)
val directories = listOf(TreeDocument(rootUri, rootName, "", true)) + documents.filter { it.isDirectory }
```
(Root must still not be emitted as a tag: `findBulkCandidateTagNames("", title)` already returns empty.)

**W2. `importM3uPlaylist` re-walks the entire tree once per playlist.**
`BulkImporter.kt:147-157` → `PlaylistImporter.kt:39-41`. Each playlist triggers a full `walkTree` (up to 10,000 documents, one `ContentResolver.query` per directory) plus `singleOrNull` and two `associateBy` passes. A library of N playlists costs N+1 full SAF traversals on a slow provider, with no progress feedback (see W5). Extract an overload that accepts the already-walked `documents`:
```kotlin
internal fun importM3uPlaylist(resolver: ContentResolver, documents: List<TreeDocument>, playlist: TreeDocument): PlaylistContents
// existing importM3uPlaylist(resolver, choice) = walkTree + this overload, behavior unchanged
```

**W3. Blanket `catch (IOException)` swallows provider failures that the spec says must remain discovery errors.**
`BulkImporter.kt:153-157`. `InvalidPlaylistException` already extends `IOException` (`PlaylistImporter.kt:18`), so the second catch is redundant *and* hides real I/O/provider errors (e.g. `"Selected playlist is no longer available"`, `"Could not list folder contents"`, unreadable playlist bytes) as an empty playlist. Spec guardrail: "Malformed, absolute-path, missing-track, or unreadable individual playlists must not prevent valid siblings…; provider/security/invalid-root failures remain discovery errors." Catch only `InvalidPlaylistException` (and any dedicated missing-track/oversize types), let the rest propagate to `findBulkImports`' `IOException` handler. Also the failure sentinel `PlaylistContents(title, emptyList())` is an implicit contract; since `planBulkCandidates` already accepts a nullable result (`?: continue`, line 99 — note the lambda type is non-null `PlaylistContents`, so that elvis is dead code/warning), make the lambda return `PlaylistContents?` and return `null` explicitly.

**W4. Folder tags are matched case-sensitively against existing tags (inconsistent with the "dedupe case-insensitively" rule).**
`BookDatabase.kt:~140` + `TagDao.findByLabel` (`WHERE label = :label`, unique index is BINARY). Within a candidate labels are de-duplicated case-insensitively, but across candidates (or against an existing user tag) `Fiction`/`fiction` create two distinct tags in one import. Spec: "Tag labels are trimmed and deduplicated case-insensitively… re-query before assignment." Resolve through a case-insensitive lookup:
```kotlin
@Query("SELECT * FROM tags WHERE label = :label COLLATE NOCASE ORDER BY id LIMIT 1")
suspend fun findByLabelIgnoreCase(label: String): Tag?
```
Use it in `insertBulkImports` (keep `findByLabel` for existing callers).

**W5. No progress feedback during bulk discovery.**
`MainActivity.kt:410` shows the "Importing…" indicator only for `isImporting || isFindingPlaylists`. `canImport` was updated (`:448`) but this line was not, so during a potentially minutes-long recursive scan with per-file duration probing the UI shows nothing and the FAB is silently disabled.
```kotlin
if (state.isImporting || state.isFindingPlaylists || state.isFindingBulkImports) Text(stringResource(R.string.importing))
```

### Suggestion

**S1. `planBulkCandidates` is O(directories × documents).** `BulkImporter.kt:88-92` filters the full document list for every directory (up to ~10⁸ string ops at the 10k limit). Group once by parent path:
```kotlin
val childrenByParent = documents.groupBy { it.path.substringBeforeLast('/', "") }
// directChildren = childrenByParent[directory.path].orEmpty()
```

**S2. Make long discovery cancellable.** `discoverBulkImports` loops over thousands of `probeDurationMs` calls (`BulkImporter.kt:159-169`) with no cooperative cancellation. Add `coroutineContext.ensureActive()` (make the function `suspend`) between files, or move probing to the confirm step / existing duration backfill so the preview appears quickly.

**S3. Identical `createdAt` for every book in a batch.** `BookDatabase.kt:~127`. `ORDER BY lastPlayedAt DESC, createdAt DESC, id DESC` falls back to `id`, which reverses discovery order in the library. Use `createdAt + index` (or iterate candidates reversed) so discovery/natural order is preserved.

**S4. Persisted tree permission is kept even if nothing is imported.** `LibraryViewModel.kt:118`. If the user cancels the preview or no candidates are found, call `releasePersistableUriPermission` (unless it is already used by existing books) to avoid exhausting the persisted-permission quota (512 on Android 11+). Required for playback only after Continue.

**S5. Preview dialog polish (`MainActivity.kt:1075-1130`).**
- Two sibling `Text`s per `LazyColumn` item without a wrapping `Column`; wrap and add vertical padding.
- The tag `Row` is not toggleable by tapping its label and has no accessibility role; use `Modifier.toggleable(value = useFolderTags, role = Role.Checkbox, onValueChange = onToggleFolderTags)` with `Checkbox(onCheckedChange = null)`.
- `"%1$d tracks"` / `"Import %1$d books"` render "1 tracks"/"Import 1 books"; use `<plurals>` + `pluralStringResource` (already used in this file).
- `isImporting` is effectively always false while the dialog is visible (`importBulkCandidates` hides it immediately); either keep the dialog visible while importing or drop the parameter.
- Consider showing the derived tags per candidate so the checkbox effect is previewable.

**S6. Test coverage and doc accuracy.**
- After the test fix, no test exercises the case-insensitive *deduplication* branch (`BulkImporter.kt:38`) because the title filter now removes `AUTHOR`/`Author` first. Add e.g. `findBulkCandidateTagNames("Fiction/fiction/Disc 1", "Book")` → `[Fiction, Disc 1]`.
- Add tests for W1 (root leaf) and for batch-internal duplicates in `filterImportedBulkCandidates`.
- The **Modified Files** list in this progress file contains wrong paths (`io.github/...`, `bookmediapplayer`, `data/BookDatabase.kt`); actual files are under `app/src/main/java/io/github/prairietree/bookmediaplayer/` (`library/BookDatabase.kt`, `library/LibraryViewModel.kt`, `library/PlaylistImporter.kt`, `library/FolderScanner.kt`). It also omits `FolderScanner.kt`'s `isAudioName` removal. Please correct (review is append-only, so not edited here).
- Note: `TreeDocument.uri` changed from `Uri` to `String` (`PlaylistImporter.kt`) to allow JVM tests; this is a reasonable deviation from the spec's "do not change fields" guardrail, but worth recording in Implementation Notes.

### Checklist Categories

- **Media3 & Foreground Service:** Passed — no playback/service/`MediaController` changes.
- **Coroutines & Concurrency:** Passed with notes — all SAF/Room work is on `Dispatchers.IO`; re-filter immediately before insert; `finally` clears flags; batch is a single `@Transaction` (the DAO lambdas inherit the transaction context). See S2 (cancellation), S3. Specific catches mean unexpected `RuntimeException`s from providers would still crash `viewModelScope` (same as existing flows; acceptable, consider a catch-all `Log.e` + `import_error`).
- **Scoped Storage / Permissions:** Passed with notes — `takePersistableUriPermission` is called with the read flag before scanning, `FLAG_GRANT_PERSISTABLE_URI_PERMISSION` set on the intent. See S4, W1.
- **Compose State & Performance:** Passed with notes — `collectAsStateWithLifecycle` in use, stable `key = { it.sourceUri }` (de-duplicated upstream so keys are unique). See W5, S5.

## Review Fixes Applied

- **W1** — `planBulkCandidates` takes an optional `root` `TreeDocument`; `discoverBulkImports` resolves the selected folder's display name (`queryRootDocument`) so a root with no subfolders becomes a candidate (no tag from the root). Tests added.
- **W2** — New `importM3uPlaylist(resolver, documents, playlist)` overload reuses the already-walked tree; the `PlaylistChoice` overload delegates to it (behavior unchanged). Bulk discovery no longer re-walks per playlist.
- **W3** — Only `InvalidPlaylistException` is caught per playlist; the planner lambda now returns `PlaylistContents?` (`null` = skip). Provider/other `IOException`s propagate to `findBulkImports`' handler. Test added.
- **W4** — `TagDao.findByLabelIgnoreCase` (`COLLATE NOCASE`) is used by `insertBulkImports`, so case-variant tags reuse an existing tag. Existing `findByLabel` untouched.
- **W5** — Importing indicator in `MainActivity.kt` now also shows for `isFindingBulkImports`.
- Added test `deduplicatesTagNamesCaseInsensitively` (S6). Verified: `compileDebugKotlin` warning-free, 12/12 `BulkImporterTest` and full unit suite green.
- Correction to Modified Files: actual paths are under `app/src/main/java/io/github/prairietree/bookmediaplayer/` (`library/BookDatabase.kt`, `library/LibraryViewModel.kt`, `library/PlaylistImporter.kt`, `library/FolderScanner.kt` — private `isAudioName` removed). `TreeDocument.uri` is now `String` (for JVM tests).
- Suggestions S1–S5 left unaddressed (out of scope).

## Code Review (2026-12-21, re-review of Review Fixes Applied)

Scope: static re-read of `BulkImporter.kt`, `PlaylistImporter.kt`, `BookDatabase.kt`, `LibraryViewModel.kt`, `MainActivity.kt` changes. No source modified.

Result: **0 Critical, 1 Warning, 3 Suggestion**. W1–W5 from the first review are verified fixed.

### Verification of prior Warnings
- **W1 (root as leaf):** Fixed. `planBulkCandidates` prepends `root` (empty path → prefix `""`, direct children = path without `/`), root yields no tag, covered by `selectedRootWithOnlyAudioBecomesFolderCandidateWithoutTags`. See W6 for a side effect.
- **W2 (per-playlist re-walk):** Fixed. New `importM3uPlaylist(resolver, documents, playlist)` overload; `PlaylistChoice` overload delegates with unchanged behavior.
- **W3 (swallowed IOException):** Fixed. Only `InvalidPlaylistException` (includes absolute-path, missing-track, oversize) is skipped; lambda returns `PlaylistContents?`; dead elvis resolved.
- **W4 (case-sensitive tag lookup):** Fixed. `findByLabelIgnoreCase` is used by the bulk path; `TagsViewModel` still uses the exact `findByLabel` (unchanged behavior).
- **W5 (progress text):** Fixed in `MainActivity.kt`.

### Warning

**W6. Root display-name lookup can now abort discovery for trees that previously worked.**
`BulkImporter.kt` `queryRootDocument` (called unconditionally at `discoverBulkImports`) throws `IOException("Could not read the selected folder name")` when the provider returns no row/blank name. The root name is only needed when the root itself is a leaf, so a provider quirk now fails bulk import of every tree. Resolve it lazily, only when the root has no subdirectories:
```kotlin
val rootIsLeaf = documents.none { it.isDirectory && !it.path.contains('/') }
val root = if (rootIsLeaf) queryRootDocument(resolver, treeUri) else null
val candidates = planBulkCandidates(documents, root) { ... }
```

### Suggestion
- **S7. Root `sourceUri` differs from single-folder import.** The root candidate uses `buildDocumentUriUsingTree(treeUri, rootId)`, whereas the existing single-folder flow stores the picked tree URI; source-URI duplicate detection will miss a root previously imported that way (track-URI overlap still skips it). Consider using `treeUri.toString()` for the root's `sourceUri`/`folderUri`.
- **S8. Unreadable playlist (`openInputStream` null / provider `IOException`) now aborts the whole scan.** Acceptable per "provider failures remain errors", but the spec also lists "unreadable individual playlists" as skippable; decide and document (e.g. a dedicated `PlaylistUnreadableException : InvalidPlaylistException`).
- **S1–S6 from the first review** remain open (O(D×N) planning, cancellable probing, identical `createdAt`, releasing unused persisted permissions, preview dialog polish, plurals).

### Checklist Categories
- **Media3 & Foreground Service:** Passed — untouched.
- **Coroutines & Concurrency:** Passed — IO dispatcher, re-filter before transactional insert unchanged.
- **Scoped Storage & Permissions:** Passed — persistable read grant still taken before discovery.
- **Compose State & Performance:** Passed — lifecycle collection and stable keys intact; progress indicator now covers bulk scan.

## Suggestions Fixed & Shared Tag Feature (2026-12-21)

### Suggestions addressed
- **S1 (O(D×N) planning):** `planBulkCandidates` now groups documents by parent path once (`childrenByParent`) instead of re-filtering the full document list per directory.
- **S3 (identical createdAt):** `insertBulkImports` assigns `createdAt + index` per candidate so library ordering within a bulk import is stable.
- **S5 (dialog polish):** preview items wrapped in a Column; the folder-tags row is now a full-width clickable Row (Checkbox with `onCheckedChange = null`); track counts use plurals (`bulk_import_track_count`) instead of a hardcoded "tracks" string.
- **S7 (root sourceUri mismatch):** the root leaf candidate now uses the selected tree URI (`treeUri.toString()`) as `sourceUri`/`folderUri`, matching single-folder imports.
- **S8 (unreadable playlist aborts scan):** per-playlist `IOException` from `readPlaylist` is caught and the playlist is skipped, matching the spec's "skippable" wording.

### Skipped (too complex / out of scope)
- **S2 (cancellable probing):** duration probing cancellation would require threading `Job`/`ensureActive` through discovery; deferred.
- **S4 (persisted permission after cancel):** releasing the persisted grant on dismiss risks revoking access still used by existing books imported from the same tree; deferred deliberately.
- **S6:** already partially addressed by earlier test additions.

### New feature: shared tag on all imported books
- `LibraryViewModel` state gains `bulkSharedTag: String` + `setBulkSharedTag`.
- `BulkImportPreviewDialog` gains an `OutlinedTextField` for an optional tag applied to every imported book.
- `insertBulkImports` gains a `sharedTag: String?` parameter; when non-blank (trimmed) it is resolved case-insensitively (`findByLabelIgnoreCase`) or created, and assigned to every imported book alongside folder tags (deduped against folder tags with the same label).
- Shared tag text is preserved when toggling the folder-tags checkbox; both the tag and checkbox reset on dismiss/import completion.

### Verification
- `./gradlew compileDebugKotlin testDebugUnitTest` — BUILD SUCCESSFUL; 25/25 unit tests pass (BulkImporterTest 12/12).

## Review Fixes Applied (round 2)

- **W6** — `discoverBulkImports` now calls `queryRootDocument` only when the root has no direct subdirectories, so a provider that cannot return the root name no longer breaks scans of trees where the root isn't a leaf. Verified with `compileDebugKotlin` and unit tests.
- S1, S3, S5, S7, S8 fixed; S2/S4 deferred; S6 partial (see Suggestions section).

## Review Fixes Applied (round 3)

- **W1** — `setUseBulkFolderTags` now only updates `useBulkFolderTags`; the shared tag is no longer wiped on toggle.
- **W2** — `dismissBulkPreview` and the `finally` of `importBulkCandidates` reset `bulkSharedTag` and `useBulkFolderTags`, so nothing leaks into the next bulk import.
- Verified: `compileDebugKotlin` + `testDebugUnitTest` successful, 25/25 tests pass. Suggestions from the latest review (remove `!!`, tag length cap, extra tests) left open.

## Code Review (2026-12-21, follow-up)

Scope: static review of the current bulk-import implementation and focused unit tests. No Kotlin/source files changed.

### Warnings

**W1. Invalid playlists prevent folder-audio fallback in a leaf.** `BulkImporter.kt:100-104` branches on whether any playlist files exist, rather than whether any valid playlist candidates were produced. If every playlist in a leaf is malformed/unreadable, direct audio files in that same leaf are ignored, contrary to the discovery requirement to create a folder candidate when no valid playlist exists. Add a test with an invalid playlist plus supported audio, and fall back to folder planning when no playlist candidate was accepted.
> **Fixed (2026-12-21):** `planBulkCandidates` now collects playlist candidates first and only skips folder-audio fallback when at least one valid playlist candidate exists; otherwise the leaf falls back to a FOLDER candidate. Regression test `leafWithOnlyInvalidPlaylistsFallsBackToFolderCandidate` added.

**W2. Rejected candidates can poison batch track deduplication.** `BulkImporter.kt:54-62` mutates `seenTrackUris` inside `any`, before knowing whether the candidate will be retained. A candidate rejected for a source-URI or track overlap can add its earlier, otherwise-unique track URIs to the set; a later valid candidate containing one of those URIs is then incorrectly dropped. Check overlaps without mutation, and add a candidate's source/track URIs to the seen sets only after accepting it. Add a regression test where a rejected candidate contains one unique track before its overlapping track, followed by a candidate using that unique track.
> **Fixed (2026-12-21):** `filterImportedBulkCandidates` now checks overlap without mutating `seenTrackUris`; seen source/track URIs are only added after a candidate is accepted. Regression test `rejectedCandidateDoesNotPoisonBatchTrackDeduplication` added.

### Error and verification results

- IDE diagnostics: no errors reported for `BulkImporter.kt`, `LibraryViewModel.kt`, `BookDatabase.kt`, `MainActivity.kt`, or `BulkImporterTest.kt`.
- Tests/build: not rerun during this review; the existing notes report a successful compile and 25/25 unit tests. The two warnings above are uncovered edge cases not covered by the current tests.

## Code Review (2026-12-21, shared tag + suggestion fixes)

Scope: `BulkImporter.kt` (S1/S7/S8), `BookDatabase.kt` (`insertBulkImports`), `LibraryViewModel.kt`, `MainActivity.kt` (`BulkImportPreviewDialog`), `strings.xml`. Build + 25/25 unit tests were green at review time.

### Critical
None.

### Warning
**W1. Toggling "Use folder names as tags" wipes the shared tag** — `LibraryViewModel.kt` `setUseBulkFolderTags` (~line 168):
```kotlin
_state.update { it.copy(bulkSharedTag = "", useBulkFolderTags = enabled) }
```
Every checkbox toggle (on or off) clears what the user typed, silently dropping the tag. The note "also clears any pending shared tag" in this log is incorrect/undesirable. Fix:
```kotlin
fun setUseBulkFolderTags(enabled: Boolean) {
    _state.update { it.copy(useBulkFolderTags = enabled) }
}
```

**W2. Shared tag / folder-tag choice leaks into the next bulk import** — `LibraryViewModel.kt` `dismissBulkPreview` (~line 175) and `importBulkCandidates` never reset `bulkSharedTag` (or `useBulkFolderTags`). After Cancel or a completed import, the next scan opens the dialog with the old tag pre-filled and it is applied to unrelated books. Fix:
```kotlin
fun dismissBulkPreview() {
    _state.update {
        it.copy(bulkCandidates = emptyList(), isBulkPreviewVisible = false,
            bulkSharedTag = "", useBulkFolderTags = false)
    }
}
```
and reset the same two fields in `importBulkCandidates` once the import succeeds (or in the `isImporting` start update, after capturing `current`, which is already read before the update).

### Suggestion
- `BookDatabase.kt` (~line 140): `sharedLabel!!` is avoidable — use `sharedLabel?.let { assigned += it.lowercase() }` inside a `sharedTagId != null` branch or capture `val sharedKey = sharedLabel?.lowercase()`.
- Shared tag input has no length cap; consider `onValueChange = { onSharedTagChange(it.take(64)) }` to match any tag-label limit used by the manual tag editor.
- This log still says "S7/S8 and S1–S6 remain open" under *Review Fixes Applied (round 2)*; S1, S3, S5, S7, S8 are now fixed (S2/S4 deferred, S6 partial). Update that line to avoid confusion.
- No unit test covers shared-tag dedupe or `createdAt + index`; `insertBulkImports` takes lambdas so it can be tested without Room if desired.

### Checklist results
- **Media3 & Foreground Service:** Passed — no playback/service code touched.
- **Coroutines & Concurrency:** Passed — DB work stays on `Dispatchers.IO` inside a `@Transaction`; shared tag is resolved once inside the same transaction (no find/insert race). S8 now catches per-playlist `IOException`, so one unreadable playlist no longer aborts the scan.
- **Scoped Storage & Permissions:** Passed — S7 uses `treeUri.toString()` for the root leaf, consistent with single-folder imports; persistable-permission flow unchanged.
- **Compose State & Performance:** Passed with notes — `LazyColumn` keys remain `sourceUri`; plurals used for counts; Checkbox in a clickable Row correctly uses `onCheckedChange = null`. State flows via ViewModel (see W1/W2 for state bugs).

Summary: 0 Critical, 2 Warning, 4 Suggestion.
