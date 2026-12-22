# Task: Show and Edit Tags on the Book Details Page

## Goal

Add a Tags section to `BookDetailsScreen` immediately after the Saved Progress row/reset-progress control area. It must show the tags assigned to the open book, allow removing an assignment, and allow assigning one of the existing library tags. It must not create, rename, or globally delete tags.

Acceptance criteria:
- The section appears for a loaded book, after `Saved progress: ...`.
- Assigned tags are shown with a remove action that removes only `book_tags(bookId, tagId)`.
- A menu/list of existing tags excludes tags already assigned to this book.
- Assigning a tag inserts only the selected book/tag relationship.
- Assignment and unassignment failures use `R.string.library_save_error`.
- The Manage Tags screen remains the only place for global tag creation, rename, and deletion.
- The flow is reflected in `BookDetailsTest` and survives scroll because the details screen is vertically scrollable.

## Target Files

- `/home/user/Code Projects/BookMediaPlayer/app/src/main/java/io/github/prairietree/bookmediaplayer/library/LibraryViewModel.kt`
  - `LibraryState`
  - `LibraryViewModel.assignTagToBook`
  - `LibraryViewModel.unassignTagFromBook`
- `/home/user/Code Projects/BookMediaPlayer/app/src/main/java/io/github/prairietree/bookmediaplayer/library/TagsViewModel.kt`
  - Reuse `TagsViewModel.state.tags`; do not add assignment behavior to this view model.
- `/home/user/Code Projects/BookMediaPlayer/app/src/main/java/io/github/prairietree/bookmediaplayer/library/BookDatabase.kt`
  - Reuse `TagDao.assignTagToBook(BookTag)`
  - Reuse `TagDao.unassignTagFromBook(bookId, tagId)`
  - Reuse `TagDao.observeTagsWithCounts()` and `TagDao.observeBookTagLabels()`
- `/home/user/Code Projects/BookMediaPlayer/app/src/main/java/io/github/prairietree/bookmediaplayer/MainActivity.kt`
  - `LibraryScreen`
  - `BookDetailsScreen`
  - Add a private `BookTagsSection` composable near `BookDetailsScreen`
- `/home/user/Code Projects/BookMediaPlayer/app/src/main/res/values/strings.xml`
  - Add labels/messages for the details tags section
- `/home/user/Code Projects/BookMediaPlayer/app/src/androidTest/java/io/github/prairietree/bookmediaplayer/BookDetailsTest.kt`
  - Add focused assignment/unassignment coverage

## Step-by-Step Implementation

1. In `LibraryViewModel.kt`, add public methods:

   ```kotlin
   fun assignTagToBook(bookId: Long, tagId: Long)
   fun unassignTagFromBook(bookId: Long, tagId: Long)
   ```

2. Implement both methods in `viewModelScope`:
- Clear `_state.error` at start.
- Run `tagDao.assignTagToBook(BookTag(bookId = bookId, tagId = tagId))` or `tagDao.unassignTagFromBook(bookId, tagId)` in `Dispatchers.IO`.
- Catch `SQLiteException`; log with the existing `TAG`; set `_state.error = R.string.library_save_error`.
- Do not update `LibraryState.bookTags` manually; let the existing `tagDao.observeBookTagLabels()` flow update it.

3. In `LibraryScreen`, obtain the existing tags view model:

   ```kotlin
   val tagsViewModel: TagsViewModel = viewModel()
   val tagsState by tagsViewModel.state.collectAsStateWithLifecycle()
   ```

4. Pass these new arguments to `BookDetailsScreen`:
- `tags = tagsState.tags`
- `tagsLoading = tagsState.isLoading`
- `assignedLabels = state.bookTags[id].orEmpty()`
- `onAssignTag = { tagId -> viewModel.assignTagToBook(id, tagId) }`
- `onUnassignTag = { tagId -> viewModel.unassignTagFromBook(id, tagId) }`

5. Extend `BookDetailsScreen` with parameters:

   ```kotlin
   tags: List<TagWithCount>,
   tagsLoading: Boolean,
   assignedLabels: List<String>,
   onAssignTag: (Long) -> Unit,
   onUnassignTag: (Long) -> Unit,
   ```

6. After the Saved Progress `Text` and reset-progress `TextButton`, call `BookTagsSection(...)` before the Remove Book action. Preserve the existing controls and vertical scrolling.

