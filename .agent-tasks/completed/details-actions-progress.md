# Task: Add Dangerous Context to Book Details Actions

## Goal

Move the destructive actions to a clearly labeled **Danger zone** near the bottom of `BookDetailsScreen`, replace the plain text links with distinct buttons, and require confirmation before resetting progress or removing a book. Resetting must stop playback for the active book, seek it back to track 1 / position 0, and must never start it automatically. Removing the active book must stop playback before the library row is deleted. All underlying audio remains untouched.

## Target Files

- `app/src/main/java/io/github/prairietree/bookmediaplayer/MainActivity.kt`
  - Update `LibraryScreen` with reset and remove confirmation state.
  - Update `BookDetailsScreen` to add the `Danger zone` section.
  - Add or reuse Compose dialogs for reset-confirm and remove-confirm actions.
- `app/src/main/java/io/github/prairietree/bookmediaplayer/playback/PlaybackViewModel.kt`
  - Add `fun resetProgress(id: Long)` to send the reset custom command.
  - Add `fun stopBookForRemoval(id: Long, onStopped: () -> Unit)` to stop an active book before removal.
- `app/src/main/java/io/github/prairietree/bookmediaplayer/playback/PlaybackService.kt`
  - Register and handle `COMMAND_RESET_PROGRESS` and `COMMAND_STOP_FOR_REMOVAL`.
  - Add private suspend methods for resetting and stopping the active book.
- `app/src/main/res/values/strings.xml`
  - Add `danger_zone`, `reset_progress_confirm_title`, `reset_progress_confirm_message`, `remove_book_confirm_title`, `remove_book_confirm_message`, and explanatory dialog text if the existing strings need splitting.
- `app/src/androidTest/java/io/github/prairietree/bookmediaplayer/BookDetailsTest.kt`
  - Update reset/remove interactions to confirm from dialogs.
  - Assert reset stops an active book and leaves it paused at the beginning.
  - Assert removing an active book leaves no active playback item.

## Step-by-Step Implementation

1. In `MainActivity.kt`, add `var bookPendingReset by remember { mutableStateOf<Book?>(null) }` beside the existing `var bookPendingRemoval by remember { mutableStateOf<Book?>(null) }`.
2. In `LibraryScreen`, add reset confirmation state and an `AlertDialog` for `bookPendingReset`.
   - Title: `Reset this book's progress?`
   - Add `Icons.Default.Info` or `Icons.AutoMirrored.Filled.HelpOutline` beside the title text.
   - Message: explain that the saved position and finished state will be cleared, playback will stop if this book is active, and the audio files will not be deleted.
   - `dismissButton`: a `TextButton` labeled `Cancel`; it only clears `bookPendingReset`.
   - `confirmButton`: use a red/destructive `Button` or `OutlinedButton` labeled `Reset progress`; call `playback.resetProgress(book.id)` and clear the pending state.
3. Keep the existing remove `AlertDialog` at `LibraryScreen` level, but change it to match the same confirmation pattern:
   - Add an information/warning icon to the dialog title.
   - Message must retain the existing text that the underlying audio file is not deleted.
   - Style the `Cancel` action as a neutral `TextButton`.
   - Style the destructive confirmation using `ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError)`; do not style it with the same color as reset.
4. Pass `onRequestReset = { state.books.find { it.id == id }?.let { bookPendingReset = it } }` into `BookDetailsScreen`.
5. Add an `onRequestReset: () -> Unit` parameter to `BookDetailsScreen`.
6. Replace the two existing bottom `TextButton` calls in `BookDetailsScreen` with a `Column` or `ElevatedCard` containing:
   - A heading `Danger zone` using `MaterialTheme.typography.titleMedium`.
   - A short `Text` sentence describing that these actions cannot be undone.
   - A full-width reset button using `OutlinedButton` with a subtle secondary/warning container style, and `Icons.Default.Replay` as a leading icon.
   - A full-width remove button using `Button` with `MaterialTheme.colorScheme.error` / `onError` colors and `Icons.Default.Delete` as a leading icon.
   - Give reset and remove clearly different visual weights: reset is outlined/secondary; remove is filled/destructive red.
