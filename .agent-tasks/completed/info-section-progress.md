# Task: Adding a Book Information Section

## Goal

Add a Book Information section immediately below Tags and above Danger zone on the Book Details screen. Show the added, first-started, and first-completed dates, saved progress, total duration, and track count; preserve historical dates across Reset progress and display unavailable historical dates honestly as Unknown.

## Target Files

- `app/src/main/java/io/github/prairietree/bookmediaplayer/library/BookDatabase.kt` — extend `Book`, `BookDao.savePlayback`, `BookDao.resetProgress`, database version and migration chain; add a reactive track-count query.
- `app/src/main/java/io/github/prairietree/bookmediaplayer/playback/PlaybackService.kt` — capture first playback-start and first completion timestamps and persist them through the existing serialized writer.
- `app/src/main/java/io/github/prairietree/bookmediaplayer/library/LibraryViewModel.kt` — expose `BookDao.observeTrackCount(bookId)` to the screen.
- `app/src/main/java/io/github/prairietree/bookmediaplayer/MainActivity.kt` — collect track count and render the new section below `BookTagsSection`; move the saved-progress row into it.
- `app/src/main/res/values/strings.xml` — add localized labels and Unknown/Not started strings.
- `app/src/androidTest/java/io/github/prairietree/bookmediaplayer/library/BookDatabaseTest.kt` — cover the 7→8 migration and preservation of unknown legacy history.
- `app/src/androidTest/java/io/github/prairietree/bookmediaplayer/playback/PlaybackServiceTest.kt` — cover first-start/completion recording and date preservation across reset.
- `app/src/androidTest/java/io/github/prairietree/bookmediaplayer/BookDetailsTest.kt` — cover section ordering/content, moved saved progress, dates, duration, and track count.

## Step-by-Step Implementation

1. **Add persistent date fields and distinguish legacy rows.**
   - In `Book`, add `val startedAt: Long? = null`, `val completedAt: Long? = null`, and `@ColumnInfo(defaultValue = "0") val dateHistoryKnown: Boolean = true`.
   - Bump `@Database(..., version = 7)` to version `8`. Add `MIGRATION_7_8: Migration(7, 8)` that adds nullable `startedAt` and `completedAt` columns and `dateHistoryKnown INTEGER NOT NULL DEFAULT 0`; register it after `MIGRATION_6_7` in `BookDatabase.getInstance`.
   - Do not backfill the new date columns from `lastPlayedAt` or `isFinished`. Existing rows must migrate with `dateHistoryKnown = false`; new `Book` instances use the Kotlin default `true`.
   - Add `BookDao.observeTrackCount(bookId: Long): Flow<Int>` with a query that returns `1` for `sourceType = 'FILE'`, otherwise the count of `book_tracks` rows for that book. Do not infer folder/playlist track count from duration.

2. **Persist first-start and first-completion dates in the existing write pipeline.**
   - Extend `SaveRequest` with nullable `startedAt` and `completedAt` values. Keep all writes serialized through the current `saves: Channel<WriteRequest>` and writer coroutine.
   - Extend `BookDao.savePlayback(...)` with nullable `startedAt` and `completedAt` parameters. In its `UPDATE`, set each column with `COALESCE(existingColumn, :newTimestamp)` so subsequent saves never replace the first recorded timestamp.
   - In `PlaybackService`, keep the loaded book's `startedAt`, `completedAt`, and `dateHistoryKnown` in service state. Initialize these in `openBook` from the loaded `Book`.
   - On the first `onIsPlayingChanged(true)` for a date-history-known book whose `startedAt` is null, set it to `System.currentTimeMillis()` and include it in the queued save. On the first `Player.STATE_ENDED` after playback for a date-history-known book whose `completedAt` is null, set it to the current time and include it in the queued save. Subsequent play/pause/periodic saves must not replace either value.
   - For legacy books (`dateHistoryKnown == false`), never create or infer either historical date; keep both UI dates Unknown. Reset progress must continue clearing listening position/current completion only and must not clear `startedAt`, `completedAt`, or `dateHistoryKnown`.
   - Ensure reopening a book restores its stored event-date values; maintain existing writer ordering and error handling.

3. **Expose the track-count flow.**
   - Add `fun observeTrackCount(bookId: Long): Flow<Int> = dao.observeTrackCount(bookId)` to `LibraryViewModel`.
   - In `LibraryScreen`, when `detailsBookId` is non-null, remember the selected book's flow by ID and collect it with `collectAsStateWithLifecycle(initialValue = 1)`. Pass the resulting count to `BookDetailsScreen` as `trackCount: Int`.

4. **Build the information section and move saved progress.**
   - Add a stateless `BookInformationSection(book: Book, trackCount: Int)` composable in `MainActivity.kt`.
   - Place it directly after `BookTagsSection(...)` and immediately before `DangerZoneSection(...)`.
   - Remove the existing standalone `saved_progress` `Text` from above `BookTagsSection`; render that same value inside the new section using `formatTime(book.elapsedBeforeCurrentTrackMs + book.positionMs)` and `book.durationMs?.let(::formatTime) ?: stringResource(R.string.unknown_duration)`.
   - Show these rows: **Added** from `book.createdAt`; **Started** using the localized date when `startedAt != null`, `Not started` for new tracked rows with no start yet, and `Unknown` for `dateHistoryKnown == false`; **Completed** with a localized date when `completedAt != null`, omit the row for known history with no completion, and show `Unknown` for legacy rows; **Saved progress**; **Total duration** (use the existing unknown-duration label when `durationMs` is null or non-positive); and **Tracks** from `trackCount`.
   - Format dates with locale-aware `DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(timestamp))`; do not hard-code date patterns or time zones. Keep labels and value composition accessible and consistent with existing Material 3 layout.