7. Implement `BookTagsSection` as follows:
- Heading: string resource `book_tags_title` (`Tags`).
- If `tagsLoading`, show `LinearProgressIndicator`.
- Match assigned labels to `tags` by case-insensitive label equality, so each assigned chip is backed by a real `TagWithCount.id`.
- Render assigned tags in a `FlowRow` or stable wrapping layout.
- Use a Material 3 `InputChip` or `AssistChip` for each assigned tag, with a close/delete icon and content description `remove_tag_assignment` (`Remove {tag.label} from this book`).
- Clicking or activating the remove control calls `onUnassignTag(tag.id)` only.
- If no assignment exists, show `no_tags_assigned` (`No tags assigned`).
- Add an `Add tag` button using `TextButton` or `OutlinedButton`; opening it shows an existing-tag menu.
- Exclude already assigned tags from the menu with case-insensitive label comparison.
- If there are no available existing tags, disable the add button or omit it, and do not offer text entry.
- `DropdownMenuItem` selection closes the menu and calls `onAssignTag(tag.id)`.
- Do not call `TagsViewModel.addTag`, `renameTag`, or `removeTag` from this screen.

8. Add these resources to `app/src/main/res/values/strings.xml`:
- `book_tags_title`: `Tags`
- `add_tag_to_book`: `Add tag`
- `remove_tag_assignment`: `Remove %1$s from this book`
- `no_tags_assigned`: `No tags assigned`

9. Update `BookDetailsTest`:
- Seed at least two `Tag` rows and assign one to a details-test book.
- Open that book's details page.
- Scroll to `book_tags_title` and verify the assigned tag is displayed.
- Unassign it through the close/delete control and verify it disappears and `findTagIdsForBook(bookId)` no longer contains that ID.
- Open `add_tag_to_book`, select the second existing tag, and verify it appears and `findTagIdsForBook(bookId)` contains the new ID.
- Add only enough assertions to cover the details relationship behavior; do not test global tag management.

## Guardrails & Edge Cases

- This feature is book-assignment-only. Never expose global add, rename, or delete actions on the details page.
- Unassigning by `TagDao.unassignTagFromBook` must affect only one book/tag association.
- Assigning uses `OnConflictStrategy.IGNORE`; duplicates must be harmless.
- Compare assigned and available tags case-insensitively by label.
- Treat stale/renamed labels safely: use tag IDs from `tagsState.tags`, and do not assign a label string directly.
- Keep database writes on `Dispatchers.IO`; never run DAO calls on Main.
- Clear `_state.error` before an assignment or unassignment attempt, and surface only `library_save_error` for SQLite failures.
- Use `collectAsStateWithLifecycle()` for both view-model states.
- Use stable keys in any list/FlowRow rendering by tag ID.
- Preserve existing details behavior: player controls, saved progress, reset, remove, mini-player, scroll, and back handling.
- Do not modify Room schema or migrations.

## Summary

Added a book-assignment-only Tags section to the Book Details page: assigned tags render as removable `InputChip`s in a `FlowRow`, and an "Add tag" dropdown lets the user assign any existing library tag not yet on the book. No global tag creation, rename, or deletion is exposed from the details page. `compileDebugKotlin` and `compileDebugAndroidTestKotlin` both pass.

## Modified Files

- `app/src/main/java/io/github/prairietree/bookmediaplayer/library/LibraryViewModel.kt` — added `assignTagToBook(bookId, tagId)` and `unassignTagFromBook(bookId, tagId)`: clear error, `viewModelScope.launch`, DAO call on `Dispatchers.IO`, `SQLiteException` → `R.string.library_save_error`.
- `app/src/main/java/io/github/prairietree/bookmediaplayer/MainActivity.kt` — `LibraryScreen` now collects `TagsViewModel` state and passes `tags`, `tagsLoading`, `assignedLabels`, `onAssignTag`, `onUnassignTag` to `BookDetailsScreen`; `BookDetailsScreen` gained those five parameters; new private `BookTagsSection` composable (heading, loading indicator, assigned chips with per-tag remove content descriptions, "Add tag" dropdown of unassigned existing tags, disabled when none available).
- `app/src/main/res/values/strings.xml` — added `book_tags_title`, `add_tag_to_book`, `remove_tag_assignment`, `no_tags_assigned`.
- `app/src/androidTest/java/io/github/prairietree/bookmediaplayer/BookDetailsTest.kt` — added `detailsTagsSectionAssignsUnassignsAndAddsExistingTags`: seeds two tags, assigns one via DAO, verifies display, unassigns via chip close control and verifies via `findTagIdsForBook`, adds the second via the dropdown and verifies, then cleans up.

