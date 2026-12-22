# Bulk Importer — Implementation Checklist

## Root cause of the failing test (RESOLVED by analysis)
- [x] `findBulkCandidateTagNames("AUTHOR/Author/Disc 1", "author")` correctly returns `[Disc 1]`
      because BOTH `AUTHOR` and `Author` match the title `author` case-insensitively and are excluded.
- [x] The test's expected value `[Author, Disc 1]` was wrong — the implementation was never wrong.
      (Bytecode analysis confirmed the compiled function matches the source semantics.)

## Remaining steps
- [x] Fix `excludesTitleMatchingSegmentsCaseInsensitivelyAndKeepsPathOrder` in
      `app/src/test/java/io/github/prairietree/bookmediaplayer/library/BulkImporterTest.kt`
      so input + expectation are semantically consistent (case-insensitive exclusion + path order).
- [x] Run `./gradlew testDebugUnitTest --tests "*BulkImporterTest*"` → expect 9/9 pass.
- [x] Run full `./gradlew testDebugUnitTest`.
- [x] Run `./gradlew compileDebugKotlin` (and `assembleDebug` if time permits).
- [x] Update `.agent-tasks/bulk-importer-progress.md` with:
      - `## Summary`
      - `## Modified Files`
      - `## Implementation Notes & Edge Cases`
- [ ] Offer handoff to Android Reviewer.