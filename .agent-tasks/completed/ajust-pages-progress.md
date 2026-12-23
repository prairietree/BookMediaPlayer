# Task: Adjust Menu Pages for System Insets

## Goal
Keep the About, Help, and Manage Tags screens fully below the Android status-bar/system-information area. The back-arrow row must not overlap the time/battery/status-bar region, while preserving the existing page padding and scroll behavior.

## Target Files
- `/home/user/Code Projects/BookMediaPlayer/app/src/main/java/io/github/prairietree/bookmediaplayer/MainActivity.kt`
  - Add the required Compose layout imports.
  - Update `AboutScreen(onBack: () -> Unit)`.
  - Update `HelpScreen(onBack: () -> Unit)`.
  - Update `ManageTagsScreen(onBack: () -> Unit)`.
- `/home/user/Code Projects/BookMediaPlayer/app/src/androidTest/java/io/github/prairietree/bookmediaplayer/StatusBarAppearanceTest.kt`
  - Add focused navigation coverage if the existing test framework can verify Compose bounds and system insets reliably.

## Step-by-Step Implementation
1. In `MainActivity.kt`, import `androidx.compose.foundation.layout.WindowInsets`, `androidx.compose.foundation.layout.safeDrawing`, and `androidx.compose.foundation.layout.windowInsetsPadding`.
2. Create or use a consistent modifier pattern on each affected root `Column`:
   - Start with `Modifier.fillMaxSize()`.
   - Apply `windowInsetsPadding(WindowInsets.safeDrawing)`.
   - Apply the existing `.verticalScroll(rememberScrollState())` and `.padding(24.dp)` where applicable.
   - For `ManageTagsScreen`, apply `Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(24.dp)`.
3. Update `AboutScreen` so the modifier is:
   - `Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).verticalScroll(rememberScrollState()).padding(24.dp)`
   - Keep the existing `Arrangement.spacedBy(12.dp)` unchanged.
4. Update `HelpScreen` with the same safe-drawing inset padding and retain its existing scroll and spacing behavior.
5. Update `ManageTagsScreen` with safe-drawing inset padding before its existing `padding(24.dp)`, preserving the root `Column`, status/error text, tag input row, and `LazyColumn` behavior.
6. Do not add a separate hard-coded status-bar height or set padding based on `Build.VERSION.SDK_INT`.
7. Do not modify `MainActivity.onCreate`, status-bar icon appearance, theme configuration, or the existing status-bar color logic.
8. Verification:
   - Run `./gradlew compileDebugKotlin`.
   - If an emulator or connected device is available, open the drawer and navigate to About, Help, and Manage Tags; verify the back arrow/title row begins below the status-bar/time/battery area in portrait and landscape.
   - Run `./gradlew testDebugUnitTest`.
   - Run the existing Android test set only if a usable device/AVD is available.

## Guardrails & Edge Cases
- Use Compose system insets rather than hard-coded dp values.
- `WindowInsets.safeDrawing` must cover both status-bar/cutout top insets and navigation-bar/bottom-edge areas.
- Do not use `WindowInsets.statusBars` alone unless the implementation also proves Manage Tags content does not reach behind bottom navigation/cutout areas.
- Preserve scrolling: Help and About must remain vertically scrollable with the inset padding included.
- Preserve Manage Tags `LazyColumn` sizing; do not remove `fillMaxSize()` or allow the inset padding to put the list under the system navigation area.
- Preserve existing back handlers and callbacks; this is layout-only.
- Do not alter drawer routing or `MenuScreen` state.
- If adding a test, assert bounds/inset behavior rather than a fixed pixel height, and keep the test optional when a physical system status-bar value cannot be controlled.

## Summary
Added safe-drawing inset padding to the About, Help, and Manage Tags screens so their back-arrow rows stay below the Android status bar / system info area.

## Modified Files
- `app/src/main/java/io/github/prairietree/bookmediaplayer/MainActivity.kt`
  - Added imports for `WindowInsets`, `safeDrawing`, and `windowInsetsPadding`.
  - Applied `windowInsetsPadding(WindowInsets.safeDrawing)` to the root `Column` of `AboutScreen`, `HelpScreen`, and `ManageTagsScreen` before their existing `padding(24.dp)`.