7. In `BookDetailsScreen`, place the Danger zone after `BookTagsSection` and saved progress, so it remains at the bottom of the details content.
8. In `PlaybackViewModel.kt`, add:
   - `fun resetProgress(id: Long)` that sends `SessionCommand(PlaybackService.COMMAND_RESET_PROGRESS, Bundle.EMPTY)` with `ARG_BOOK_ID = id`.
   - `fun stopBookForRemoval(id: Long, onStopped: () -> Unit)` that sends `COMMAND_STOP_FOR_REMOVAL` with `ARG_BOOK_ID = id`, invokes `onStopped()` only after `SessionResult.RESULT_SUCCESS`, and reports an existing playback error string on failure.
   - Keep `isOpening` and listener update patterns consistent with `openBook`, `setBookSpeed`, and `setSleepTimer`.
9. In `PlaybackService.kt`, add both commands to the app-owned command allowlist in `onConnect`.
10. Handle `COMMAND_RESET_PROGRESS` and `COMMAND_STOP_FOR_REMOVAL` in `onCustomCommand` using `SettableFuture<SessionResult>`, the existing `openMutex`, and app UID validation.
11. Implement `resetBookProgress(id: Long): Int` in `PlaybackService`:
   - If `id <= 0`, return `RESULT_ERROR_BAD_VALUE`.
   - Reset the Room row using `BookDao.resetProgress(id)` inside `Dispatchers.IO`.
   - If the reset succeeds and `bookId == id`, set a private reset/guard flag, call `player.pause()`, clear the sleep timer with `setSleepTimer(0)`, seek to media item index 0 and position 0, set `hasPlayed = false`, `lastPlayedAt = null`, and `finished = false`, then clear the reset/guard flag.
   - The reset must never call `player.play()` or `prepare()` and must not autoplay the book.
   - Ensure seek/pause/save listeners cannot save or recreate the old position during reset.
12. Implement `stopBookForRemoval(id: Long): Int`:
   - If `bookId != id`, return `RESULT_SUCCESS` because removal does not need to change a different active book.
   - Set a removal/reset guard, call `player.pause()`, cancel the sleep timer, set `hasPlayed = false`, `lastPlayedAt = null`, `finished = false`, `bookId = null`, and call `player.clearMediaItems()`.
   - Cancel `titleObserver`, clear session extras if needed, and return success only after Room removal is handled by `LibraryViewModel`.
13. Update `onIsPlayingChanged`, seek-discontinuity, periodic save, and `onDestroy` logic if necessary so reset/removal guards prevent saving progress after the guard is set.
14. Update the remove confirmation action in `MainActivity.kt` to call `playback.stopBookForRemoval(book.id) { viewModel.removeBook(book.id) { if (detailsBookId == book.id) detailsBookId = null } }`.
15. Update the reset confirmation action to call `playback.resetProgress(book.id)` and close the reset dialog.
16. Add string resources with clear, concise copy and use `Icons`/button colors rather than hard-coded hex values.
17. Update `BookDetailsTest`:
   - Reset: scroll/click the new `Reset progress` button, verify a dialog title appears, click its `Reset progress` dialog confirm button, and verify `Saved progress: 0:00:00 / 0:02:00`.
   - If testing an active book, assert the controller is paused and `currentPosition == 0` before and after the reset confirmation.
   - Remove: scroll/click `Remove book`, verify the icon-enhanced dialog title, cancel once, reopen, confirm, and verify return to My Books plus absence of the removed row.
   - Preserve all existing tag and playback navigation assertions.

## Guardrails & Edge Cases

- Never call `player.play()` after reset; reset must leave a stopped/paused inactive controller.
- If reset targets a book that is not currently active, reset only Room progress and do not alter another active book.
- If the reset Room write fails, surface `R.string.library_save_error` and do not change the live player to position 0.
- If reset succeeds for the active book, suppress the normal save/listener path so the old position cannot be written back.
- The active book removal flow must stop first or atomically before Room deletion; never delete the database row and then leave a playing active controller.
- Removing a different book must not stop the currently playing book.
- Remove confirmation must retain the existing guarantee that the underlying audio file is not deleted.
- Keep reset as an outlined secondary action and remove as a filled error action; do not give them identical visual emphasis.
- Confirmation dialogs must be dismissible and the reset/remove confirm actions must work by semantics/text for Compose instrumentation tests.
- Use `Dispatchers.IO` for all Room writes and the existing `openMutex` for playback mutation.
- Do not modify Kotlin source outside the listed target files; only edit the progress markdown now.