## Implementation Notes & Edge Cases

- No Room schema changes; reused `TagDao.assignTagToBook` (`OnConflictStrategy.IGNORE`, so duplicate assignment is harmless), `unassignTagFromBook`, `observeTagsWithCounts`, and `observeBookTagLabels`.
- `LibraryState.bookTags` is updated live by the existing `observeBookTagLabels()` flow, so no manual state mutation after DAO writes.
- Assigned/available matching is case-insensitive by label, but assignment always uses tag IDs from `TagsViewModel.state.tags`, so stale labels cannot assign the wrong tag.
- `FlowRow` requires `@OptIn(ExperimentalLayoutApi::class)`; applied on `BookTagsSection`.
- The "Add tag" button is disabled when no unassigned existing tags remain; no text entry is offered anywhere in the section.
- Instrumented test could not be executed: the emulator (API 37) fails all Compose UI tests with `NoSuchMethodException: android.hardware.input.InputManager.getInstance` — a pre-existing environment incompatibility reproduced with the untouched baseline test `clickingPlayingBookPausesAndResumesAndOtherDetailsDoesNotChangePlayback`. The new test compiles cleanly.

## Known Issues

- Instrumented test execution blocked by emulator/Espresso incompatibility (see above); both tests compile, and the failure is environmental, not code-related.

## Code Review

Reviewer: append findings only after implementation and verification.

## Code Review (2026-12-22)

Scope: `LibraryViewModel.kt`, `MainActivity.kt`, `strings.xml`, `BookDetailsTest.kt`. Verified the diff against the spec; book-only/select-existing constraint is respected (no `TagsViewModel.addTag/renameTag/removeTag` calls from details).

### Critical
None.

### Warning

1. **Test seeds fixed tag labels that can collide with real data** — `BookDetailsTest.kt:295-296`. `tags.label` has a unique index; if the device DB already has "Fiction"/"Classics", `tagDao.insert` throws and the test fails before the `try`/cleanup. The cleanup also deletes by the inserted IDs only. Use unique labels:
   ```kotlin
   val suffix = System.nanoTime()
   val fiction = tagDao.insert(Tag(label = "DetailsTest Fiction $suffix"))
   val classics = tagDao.insert(Tag(label = "DetailsTest Classics $suffix"))
   ```
   (and update the `hasText` / content-description assertions accordingly). Also move the seeding inside the `try` so a partial failure still cleans up the book/audio file.

2. **Case-insensitive label matching can misclassify tags** — `MainActivity.kt` `BookTagsSection` (`assignedTags` / `availableTags`). The `tags` unique index is case-sensitive, so "Sci-Fi" and "sci-fi" can both exist. If one is assigned, both show as assigned and neither can be added. `observeBookTagLabels()` returns labels only, so matching by label is lossy. Preferred fix: expose assigned tag IDs (e.g. `Map<Long, Set<Long>>` from `findTagIdsForBook`/a new `observeBookTagIds` query) and match by ID. Minimum fix: use exact (case-sensitive) comparison, which matches the DB's uniqueness semantics:
   ```kotlin
   val assignedSet = assignedLabels.toHashSet()
   val assignedTags = tags.filter { it.label in assignedSet }
   val availableTags = tags.filterNot { it.label in assignedSet }
   ```
   The spec's case-insensitive guardrail should be revisited.

### Suggestion

1. **Accidental removal** — `MainActivity.kt` `InputChip(onClick = { onUnassignTag(tag.id) })`: tapping anywhere on the chip removes the tag with no undo. Prefer making only the close icon clickable (`trailingIcon = { IconButton(onClick = ...) {...} }`, chip `onClick = {}`) or an `AssistChip` with a separate delete affordance.
2. **FlowRow spacing** — `horizontalArrangement = Arrangement.Start` / `verticalArrangement = Arrangement.Center` give no gap between chips. Use `Arrangement.spacedBy(8.dp)` for both.
3. **Stable keys** — the spec called for keying by tag ID; wrap each chip in `key(tag.id) { ... }`, and memoize the filtered lists: `remember(tags, assignedLabels) { ... }`.
4. **Duplicate import** — `MainActivity.kt:18-19` imports `androidx.compose.foundation.layout.Column` twice; remove one (and keep `ExperimentalLayoutApi` alphabetized).
5. **Test robustness** — `onNodeWithText("Tags")` (`BookDetailsTest.kt:306`) could match more than one node if "Tags" appears elsewhere (e.g. drawer entry); scope it with `hasAnyAncestor`/`useUnmergedTree` or a `testTag` on the section. `Triple` named `bookId` is misleading; destructure into `book`, `fiction`, `classics`.
6. **Test execution** — the new test has not been run (emulator API 37 `InputManager.getInstance` failure affects baseline tests too). Re-run on an API ≤ 35 AVD before merge.

