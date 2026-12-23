# CI Version From Tag

## Summary
Made the About page version automatic: `versionName`/`versionCode` in `app/build.gradle.kts` can now be overridden via Gradle properties, and the release workflow passes them derived from the `v*` git tag so tagged releases show the correct version without manual edits.

## Modified Files
- `app/build.gradle.kts` — `versionCode`/`versionName` read from optional `-PappVersionCode` / `-PappVersionName` Gradle properties, falling back to `1` / `"0.1.0"` for local builds.
- `.github/workflows/android-release.yml` — build step derives the version name from the tag (`refs/tags/v1.2.3` → `1.2.3`) and uses `GITHUB_RUN_NUMBER` as the version code; non-tagged pushes build with the defaults.

## Implementation Notes & Edge Cases
- Used `providers.gradleProperty(...)` so configuration stays lazy and unset properties fall back cleanly.
- Workflow logic tested locally: tag ref produces `-PappVersionName=1.2.3 -PappVersionCode=7`; branch refs pass no override args (empty bash array expands safely under `set -euo pipefail`).
- Verified via `generateDebugBuildConfig`: with overrides BuildConfig shows `9.9.9`/`42`; without, defaults `0.1.0`/`1`.
- Workflow YAML validated; `./gradlew compileDebugKotlin` passes (only a pre-existing SDK XML version warning).

## Code Review (2026-12-23)

Scope: uncommitted changes on `main` — `app/build.gradle.kts`, `.github/workflows/android-release.yml`. No Kotlin/Room/Compose/Media3 code changed.

### Critical
None.

### Warning

1. **Unvalidated tag becomes `versionName`** — `.github/workflows/android-release.yml` (build step, `VERSION_NAME="${GITHUB_REF#refs/tags/v}"`). Any tag starting with `v` (e.g. `vtest`, `v1.2`, `v1.0.0 rc`) is shipped verbatim to the About page and the APK manifest, and published as a GitHub Release. Fail fast on non-semver tags:
   ```bash
   VERSION_NAME="${GITHUB_REF_NAME#v}"
   if [[ ! "$VERSION_NAME" =~ ^[0-9]+\.[0-9]+\.[0-9]+(-[0-9A-Za-z.]+)?$ ]]; then
     echo "Tag '$GITHUB_REF_NAME' is not vMAJOR.MINOR.PATCH[-suffix]" >&2
     exit 1
   fi
   ```

2. **`versionCode` = `GITHUB_RUN_NUMBER` is not tied to the version** — same step. Run numbers count *every* push run (this workflow triggers on `push`), so codes are non-semantic, and they reset/restart if the workflow is renamed or recreated, which would produce a code lower than an installed build (`INSTALL_FAILED_VERSION_DOWNGRADE`, and Play/updater rejection). Also, re-tagging or re-running a release yields a different code for the same version. Derive it deterministically from the tag instead:
   ```bash
   IFS=. read -r MAJOR MINOR PATCH <<< "${VERSION_NAME%%-*}"
   VERSION_CODE=$(( MAJOR * 10000 + MINOR * 100 + PATCH ))
   GRADLE_VERSION_ARGS+=("-PappVersionName=$VERSION_NAME" "-PappVersionCode=$VERSION_CODE")
   ```
   (Document the limit: minor/patch must stay < 100, or use `* 1000000 / * 1000`.)

3. **Untagged CI builds still ship a signed APK reporting `0.1.0` / code 1** — `app/build.gradle.kts` defaults + workflow `else` path. Artifacts from every push are uploaded (14-day retention) and show a stale, hardcoded version, which is the exact symptom the user reported for non-tag builds. Consider a distinguishable value for untagged builds, e.g. in the workflow:
   ```bash
   else
     GRADLE_VERSION_ARGS+=("-PappVersionName=0.0.0-dev+${GITHUB_SHA::7}")
   fi
   ```
   Note `versionCode` stays `1` here, so a dev build can never upgrade over a release build; that is acceptable but should be intentional.

### Suggestion

1. `app/build.gradle.kts:39` — `.map { it.toInt() }` throws a raw `NumberFormatException` on a bad `-PappVersionCode`. Give a clear message:
   ```kotlin
   versionCode = providers.gradleProperty("appVersionCode")
       .map { it.toIntOrNull() ?: error("appVersionCode must be an integer, got '$it'") }
       .getOrElse(1)
   ```
2. Use `${GITHUB_REF_NAME}` rather than stripping `GITHUB_REF` (simpler; already used in the snippets above).
3. Keep the `0.1.0` default in one place only; a stale default will drift once releases advance. Consider defaulting to a `-dev` suffix (e.g. `"0.1.0-dev"`) for local builds.

### Checklist
- **Media3 & Foreground Service:** N/A — no changes. Passed.
- **Coroutines & Concurrency / Room:** N/A — no changes. Passed.
- **Scoped Storage & Permissions:** N/A — no changes. Passed.
- **Compose State & Performance:** N/A. `MainActivity.kt` still reads `BuildConfig.VERSION_NAME`, which the new config feeds correctly. Passed.
- **Build/CI correctness:** `providers.gradleProperty` is configuration-cache friendly and falls back correctly (verified overrides and defaults). No shell-injection risk: `GITHUB_REF` is only used inside quoted expansions and not interpolated via `${{ }}`. Empty-array expansion under `set -u` is fine on the runner's bash 5. Findings above apply.

## Review Fixes Applied
- **Warning 1 (unvalidated tag):** build step now rejects any `v*` tag that isn't `MAJOR.MINOR.PATCH[-suffix]` with a clear error and non-zero exit, before Gradle runs. Uses `${GITHUB_REF_NAME}` instead of stripping `GITHUB_REF`.
- **Warning 2 (`versionCode` from run number):** replaced with deterministic semver-derived code `MAJOR*10000 + MINOR*100 + PATCH` (prerelease suffix stripped for the numeric part). Verified: `v1.2.3` → 10203, `v2.0.0-beta.1` → 20000.
- **Warning 3 (stale version on untagged builds):** non-tagged CI builds now pass `-PappVersionName=0.0.0-dev+<short-sha>` so dev APKs are never mistaken for releases. Local builds keep the `0.1.0` default.
- **Suggestion 1 (bad `appVersionCode`):** `build.gradle.kts` now uses `toIntOrNull()` with an explicit `error("appVersionCode must be an integer, got '...'")`; verified the build fails with that message on `-PappVersionCode=abc`.
- Verification: workflow YAML parses; bash logic tested for tag/branch/bad-tag cases; BuildConfig checked with override (`1.2.3`/`10203`) and default (`0.1.0`/`1`); `./gradlew compileDebugKotlin` passes.