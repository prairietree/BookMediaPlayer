# Task: Move Add Books Action to Main Menu

## Goal

Remove the floating add-button action from the main Library screen, place all existing add/import options in the navigation drawer menu, and update Library/help text so it no longer refers to a bottom-right `+` button.

Acceptance criteria:
- The main Library screen has no `FloatingActionButton`.
- The navigation drawer contains an enabled `Add books` item when imports are available.
- Selecting `Add books` closes the drawer and opens the existing add-options bottom sheet with file, folder, M3U playlist, bulk-folder, and single-files choices.
- The empty-library background hint is shown only when `state.books` is empty and directs the user to the menu.
- Help text describes the menu-based import flow accurately.

## Target Files

- `/home/user/Code Projects/BookMediaPlayer/app/src/main/java/io/github/prairietree/bookmediaplayer/MainActivity.kt`
  - `LibraryScreen`
  - `AppDrawerContent`
  - `AddBookFab`
- `/home/user/Code Projects/BookMediaPlayer/app/src/main/res/values/strings.xml`
  - `help_intro`
  - `add_book_fab_description`
  - `library_add_book_hint`
  - Add `add_books_title`

## Step-by-Step Implementation

1. In `LibraryScreen`, add a remembered state value:
   - `var showAddBookSheet by remember { mutableStateOf(false) }`
2. Pass the add action and import availability into `AppDrawerContent`:
   - Add parameters `canImport: Boolean` and `onAddBooks: () -> Unit`.
   - Set `onAddBooks` to close `drawerState`, then set `showAddBookSheet = true`.
3. Place the existing import callbacks in the `onAddBooks` bottom-sheet flow. Keep the existing `audioPicker`, `folderPicker`, `playlistFolderPicker`, `bulkFolderPicker`, and `singleFileFolderPicker` launchers unchanged; only their presentation entry point changes.
4. In `AppDrawerContent`, add a `NavigationDrawerItem` before About/Help/Manage Tags with:
   - label `Text(stringResource(R.string.add_books_title))`
   - icon `Icon(Icons.Default.Add, contentDescription = null)`
   - `enabled = canImport`
   - `selected = false`
   - `onClick = onAddBooks`
5. Remove `floatingActionButton = { AddBookFab(...) }` from the Library `Scaffold`.
6. Replace `AddBookFab` with a bottom-sheet composable named `AddBookBottomSheet` in `MainActivity.kt`:
   - Signature: `@Composable private fun AddBookBottomSheet(onDismiss: () -> Unit, onAddFile: () -> Unit, onAddFolder: () -> Unit, onAddPlaylist: () -> Unit, onAddBulkFolder: () -> Unit, onAddSingleFiles: () -> Unit)`
   - Render `ModalBottomSheet(onDismissRequest = onDismiss)` with the existing five `AddBookSheetItem` entries.
   - Invoke `onDismiss()` before launching the selected importer.
   - Do not add a FAB or local trigger button.
7. Render `AddBookBottomSheet(...)` inside `LibraryScreen` when `showAddBookSheet` is true, after/beside the existing dialog blocks. Pass each existing picker callback into the sheet.
8. Remove the unused `FloatingActionButton` import. Keep `Icons.Default.Add` for the drawer item.
9. In the empty state inside the main Library `LazyColumn`, change the condition from `state.books.size < 2 && ...` to `state.books.isEmpty() && ...`.
10. Update `library_add_book_hint` to: `Open the menu and choose Add books to add a book.` This replaces the bottom-right `+` instruction.
11. Update `help_intro` to: `Open the menu and choose Add books. There are five ways to add a book:`. This app currently presents five choices.
12. Replace `add_book_fab_description` with `add_books_title` in resources and use the new resource for the drawer item label. Remove `add_book_fab_description` if it has no remaining references.
13. Keep the existing import errors/loading/disabling behavior: `canImport(state)` must continue to govern whether the drawer item can open the sheet.

## Guardrails & Edge Cases

- Do not run import/database work on the Compose/main dispatcher; this task only changes presentation entry points and existing callbacks should remain unchanged.
- Close the drawer before opening the bottom sheet so both overlays are not left in a conflicting state.
- If an import is already running or the library is loading/error state, the `Add books` drawer item must be disabled using `canImport(state)`.
- Preserve all existing bottom-sheet items and callbacks: single file, folder, M3U playlist, bulk folder, and single files.
- Use `state.books.isEmpty()` for the empty hint; do not show the hint merely because fewer than two books exist.
- Preserve the existing back behavior and menu-screen navigation.
- Keep resource strings translatable; do not hard-code user-facing text in Kotlin.

## Verification

- Run `./gradlew compileDebugKotlin`.
- If Compose or Android UI tests are added, run the smallest relevant test target; no new test is required solely for resource/Kotlin wiring if this project has no existing LibraryScreen test harness.
- Confirm source contains no `FloatingActionButton` or remaining reference to `add_book_fab_description`.

## Summary

Moved the add-books action from a floating action button on the Library screen into the navigation drawer menu. The drawer now contains an `Add books` item that opens the existing bottom sheet with all five import options (single file, folder, M3U playlist, bulk folder, single files). The empty-library hint now appears only when the library is actually empty and directs users to the menu. Help text was updated to match the new flow.

## Modified Files

- `app/src/main/java/io/github/prairietree/bookmediaplayer/MainActivity.kt`
  - Added `showAddBookSheet` state in `LibraryScreen`.
  - Replaced `floatingActionButton = { AddBookFab(...) }` with a drawer-driven bottom sheet.
  - Updated `AppDrawerContent` to accept `canImport` and `onAddBooks` and render an `Add books` navigation item.
  - Renamed `AddBookFab` to `AddBookBottomSheet` (no FAB trigger; sheet is shown by state).
  - Changed empty-state condition from `state.books.size < 2` to `state.books.isEmpty()`.
  - Removed unused `FloatingActionButton` import.