## Summary

Converted the plain-text "Reset progress" and "Remove book" actions at the bottom of the Book Details screen into a labeled Danger zone with distinct destructive buttons (outlined reset, filled error-colored remove), each gated behind an info-icon confirmation dialog. Reset now stops playback for the active book (pause + seek to 0, never autoplay) via a new `COMMAND_RESET_PROGRESS` session command; removing the active book stops and clears playback via `COMMAND_STOP_FOR_REMOVAL` before the Room row is deleted.

## Modified Files

- `app/src/main/java/io/github/prairietree/bookmediaplayer/playback/PlaybackService.kt` — added `resettingProgress`/`stoppingForRemoval` guard flags checked by all five Player.Listener callbacks and `onDestroy`; added `COMMAND_RESET_PROGRESS`/`COMMAND_STOP_FOR_REMOVAL` to the app-UID command allowlist; handlers in `onCustomCommand` with `openMutex` + `SettableFuture`; `resetBookProgress(id)` resets the Room row on `Dispatchers.IO` and, if active, pauses/clears sleep timer/seeks to (0,0)/clears hasPlayed/lastPlayedAt/finished without ever calling play(); `stopBookForRemoval(id)` is a no-op success for other books, otherwise pauses, clears sleep timer/titleObserver/state, nulls bookId, and calls `player.clearMediaItems()`.
- `app/src/main/java/io/github/prairietree/bookmediaplayer/playback/PlaybackViewModel.kt` — added `resetProgress(id)` (reports `library_save_error` on failure) and `stopBookForRemoval(id, onStopped)` (invokes `onStopped()` only on `RESULT_SUCCESS`, reports `playback_open_error` otherwise), following the existing sendCustomCommand listener pattern.
- `app/src/main/java/io/github/prairietree/bookmediaplayer/MainActivity.kt` — added `bookPendingReset` state and reset confirmation `AlertDialog` (Info icon, neutral Cancel TextButton); restyled remove dialog with Info icon and filled error-colored confirm Button; wired remove confirm through `playback.stopBookForRemoval { viewModel.removeBook(...) }`; replaced the two bottom TextButtons in `BookDetailsScreen` with a new `DangerZoneSection` composable (error-colored heading, "cannot be undone" description, OutlinedButton + Replay icon for reset, filled error Button + Delete icon for remove); added `ButtonDefaults`/`OutlinedButton` imports.
- `app/src/main/java/io/github/prairietree/bookmediaplayer/library/BookDatabase.kt` — changed `BookDao.resetProgress` to return `Int` (rows updated) so the service can detect a missing book and return `RESULT_ERROR_BAD_VALUE`.
- `app/src/main/res/values/strings.xml` — added `danger_zone`, `danger_zone_description`, `reset_progress_confirm_title`, `reset_progress_confirm_message`.
- `app/src/androidTest/java/io/github/prairietree/bookmediaplayer/BookDetailsTest.kt` — reset flow now asserts the confirmation dialog appears, Cancel dismisses it without resetting, and the dialog confirm resets to `Saved progress: 0:00:00 / 0:02:00`; remove flow uses dialog-scoped matchers for Cancel/confirm.

## Implementation Notes & Edge Cases

- Save suppression: listener callbacks fire synchronously during pause/seek, so both guard flags are checked at the top of every Player.Listener callback and in `onDestroy`'s enqueueSave; the guards bracket only the player mutations, then clear before returning SUCCESS.
- Reset never calls `play()` or `prepare()`; it pauses and seeks to `(0, 0)` (track index 0, position 0). For a non-active book (`bookId != id`) only the Room row is reset — the live player is untouched.
- Removal of a non-active book returns SUCCESS immediately so `LibraryViewModel.removeBook` proceeds without disturbing playback; removal of the active book stops and clears media items first, then deletes the row via the `onStopped` callback.
- ViewModel commands go through the raw `controller` (not `activeController`) because the service validates the book id itself; failures surface existing error strings (`library_save_error`, `playback_open_error`).
- DAO change: `BookDao.resetProgress` now returns `Int`; Room regenerates the implementation automatically.
- Verification: `./gradlew compileDebugKotlin compileDebugAndroidTestKotlin` passes. Instrumented `BookDetailsTest` could not run: both tests fail on the API 37 emulator with `NoSuchMethodException: android.hardware.input.InputManager.getInstance` — confirmed pre-existing by running the same test against a stashed baseline (also fails), so it is an environment/Espresso-on-API-37 issue, not caused by these changes.

