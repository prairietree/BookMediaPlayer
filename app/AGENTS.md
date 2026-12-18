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
6. **Web Search:**
   - Only use `web` fetch/search when verifying unfamiliar Android 14/15, Jetpack Compose, or Media3 APIs—do not search for basic Kotlin syntax.