- `app/src/main/res/values/strings.xml`
  - Updated `help_intro` to reference the menu and five options.
  - Replaced `add_book_fab_description` with `add_books_title`.
  - Updated `library_add_book_hint` to point to the menu.

## Implementation Notes & Edge Cases

- The drawer item is gated on `canImport(state)`: its `onClick` only fires `onAddBooks()` when imports are available (importing, loading, or library error blocks it), preserving the previous FAB gating behavior. Note: Material3 1.3.1's `NavigationDrawerItem` has no `enabled` parameter (verified against the resolved artifact), so the spec's `enabled = canImport` was implemented as a click guard instead; the item is not visually dimmed.
- The drawer closes before the bottom sheet opens so both overlays are not left in a conflicting state.
- All existing picker launchers (`audioPicker`, `folderPicker`, `playlistFolderPicker`, `bulkFolderPicker`, `singleFileFolderPicker`) and their callbacks are unchanged; only the presentation entry point moved.
- The empty hint now uses `state.books.isEmpty()` so it does not appear when the library has one book.
- No new tests were added because the project has no existing LibraryScreen UI test harness; compilation is the verification gate.

## Code Review

## Code Review (2026-12-23)

Scope: `MainActivity.kt` and `strings.xml` diffs. `compileDebugKotlin` passes. No Critical findings.

### Critical
None.

### Warning

1. **Unrelated, undocumented behavior change: `pendingManageTags`** — `MainActivity.kt:170`
   `remember` was changed to `rememberSaveable`. This is outside the spec and not in Modified Files. Revert it, or document why it is needed.
   ```kotlin
   var pendingManageTags by remember { mutableStateOf(false) }
   ```

2. **Drawer stays open with no feedback when `canImport` is false** — `MainActivity.kt:339-340, 526`
   The click guard sits outside the drawer-close call, and the item is not visually disabled (M3 1.3.1 has no `enabled` on `NavigationDrawerItem`). During an import or load, tapping "Add books" does nothing and gives no explanation. Make the gate visible, e.g. dim the label and expose the state to accessibility:
   ```kotlin
   NavigationDrawerItem(
       label = {
           Text(
               stringResource(R.string.add_books_title),
               color = if (canImport) Color.Unspecified else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
           )
       },
       icon = { Icon(Icons.Default.Add, contentDescription = null) },
       selected = false,
       onClick = { if (canImport) onAddBooks() },
       modifier = Modifier
           .padding(horizontal = 12.dp, vertical = 4.dp)
           .semantics { if (!canImport) disabled() },
   )
   ```

### Suggestion

1. **Sheet can outlive `canImport`** — `MainActivity.kt:366`
   `showAddBookSheet` is `rememberSaveable`, so it can persist across rotation or process death. If an import starts or the library errors meanwhile, the sheet still launches pickers. Gate it, or hide it when imports are blocked:
   ```kotlin
   if (showAddBookSheet && canImport(state)) { AddBookBottomSheet(...) }
   ```
2. **Misindented `.addFlags(...)` lines** — `MainActivity.kt:381-383, 387-389, 393-395, 399-401`
   The chained call lost its indentation from the sed/script edits. Re-indent to match the original:
   ```kotlin
   folderPicker.launch(
       Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
           .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION),
   )
   ```
3. **Hint condition changed from `size < 2` to `isEmpty()`** — `MainActivity.kt:489`
   This is logged in the notes but not in the spec. It is reasonable, but confirm it is intended: with exactly one book the "open the menu" hint no longer shows.
4. **Unrelated git churn** — `.agent-tasks/ajust-pages-progress.md` shows as deleted and `.agent-tasks/completed/ajust-pages-progress.md` as untracked. Commit it as a move, separately from this feature.

### Checklist results
- **Media3 & Foreground Service:** Passed. No playback, service, or `MediaController` code touched. The `bottomBar` / `ActiveBookRow` wiring is identical to the original.
- **Coroutines & Concurrency:** Passed. `coroutineScope.launch { drawerState.close() }` runs on Main and is non-blocking. No Room or `viewModelScope` changes.
- **Scoped Storage & Permissions:** Passed. All five pickers keep `FLAG_GRANT_READ_URI_PERMISSION | FLAG_GRANT_PERSISTABLE_URI_PERMISSION`, and the launcher callbacks are unchanged. The sheet is shown only on user tap, so `takePersistableUriPermission` handling is unaffected.
- **Compose State & Performance:** Passed with the notes above. `ModalBottomSheet` is hoisted into saveable state and dismissed via `onDismiss`. No new lists or keys. FAB references and the `add_book_fab_description` string are fully removed.
- **Spec conformance:** Help and hint strings match the spec, and the drawer item has an Add icon. The only deviation is the click guard in place of `enabled` (documented above).

## Review Fixes Applied
- **Warning 1 (unrelated `rememberSaveable` change):** Reverted `pendingManageTags` to `var pendingManageTags by remember { mutableStateOf(false) }` — it is a transient one-shot flag consumed immediately in the same composition, so saveable state was unnecessary and out of scope.
- **Warning 2 (silent no-op drawer item when `canImport` is false):** The Add-books `NavigationDrawerItem` now dims its label (`MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)` when `!canImport`) and exposes `.semantics { if (!canImport) disabled() }` so accessibility services announce it as disabled. Added imports: `androidx.compose.ui.graphics.Color`, `androidx.compose.ui.semantics.disabled`.
- **Verification:** `./gradlew compileDebugKotlin` → BUILD SUCCESSFUL, no errors or new warnings.