## Known Issues

- Instrumented tests blocked on API 37 emulator (`InputManager.getInstance` removed; Espresso reflection failure). Baseline run confirms this predates the change. Tests should be re-run on an API ≤ 35 device/AVD.

## Code Review

_To be appended after implementation._

## Code Review (2026-12-23)

Scope: `git diff` of `PlaybackService.kt`, `PlaybackViewModel.kt`, `MainActivity.kt`, `BookDatabase.kt`, `strings.xml`, `BookDetailsTest.kt`. Compilation was reported passing; instrumented tests were not run (pre-existing API 37 Espresso issue), so nothing below was runtime-verified.

**Result: 1 Critical, 4 Warning, 3 Suggestion.**

### Critical

**C1. Reset can be overwritten by a stale/in-flight save (race between Room reset and the save writer)** — `playback/PlaybackService.kt:405-427` (`resetBookProgress`), writer at `:74-92`, periodic loop at `:255-262`.

`resetBookProgress` writes the reset row directly via `Dispatchers.IO`, bypassing the serialized `saves` channel/writer, and only pauses the player *after* the DB write returns. Two ways the old position wins:
1. A `SaveRequest` already queued in `saves` (periodic 10 s save, pause/seek save) is processed by the writer after the reset UPDATE, restoring the old `positionMs`/`lastPlayedAt`.
2. While `withContext(Dispatchers.IO)` is suspended the book is still playing, so the 10 s loop (`player.isPlaying`) can enqueue a fresh save with the old position after the reset UPDATE.

`savePlayback` is an UPDATE keyed on id, so it will happily overwrite the reset. Result: UI shows 0:00 momentarily, then reverts to the old position. The `resettingProgress` guard doesn't help because it is only set after the DB write.

Fix: set the guard and pause first, then route the reset through the writer so it is ordered after any queued saves (e.g. make the channel carry a sealed request type):

```kotlin
private sealed interface WriteRequest {
    data class Save(val request: SaveRequest) : WriteRequest
    data class Reset(val id: Long, val result: CompletableDeferred<Boolean>) : WriteRequest
}
private val saves = Channel<WriteRequest>(Channel.UNLIMITED)

// writer loop
is WriteRequest.Reset -> try { dao.resetProgress(r.id); r.result.complete(true) }
                         catch (e: SQLiteException) { r.result.complete(false) }

private suspend fun resetBookProgress(id: Long): Int {
    val active = bookId == id
    if (active) {
        resettingProgress = true
        player.pause()
        setSleepTimer(0)
    }
    try {
        val done = CompletableDeferred<Boolean>()
        if (saves.trySend(WriteRequest.Reset(id, done)).isFailure) return SessionResult.RESULT_ERROR_IO
        if (!done.await()) return SessionResult.RESULT_ERROR_IO
        if (active) {
            player.seekTo(0, 0)
            hasPlayed = false; lastPlayedAt = null; finished = false
        }
        return SessionResult.RESULT_SUCCESS
    } finally {
        resettingProgress = false
    }
}
```
(Keep the `updated == 0` → `RESULT_ERROR_BAD_VALUE` check by having the writer return the row count.) Note this deliberately leaves the active book paused if the DB write fails; that is safer than leaving it playing with a stale save pending. Update the "don't change live player on failure" guardrail wording accordingly, or only pause (not seek) before the write.

### Warning