5. **Add focused tests and update every migration chain.**
   - Update any `BookDatabaseTest` migration builder that currently ends at `MIGRATION_6_7` to include `MIGRATION_7_8`. Assert migrated legacy records keep their `createdAt`, get null `startedAt`/`completedAt`, and `dateHistoryKnown == false`.
   - In `PlaybackServiceTest`, verify a newly tracked book records the first actual playing timestamp and first end timestamp; pausing/resuming or completing again does not overwrite the original values; resetting progress leaves both date values unchanged.
   - In `BookDetailsTest`, assert the information section is below Tags and above Danger zone, the saved-progress row appears there (not in its former standalone location), new unstarted/uncompleted values render correctly, legacy dates render Unknown, duration/track count are visible, and both a single-file book and a multitrack book report the correct count.

## Guardrails & Edge Cases

- Never interpret `lastPlayedAt` as the first-started date or `isFinished` as proof of a historical completion; both are mutable current playback state.
- Preserve `startedAt` and `completedAt` through reset, pause/resume, seeking, track changes, and later completions. Store the first event only using `COALESCE`.
- Legacy rows remain explicitly history-unknown; do not silently make them appear historically precise after future playback.
- Persist timestamps through the service's existing writer channel; do not add direct Room writes on the player callback or main thread.
- Use the Room `Flow` query for track count so the UI gets database updates without blocking Compose. A single audio-file book has one track even though it has no `book_tracks` rows.
- Keep date and duration rendering safe for null/unknown values; do not display a completed date for a known book that has never completed.
- Keep the info section below Tags and above Danger zone, and preserve the existing Danger zone interactions.

## Summary

Added a Book Information section below Tags and above Danger zone with locale-formatted added/started/completed dates, saved progress, duration, and track count. Added first-start/completion persistence without backfilling legacy history; Reset progress preserves the historical timestamps.

## Modified Files

- `app/src/main/java/io/github/prairietree/bookmediaplayer/library/BookDatabase.kt` — added event-date fields and legacy-history marker, schema version 8 migration, COALESCE playback persistence, and reactive track-count query.
- `app/src/main/java/io/github/prairietree/bookmediaplayer/playback/PlaybackService.kt` — records first start/completion events and carries them through the serialized save queue; clears date state only when the active book is removed.
- `app/src/main/java/io/github/prairietree/bookmediaplayer/library/LibraryViewModel.kt` — exposes the track-count Flow.
- `app/src/main/java/io/github/prairietree/bookmediaplayer/MainActivity.kt` — collects track count, moves saved progress into the new information section, and renders date/duration/count rows.
- `app/src/main/res/values/strings.xml` — added localized information labels and track-count plural.
- `app/src/androidTest/java/io/github/prairietree/bookmediaplayer/library/BookDatabaseTest.kt` — covers track counts and migration of legacy dates; corrected the v6 migration fixture to match its schema.
- `app/src/androidTest/java/io/github/prairietree/bookmediaplayer/playback/PlaybackServiceTest.kt` — verifies first-start/completion timestamps remain stable across resume, repeat completion, and reset.
- `app/src/androidTest/java/io/github/prairietree/bookmediaplayer/BookDetailsTest.kt` — verifies info rows, single/multitrack counts, legacy Unknown values, and section order.

## Implementation Notes & Edge Cases

- Migration 7→8 leaves `startedAt` and `completedAt` null and defaults `dateHistoryKnown` to false; newly inserted `Book` entities default it to true. Legacy rows remain Unknown rather than deriving first-event dates from mutable `lastPlayedAt`/`isFinished`.
- First-start and first-completion timestamps are included in the existing `SaveRequest` writer path and written with SQL `COALESCE`, so later saves/re-completions do not overwrite the first recorded value.
- `resetProgress` does not update the event-date fields. The service keeps those values in memory while resetting playback state.
- Track count is observed with a Room `Flow`; single-file books return one even without `book_tracks` rows. Unknown/non-positive duration uses the existing unknown-duration display.
- Verification: `./gradlew compileDebugKotlin compileDebugAndroidTestKotlin` passes. The focused v6→v8 migration test and `firstPlaybackDatesAreStableAcrossReplayAndReset` pass on the connected emulator.

## Known Issues

- The Compose/UI instrumentation tests could not execute on `Medium_Phone_API_37.0`: Espresso initialization fails with `NoSuchMethodException: android.hardware.input.InputManager.getInstance` (also observed in pre-existing tests). The full connected suite also reports the pre-existing `observeBookTagLabelsReturnsPairsAndReflectsAssignmentChanges` assertion comparing an empty list to a `Flow`; focused migration and playback tests pass.

## Code Review

## Code Review (2026-12-23)

### Critical

None.

### Warning

None.

### Suggestion

None.

### Checklist

- **Media3 & foreground service:** Passed. Start/completion timestamps are captured from player state callbacks and persisted through the existing writer queue. Reset preserves date history; removal clears only the service's in-memory state for the removed book.
- **Coroutine & concurrency:** Passed. Room writes remain on the existing IO writer; track count is exposed as a Room `Flow` and collected with `collectAsStateWithLifecycle()`.
- **Scoped storage & permissions:** Passed. No URI or permission behavior changed.
- **Compose state & performance:** Passed. The selected book's track-count flow is remembered by book ID; the information section is stateless and placed between Tags and Danger zone.
- **Migration & data integrity:** Passed. Migration 7→8 leaves historical dates null and marks legacy rows unknown; first-event timestamps use `COALESCE` and reset does not clear them.
- **Verification:** The progress log reports successful main/Android-test compilation and passing focused migration and playback-date tests. Compose instrumentation remains unverified on API 37 due to the documented Espresso `InputManager.getInstance` failure; the unrelated pre-existing database assertion failure is also documented.