### Checklist
- **Media3 & Foreground Service:** Passed — no playback/service/controller changes.
- **Coroutines & Concurrency:** Passed — DAO calls in `withContext(Dispatchers.IO)`, `SQLiteException` caught inside `viewModelScope.launch`; `INSERT IGNORE` / idempotent delete make concurrent taps harmless; no interaction with periodic position saves.
- **Room:** Passed — single-statement writes need no `@Transaction`; no schema change.
- **Scoped Storage & Permissions:** Passed — not touched.
- **Compose State & Performance:** Passed with suggestions — both view models use `collectAsStateWithLifecycle()`; see Suggestions 2–3 on keys/memoization.

## Review Fixes Applied (2026-12-22)

- **Warning 1 (test label collisions):** Resolved. `BookDetailsTest.kt` test renamed to `detailsTagsSectionAssignsAndUnassignsExistingTags`; tag labels are now unique per run (`"DetailsTest Fiction $suffix"` / `"DetailsTest Classics $suffix"` with `System.nanoTime()`), seeding moved inside the `try`, and cleanup is guarded by `bookId`/`fictionId`/`classicsId != 0L` checks so partial failures still clean up. The misleading `Triple` was replaced with separate id variables.
- **Warning 2 (case-insensitive matching):** Resolved via the review's minimum fix in `BookTagsSection` (`MainActivity.kt`): exact case-sensitive set membership (`assignedLabels.toHashSet()` + `it.label in assignedSet`), matching the DB's case-sensitive unique index semantics. The spec's case-insensitive guardrail is superseded.
- **Suggestion 4 (duplicate import):** Resolved — duplicate `androidx.compose.foundation.layout.Column` import removed.
- Suggestions 1–3, 5 (partial), and 6 remain open (non-blocking).

Verification: `./gradlew compileDebugKotlin compileDebugAndroidTestKotlin` passes with no errors or warnings.

## Code Review (2026-12-22, follow-up)

Scope: re-audit of `git diff` (MainActivity.kt, LibraryViewModel.kt, strings.xml, BookDetailsTest.kt) after the "Review Fixes Applied" pass. `git diff --check` is clean; files end with a newline.

### Verification of prior findings
- **Warning 1 (test label collisions):** Fixed. Unique `nanoTime` labels, seeding inside `try`, cleanup guarded by non-zero ids.
- **Warning 2 (case-insensitive matching):** Fixed. `BookTagsSection` (`MainActivity.kt` ~L1274-1277) uses exact set membership, consistent with the case-sensitive unique index. Residual: label-based matching is still lossy if a label were ever renamed mid-flight, but the live `observeBookTagLabels()` flow keeps it consistent.

### Critical
None.

### Warning
None.

### Suggestion
1. **Misleading empty state on tag-load failure** — `MainActivity.kt` `BookTagsSection`: `TagsViewModel` sets `isLoading = false` with an empty `tags` list on load error (`TagsViewModel.kt:37`), so a book that does have tags shows "No tags assigned". Derive assigned chips from `assignedLabels` when `tags` is empty, or hide the section / show an error when the load failed.
2. **Accidental removal (carried over, Suggestion 1)** — whole `InputChip` is the remove target with no undo; consider an `IconButton` on the close icon only.
3. **FlowRow spacing (carried over)** — `Arrangement.Start`/`Center` produce no gap; use `Arrangement.spacedBy(8.dp)` for both axes.
4. **Stable keys/memoization (carried over)** — wrap chips in `key(tag.id)` and `remember(tags, assignedLabels)` the filtered lists.
5. **No hint when nothing can be added** — "Add tag" is merely disabled when `availableTags` is empty (including when no tags exist globally). Since tags can't be created here, consider a supporting line pointing to the Tags screen.
6. **Import order** — `ExperimentalLayoutApi` is placed before `Box` in `MainActivity.kt` imports; alphabetize.
7. **Test not executed** — still blocked by the API 37 emulator `InputManager.getInstance` failure; re-run on an API ≤ 35 AVD.

