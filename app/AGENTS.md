# Project Instructions: BookMediaPlayer

## Tech Stack & Constraints
- **Language:** Kotlin (strict null-safety, coroutines, `Flow` / `StateFlow`).
- **Platform:** Android Min SDK 34 (Android 14+), Compile/Target SDK 35. Do NOT add legacy compatibility shims for SDK < 34.
- **UI:** Jetpack Compose (Material 3). Keep composables stateless where possible; hoist state to ViewModels exposing `StateFlow`.
- **Playback:** `androidx.media3` (`media3-exoplayer`, `media3-session`, `media3-common`) running inside a `MediaSessionService` (`foregroundServiceType="mediaPlayback"`).
- **Database & Storage:** Room (SQLite) for library, tracks, and playback state; Jetpack DataStore (Preferences) for user settings.
- **Build & Architecture:** Single `:app` Gradle module (`build.gradle.kts`), MVVM without Hilt/Dagger (use manual constructor injection / AppContainer).

## Coding Rules & Guardrails
1. **Complete Code Only:** Never leave `// TODO`, placeholder comments, or truncated methods. Implement full working logic.
2. **Media3 & Service Lifecycle:**
   - Never hold direct `Activity` or `Context` references inside ViewModels (`AndroidViewModel` only if strictly needed for `MediaController` `SessionToken`).
   - Always release `MediaController` futures properly in `onCleared()` or composable `DisposableEffect`.
   - Persist playback position safely on pause, stop, track transition, and periodic checkpoints without blocking the main thread.
3. **Room & Concurrency:**
   - Mark all Room DAO write/query functions as `suspend` or return `Flow<T>`. Never run database operations on `Dispatchers.Main`.
   - Use `@Transaction` for multi-table writes (e.g., importing a folder/M3U playlist with multiple tracks).
   - Guard against duplicate imports using unique URI/path constraints or `OnConflictStrategy`.
4. **Jetpack Compose:**
   - Collect `StateFlow` in UI using `collectAsStateWithLifecycle()`.
   - Provide stable `key` lambdas in `LazyColumn` / `LazyRow` lists (e.g., `key = { it.id }`).
5. **Verification:**
   - After modifying Kotlin files, run `./gradlew compileDebugKotlin` (or `./gradlew testDebugUnitTest`) in the terminal to verify there are zero compilation errors.
   - When changes affect behavior covered by instrumented tests, run `./gradlew connectedDebugAndroidTest`. If no device is connected, start a configured AVD (for example, `emulator -avd Medium_Phone_API_37.0`), wait for it to finish booting, and run the tests. Do not start an emulator for ordinary compile or local unit-test work; if no usable device or AVD is available, report the instrumented tests as skipped and explain why.
6. **Web Search:**
   - Only use `web` fetch/search when verifying unfamiliar Android 14/15, Jetpack Compose, or Media3 APIs—do not search for basic Kotlin syntax.

## Task Progress & Review Handoff
- For every feature or bug fix, maintain a markdown log at `.agent-tasks/<kebab-case-task-name>-progress.md` (e.g., `.agent-tasks/media3-seek-fix-progress.md`).
- **Coding Agents:** Create or update this file with implemented changes, modified file paths, architectural decisions, and edge cases tested.
- **Review Agents:** Locate the active progress file (check `git status` for untracked/modified files in `.agent-tasks/` or the most recently modified file in that folder) and append a `## Code Review` section at the bottom without altering existing notes or source code.
- *Note: Add `.agent-tasks/` to `.gitignore` if you do not want agent scratchpads committed to version control.*