## Implementation Notes & Edge Cases
- Used `WindowInsets.safeDrawing` (not just `statusBars`) so the top status-bar/cutout inset and the bottom navigation-bar inset are both respected.
- Inset padding is applied before the existing `verticalScroll` / `padding(24.dp)` chain so scroll behavior and visual spacing are unchanged.
- No hard-coded status-bar heights or SDK-version branching were introduced.
- `MainActivity.onCreate`, status-bar icon appearance, theme configuration, and drawer routing were left untouched.

## Code Review
<!-- Reviewer: append findings here without altering source or earlier sections. -->

## Code Review (2026-12-23)

Scope: `git diff` of `MainActivity.kt` (+6/-1). Build and unit tests were reported passing; no device was available, so the inset behavior itself is unverified on hardware.

### Critical
None.

### Warning
None.

### Suggestion
1. **`PlayerScreen` has the identical defect (not fixed).** `MainActivity.kt` line ~1721: `Modifier.fillMaxSize().padding(24.dp)` with no inset handling, so its "Back to library" button sits under the status bar exactly like the three fixed pages (targetSdk 35 forces edge-to-edge). It is the same bug in the same file and would likely be reported next. Suggested fix:
   ```kotlin
   Column(
       modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(24.dp),
       verticalArrangement = Arrangement.spacedBy(12.dp),
   ) {
   ```
2. **Repeated modifier.** Four screens would now share `windowInsetsPadding(WindowInsets.safeDrawing)`. Optionally use `Modifier.safeDrawingPadding()` (single call, same behavior) to shorten the chain and drop the `WindowInsets`/`windowInsetsPadding` imports.
3. **Test gap.** `StatusBarAppearanceTest` was not extended; the spec made this optional. If a device becomes available, a Compose test asserting the back button's `boundsInRoot().top >= WindowInsets.statusBars` height would guard against regressions.

### Checklist
- **Media3 & Foreground Service:** Passed. No playback/service code touched.
- **Coroutines & Concurrency:** Passed. Layout-only change; no coroutine, Room, or position-save changes.
- **Scoped Storage & Permissions:** Passed. No URI or permission changes.
- **Compose State & Performance:** Passed. Insets applied before `verticalScroll`/`padding(24.dp)`, so scrolling and spacing are preserved. `safeDrawing` includes IME, which is a benefit for the Manage Tags text field. `LazyColumn` in Manage Tags retains `key = { it.id }` and `collectAsStateWithLifecycle()`. Using `safeDrawing` rather than `statusBars` alone also covers cutouts and the navigation bar. No hard-coded heights or SDK branching introduced, consistent with `AGENTS.md`.