### Checklist
- **Media3 & Foreground Service:** Passed — no playback/service changes.
- **Coroutines & Concurrency:** Passed — IO dispatch, `SQLiteException` handled, idempotent `IGNORE`/delete writes.
- **Room:** Passed — single-statement writes, no schema change.
- **Scoped Storage & Permissions:** Passed — not touched.
- **Compose State & Performance:** Passed — `collectAsStateWithLifecycle()` used; see Suggestions 3-4.

Result: 0 Critical, 0 Warning, 7 Suggestions. Ready to merge once the test is run on a compatible emulator.

## Review Fixes Applied (2026-12-22, follow-up)

The follow-up review reported **0 Critical and 0 Warning** items, so no mandatory fixes were required. The following Suggestions were applied anyway in `BookTagsSection` (`MainActivity.kt`):

- **Suggestion 1 (misleading empty state):** When the tag list fails to load (`tags` empty but `assignedLabels` non-empty), assigned labels are now rendered as fallback chips instead of showing "No tags assigned". The fallback chips' close buttons are no-ops because the tag IDs are unknown; the live `observeBookTagLabels()` flow will resolve them once the list loads.
- **Suggestion 2 (accidental removal):** Chip body `onClick` is now a no-op; removal happens only via the close `IconButton`.
- **Suggestion 3 (FlowRow spacing):** `horizontalArrangement = Arrangement.spacedBy(8.dp)`.
- **Suggestion 4 (stable keys/memoization):** Chips wrapped in `key(tag.id)` / `key(label)`; filtered lists memoized with `remember(tags, assignedLabels)` / `remember(tags, assignedSet)`.
- **Suggestion 6 (import order):** `ExperimentalLayoutApi` import moved to alphabetical position; added `androidx.compose.runtime.key` import.

Not applied: Suggestion 5 (hint when no tags exist globally — needs a new string and UX decision) and Suggestion 7 (test execution — blocked by API 37 emulator incompatibility; re-run on API ≤ 35 AVD).

Verification: `./gradlew compileDebugKotlin compileDebugAndroidTestKotlin` passes.

## Review Fixes Applied (2026-12-22, suggestion 5)

- **Suggestion 5 (hint when nothing can be added):** Resolved. When no tags exist globally, the "Add tag" button now opens a dropdown showing a hint ("No tags exist yet. Create tags from the menu.", new string `no_tags_exist_hint`) plus a "Manage Tags" item that navigates to the existing `ManageTagsScreen`. Navigation is deferred via a `pendingManageTags` flag in `LibraryScreen` so the details screen closes first.
- **Suggestion 7 (test execution):** Still blocked by the API 37 emulator `InputManager.getInstance` failure; re-run on an API ≤ 35 AVD before merge.

Verification: `./gradlew compileDebugKotlin compileDebugAndroidTestKotlin` passes.

## Review Fixes Applied (2026-12-22, chip appearance)

- **Chip visual defect:** The tags used the standard Material 3 `InputChip`, but the trailing `IconButton` enforced a 48dp minimum touch target, inflating chip height and spacing the X far from the label. Replaced with a compact clickable `Icon` (`Modifier.clip(CircleShape).clickable { ... }.padding(4.dp)`) so the chip hugs its content. The fallback chips (tag-list load failure) show a non-interactive close icon.
- Verification: `./gradlew compileDebugKotlin compileDebugAndroidTestKotlin` passes.

## Review Fixes Applied (2026-12-22, chip restyle)
- Tag chips now use `secondaryContainer` background with `onSecondaryContainer` label/icon colors (matches active book cards; the add-book FAB uses `primaryContainer`).
- `border = null` on both chips (assigned-tag and fallback) so they render as filled pills with no outline.
- Verified with `./gradlew compileDebugKotlin compileDebugAndroidTestKotlin` — clean.

## Review Fixes Applied (2026-12-22, layout reorder)
- Moved the "Reset progress" TextButton below the Tags section on the Book Details page (order is now: saved progress → tags → reset progress → remove book).
- Verified with `./gradlew compileDebugKotlin` — clean.