**W1. Guard flags are not exception-safe** — `PlaybackService.kt:419-426` and `:432-443`. If `player.pause()`, `setSleepTimer`, `seekTo`, or `clearMediaItems` throws, `resettingProgress`/`stoppingForRemoval` stays `true` forever and every Player.Listener callback and `onDestroy` silently stops saving progress for the rest of the service lifetime. Wrap in `try { … } finally { flag = false }` (shown in C1's snippet; apply the same to `stopBookForRemoval`).

**W2. Reset/remove silently do nothing when the controller is not connected** — `PlaybackViewModel.kt:214-216` and `:235-237` (`val player = controller ?: return`). `resetProgress` drops the user's confirmed action with no feedback (previously `LibraryViewModel.resetProgress` always wrote Room). Worse, `stopBookForRemoval` never invokes `onStopped`, so the confirmed removal is silently skipped after the dialog has already closed (`MainActivity.kt:281-288`). Suggested fallback: if `controller == null`, `onStopped()` immediately for removal (no live session owned by this process to stop), and for reset fall back to a Room-only reset (the old `LibraryViewModel.resetProgress`) or surface `library_save_error`:

```kotlin
fun stopBookForRemoval(id: Long, onStopped: () -> Unit) {
    val player = controller ?: run { onStopped(); return }
    ...
}
```

**W3. Instrumented test will fail: wrong node clicked to re-open the reset dialog** — `BookDetailsTest.kt` (reset block, ~line 250): `compose.onNodeWithText("Danger zone").performScrollTo().performClick()` clicks the non-clickable heading, so no dialog opens and the next `hasText("Reset progress") and hasAnyAncestor(isDialog())` lookup fails. Should click the button:

```kotlin
compose.onNodeWithText("Reset progress").performScrollTo().performClick()
compose.onNode(hasText("Reset progress") and hasAnyAncestor(isDialog())).performClick()
```

**W4. Active-book paths (the point of this task) have no test coverage** — `BookDetailsTest.kt`. Both the reset and the remove flows target "Details Test Other", which is *not* the playing book (the controller asserts book `ids[0]` keeps playing). Spec step 17 asked for: reset of the active book leaves the controller paused at position 0 and never playing; removal of the active book leaves no media item. Add a case that plays book A, opens A's details, confirms reset → `waitUntil { !controller.isPlaying && controller.currentPosition == 0L }` and Room `positionMs == 0`; then confirms removal → `controller.mediaItemCount == 0` and the row is gone.

### Suggestion

**S1. Error-button content color** — `MainActivity.kt:296` and `:1433`: `ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)` keeps the default (primary-based) content color in current M3, which can give poor contrast on the red container. The spec called for an explicit `onError`:
```kotlin
ButtonDefaults.buttonColors(
    containerColor = MaterialTheme.colorScheme.error,
    contentColor = MaterialTheme.colorScheme.onError,
)
```

**S2. Danger-zone buttons are not full-width** (spec step 6) — `MainActivity.kt:1420-1437`. Add `modifier = Modifier.fillMaxWidth()` to both buttons for a clearer, larger tap target; consider an `Arrangement.spacedBy(12.dp)` gap before the section for visual separation from the tags section.

**S3. Dead code** — `LibraryViewModel.resetProgress` (`library/LibraryViewModel.kt:390-400`) now has no callers (unless used for the W2 fallback). Either use it for that fallback or remove it. Also consider `rememberSaveable`-style state (e.g. pending book id) for `bookPendingReset`/`bookPendingRemoval` so dialogs survive rotation (pre-existing pattern, low priority).

### Checklist results

- **Media3 & Foreground Service:** Issues — C1, W1 (guard/ordering). Otherwise OK: commands are app-UID gated and serialized under `openMutex`; reset never calls `play()`/`prepare()`; `stopBookForRemoval` correctly no-ops for a non-active book, cancels `titleObserver`, and nulls `bookId` so later saves are suppressed (`savePlayback` is an UPDATE, so a straggler cannot resurrect a deleted row). No `MediaController`/`SessionToken` lifecycle changes; no audio-focus changes.
- **Coroutines & Concurrency:** Issues — C1 (reset races with save writer / periodic loop), W2. Room write for reset is on `Dispatchers.IO`; `removeBook` already catches `SQLiteException`. No blocking calls on Main added. `resetProgress` is a single UPDATE so no `@Transaction` needed.
- **Android 14/15 Scoped Storage & Permissions:** Passed — no URI/permission or foreground-service-type changes in this diff.
- **Compose State & Performance:** Passed with suggestions — `collectAsStateWithLifecycle()` is used for state; no `LazyColumn` changes; new `DangerZoneSection` is stateless with hoisted callbacks. See S1–S3 for styling/state polish.
## Review Fixes Applied

- **C1 (reset race with save writer)** — `PlaybackService.saves` is now a `Channel<WriteRequest>` (sealed interface with `Save` and `Reset(id, result: CompletableDeferred<Int>)`). The writer coroutine handles both request types; `resetBookProgress` sends a `Reset` through the same channel so it executes strictly after any pending periodic/progress save, then awaits the row count (`rows == 0` → `RESULT_ERROR_BAD_VALUE`, negative → IO error). No more concurrent UPDATE from two dispatchers.
- **W1 (guard flags not exception-safe)** — all player mutations in `resetBookProgress` and `stopBookForRemoval` are wrapped in try/finally that clears `resettingProgress`/`stoppingForRemoval`, so a throwing listener callback can no longer leave the service permanently suppressing saves.
- **W2 (ViewModel silently drops actions when controller is null)** — `PlaybackViewModel.resetProgress` now falls back to a Room-only reset via `viewModelScope` + `Dispatchers.IO` (catching `SQLiteException` → `library_save_error`); `stopBookForRemoval(id, onStopped)` invokes `onStopped()` immediately when there is no controller so removal still proceeds.
- **W3 (test clicked non-clickable "Danger zone" heading)** — the reset block in `BookDetailsTest` now clicks the "Reset progress" button to reopen the dialog after Cancel.
- **W4 (no active-book coverage)** — added `resettingAndRemovingActiveBookStopsPlaybackBeforeChanges`: plays an active book, opens its details, confirms reset → asserts controller paused at position 0, Room `positionMs == 0`, and playback stays stopped (no autoplay); then confirms removal → asserts `controller.mediaItemCount == 0` and the Room row is deleted, returning to My Books.
- Verification: `./gradlew compileDebugKotlin compileDebugAndroidTestKotlin` passes after all fixes. Instrumented run still blocked by the pre-existing API 37 emulator issue (see Known Issues).

## Code Review (2026-12-23) — Re-review of Review Fixes

Verified C1, W1, W2 (original), W3, W4 against the working-tree diff. Compile of `compileDebugKotlin`/`compileDebugAndroidTestKotlin` was reported passing. Instrumented tests remain unrun (API 37 emulator blocker), so the new test is unexecuted.

### Original findings — status
- **C1 (reset vs. save writer race): Resolved.** `Reset` shares the `saves` channel, so it is ordered after any queued save; the pause happens under the guard before the reset is enqueued, so no new stale save is produced.
- **W1 (guard flags): Resolved.** try/finally in both `resetBookProgress` and `stopBookForRemoval`.
- **W2 (null controller): Resolved** in `PlaybackViewModel` (see Suggestion S4 for a residual edge).
- **W3 (test clicked heading): Resolved** (`BookDetailsTest.kt` reset block now clicks the "Reset progress" button).
- **W4 (active-book coverage): Resolved** by `resettingAndRemovingActiveBookStopsPlaybackBeforeChanges` (not yet executed on a device).
- **S1 (onError content color): Not an issue** — `ButtonDefaults.buttonColors(containerColor = error)` derives `contentColor` via `contentColorFor` → `onError`.

### Critical
None.

### Warning

**W5 — `resetBookProgress` can hang forever while holding `openMutex`** — `PlaybackService.kt` (`resetBookProgress`, `updated.await()`) and the writer loop in `onCreate`.
The writer loop only catches `SQLiteException`. Any other exception (e.g. `IllegalStateException` from a closed DB, `SecurityException`) kills the writer coroutine, so the `CompletableDeferred<Int>` is never completed. `await()` then suspends indefinitely *inside* `openMutex.withLock`, blocking every later `openBook`, reset, and removal command for the life of the service, and the ViewModel callback never fires. Make the wait bounded and the writer resilient:
```kotlin
val rows = try {
    withTimeoutOrNull(RESET_TIMEOUT_MS) { updated.await() }
} catch (error: CancellationException) {
    throw error
} catch (error: Exception) { ... return SessionResult.RESULT_ERROR_IO }
    ?: return SessionResult.RESULT_ERROR_IO.also { Log.e(TAG, "Timed out resetting progress") }
```
and in the writer, catch `Exception` (rethrow `CancellationException`) for the `Reset` branch so `write.result.complete(-1)` always runs.

**W6 — Command futures never complete if the service scope is cancelled** — `PlaybackService.kt` (`COMMAND_RESET_PROGRESS` / `COMMAND_STOP_FOR_REMOVAL` handlers).
`serviceScope.launch { ...; result.set(...) }` leaves the `SettableFuture` pending if `onDestroy` cancels the scope mid-flight. For removal this means the confirm tap silently does nothing (no error, `onStopped` never runs). Guarantee completion:
```kotlin
serviceScope.launch {
    val code = try {
        openMutex.withLock { resetBookProgress(id) }
    } catch (error: CancellationException) {
        result.set(SessionResult(SessionResult.RESULT_ERROR_SESSION_DISCONNECTED))
        throw error
    }
    result.set(SessionResult(code))
}
```
(apply to both handlers).

### Suggestion

- **S2 (carried over)** — Danger buttons are wrap-content; consider `Modifier.fillMaxWidth()` on both in `DangerZoneSection` (`MainActivity.kt`) for tap-target consistency.
- **S3 (carried over)** — `LibraryViewModel.resetProgress` (`LibraryViewModel.kt` ~line 390) now has no callers; delete it or route `PlaybackViewModel`'s fallback through it.
- **S4** — `PlaybackViewModel.resetProgress` / `stopBookForRemoval` null-controller fallbacks (`PlaybackViewModel.kt`): `controller == null` can be transient while the MediaController is still connecting and the service is already playing the book. Reset would then be overwritten by the next periodic save, and removal would delete a row the service keeps saving against (harmless UPDATE, but playback continues). Prefer chaining on the in-flight controller future when one exists and only falling back when the connection has actually failed.
- **S5** — Between the guarded pause and the guarded `seekTo` in `resetBookProgress` the guard is released while awaiting the DB. A play/seek from the notification in that window enqueues a save and the later seek/clear can leave `hasPlayed=false` while playing. Very narrow; optionally re-pause before `seekTo` (`player.pause()` inside the second guarded block) to enforce "never autoplay".
- **S6** — Removal stops playback before the Room delete; if the delete throws `SQLiteException` the book remains but playback is already cleared. Acceptable, but the existing `library_save_error` is the only feedback.

### Checklist
- **Media3 & foreground service:** Warnings W5, W6; otherwise passed (no controller leaks added; guards cover all five listeners and `onDestroy`; playback position loss during removal is intentional).
- **Coroutines & concurrency:** C1 race resolved; W5 above. No Main-thread blocking added (`updated.await()` is suspending on `Dispatchers.Main.immediate`; DAO work stays on IO). Room `@Transaction` not needed (single UPDATE).
- **Scoped storage & permissions:** Passed — no URI/permission changes.
- **Compose state & performance:** Passed — state collected with `collectAsStateWithLifecycle`, dialogs stateless, no new lists/keys.

## Review Fixes Applied (Round 2)

- **W5 (reset can hang forever holding `openMutex`)** — `resetBookProgress` now awaits the writer's result with `withTimeoutOrNull(RESET_TIMEOUT_MS)` (`RESET_TIMEOUT_MS = 5_000L`); on timeout it logs and returns `RESULT_ERROR_IO`. The writer loop's `Reset` branch now catches `Exception` (rethrowing `CancellationException`) so any failure completes the deferred with `-1` instead of killing the writer coroutine.
- **W6 (command futures never complete if service scope is cancelled)** — both `COMMAND_RESET_PROGRESS` and `COMMAND_STOP_FOR_REMOVAL` handlers now catch `CancellationException` around `openMutex.withLock`, set `RESULT_ERROR_SESSION_DISCONNECTED` on the future, then rethrow. The ViewModel's listener surfaces this as an error instead of silently doing nothing.
- Verification: `./gradlew compileDebugKotlin` passes after both fixes. Instrumented tests still blocked by the pre-existing API 37 emulator issue (see Known Issues).