Verdict: the fix is correct and minimal for the third reported screens; only the `PlayerScreen follow-up is recommended.

## Review Fixes Applied
- **Suggestion 1 (PlayerScreen):** Applied `windowInsetsPadding(WindowInsets.safeDrawing)` to `PlayerScreen`'s root `Column` in `MainActivity.kt`, matching the pattern used for About/Help/Manage Tags. Compilation verified.
- **Suggestion 2 (safeDrawingPadding):** Skipped. The current `windowInsetsPadding(WindowInsets.safeDrawing)` pattern is already established in the file; switching to `safeDrawingPadding()` would be a cosmetic refactor with no behavioral change.
- **Suggestion 3 (instrumented test):** Skipped. No device/AVD available; the spec marked this optional.

## Modified Files (review fixes)
- `app/src/main/java/io/github/prairietree/bookmediaplayer/MainActivity.kt`
  - `PlayerScreen`: added `.windowInsetsPadding(WindowInsets.safeDrawing)` before `.padding(24.dp)` so the back button stays below the status bar.

## Follow-up: Search bar no longer covers the hamburger menu (2026-12-23)
### Summary
The library search field previously hid the menu (hamburger) button whenever search was active, so the drawer could not be opened while searching. The hamburger button is now always visible; when search is active, tapping it clears the query and unfocuses the field instead of opening the drawer.

### Modified Files
- `app/src/main/java/io/github/prairietree/bookmediaplayer/MainActivity.kt`
  - Library screen search `Row`: the `IconButton` is no longer conditionally removed when `isSearchActive`; its click handler branches — clear query + unfocus when active, open drawer otherwise.

### Implementation Notes & Edge Cases
- Clearing `searchQuery` triggers the existing `onFocusChanged` path; `isSearchFocused` is also set to `false` directly so the button reverts to drawer-opening behavior immediately even if focus lags.
- No layout/animation changes; the row keeps `weight(1f)` on the text field, so no reflow of the list occurs.
- Verified with `./gradlew compileDebugKotlin` (BUILD SUCCESSFUL).
## Code Review (2026-12-23) — Search bar / hamburger follow-up
**Scope:** `MainActivity.kt` library search `Row` (~line 430). Result: 0 Critical, 2 Warning, 1 Suggestion.

### Warnings
1. **Focus is not actually cleared (`MainActivity.kt` ~430-440).** The click handler sets `isSearchFocused = false` but the `OutlinedTextField` keeps real focus and the IME stays open. `onFocusChanged` only fires on a change, so state and real focus diverge until the user taps away; typing then works only because `searchQuery` becomes non-empty. Clear real focus instead of mutating the mirror flag:
   ```kotlin
   val focusManager = LocalFocusManager.current
   IconButton(onClick = {
       if (isSearchActive) {
           searchQuery = ""
           focusManager.clearFocus()   // onFocusChanged updates isSearchFocused
       } else {
           coroutineScope.launch { drawerState.open() }
       }
   }) { ... }
   ```
2. **Behavior/accessibility mismatch.** The request was that search not cover the hamburger menu; the button is now visible but, while searching, it silently stops opening the drawer. The `contentDescription` stays "Open menu" while the action is "clear search", which misleads TalkBack. Preferred fix: always open the drawer (keep the button purely a menu button; the trailing "X" already clears the query):
   ```kotlin
   IconButton(onClick = { coroutineScope.launch { drawerState.open() } }) {
       Icon(Icons.Default.Menu, contentDescription = stringResource(R.string.open_menu))
   }
   ```
   If the clear-on-tap behavior is intentionally kept, use a distinct description/icon (e.g. back arrow + `R.string.clear_search`) when `isSearchActive`.

### Suggestion
- `isSearchActive` is only used for the (now-removed) visibility branch; with the preferred fix above it and the `isSearchFocused`/`onFocusChanged` state become dead code and can be deleted. Verify no test relies on them (grep of `androidTest`/`test` for `open_menu`/`book-search` found none).

### Checklist
- **Media3 & Foreground Service:** Passed — untouched.
- **Coroutines & Concurrency:** Passed — drawer open still launched in `rememberCoroutineScope`; no Room/position-save impact.
- **Scoped Storage & Permissions:** Passed — untouched.
- **Compose State & Performance:** Warning 1 (state/focus divergence). Removing the conditional composable also fixes the prior layout shift of the text field when the button toggled. `LazyColumn` keys unchanged.

Verdict: layout goal is met (button no longer removed), but tap behavior and focus handling need correction.

## Review Fixes Applied (2026-12-23)
- **Warning 1 (focus not cleared):** The hamburger button now always opens the drawer. The trailing "X" on the search field clears the query and the field loses focus naturally via the system. No more state/focus divergence.
- **Warning 2 (behavior/accessibility mismatch):** The hamburger button is now purely a menu button — it always opens the drawer. The content description "Open menu" now matches the action.
- **Suggestion (dead code):** Removed `isSearchActive`, `isSearchFocused`, and the `onFocusChanged` modifier from the search field. `searchQuery` remains `rememberSaveable` for configuration-change persistence.
- **Compilation:** `./gradlew compileDebugKotlin` — BUILD SUCCESSFUL.
