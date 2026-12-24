# README End-User Info

## Summary
Rewrote the README to be end-user focused: what the app is, a feature list, how-to-use instructions (importing, playing, managing), and install directions for both downloading the release APK and building from source.

## Modified Files
- `README.md` — replaced developer-oriented content with user-facing documentation; kept a link to the design notes for architecture details.

## Implementation Notes & Edge Cases
- Install instructions verified against `.github/workflows/android-release.yml`: tagged releases publish `book-media-player-release.apk` as a GitHub release asset; untagged builds only upload a CI artifact (noted implicitly by pointing users at the Releases page).
- Build requirements taken from `app/build.gradle.kts` and the workflow: JDK 17, Android SDK platform 35 / build-tools 35.0.0, minSdk 34 (Android 14).
- Local signing env vars (`SIGNING_KEYSTORE_PATH`, etc.) documented as optional for release builds.
- No Kotlin changes, so no compilation was needed.