# Reader/source stability — first pass

## Baseline and boundaries

- Branch: `feat/reader-source-stability`
- Explicit base: `33b0c2e1` (`feat/merge-upstream-20261108`, vc40).
- Includes vc37 menu restoration, vc38 slot split and vc39 source-switch fixes.
- `ReaderScreen.kt`, versionCode, database schema and workflows are unchanged.
- No local Gradle/build/test task has been run. No push or CI dispatch is authorized yet.

## Implemented

1. Scope SQL ignores empty identities; `%` and `_` in names are literal, not wildcard patterns. ASCII case-insensitive matching is retained.
2. Rule import validates the batch, removes exact logical duplicates and uses new local IDs rather than overwriting by foreign ID. Loading presets preserves existing IDs/customizations.
3. Rule editor has an explicit, off-main-thread text preview (10,000 character input limit; regex execution deadline 500ms). Preview does not modify the book. It previews one ordinary text replacement, not the complete ContentProcessor/JS pipeline.
4. Plain-text/title purification fallback uses a regex CharSequence with deadline checks and no runaway executor thread. The existing engine ContentProcessor/JS timeout mechanism is not replaced in this pass.
5. Chapter memory cache stores successful raw text only; entry limit 12 and total UTF-16 character budget 1,000,000. Blank/oversized text is not retained. Purification runs again on access; processor rules are refreshed. Chapter URL list changes invalidate memory text.
6. Source import checks Result failures, reads existing identities directly from DB, deduplicates incoming URLs and reports added/overwritten/skipped counts. HTTP responses are closed on failure as well as success; blank source identities reject the batch.
7. Directory replacement uses a Room DAO transaction; failed/empty/timeout fetches do not delete the old directory. Refresh reports added/total chapters.
8. Switch candidates filter conflicting authors and prioritize known author matches. Existing vc39 chapter title mapping is retained. Target body is checked before changing the library filePath. Duplicate refresh/search/switch actions are guarded.

## Validation

- `python3 devdocs/check-source-stability.py`: 26 cases against the actual title/content DAO SQL; passed.
- `git diff --check`: passed.
- Added 7 Kotlin unit tests for LRU limits/eviction and bounded replacement/capture groups/interruption. NOT executed: they require the approved CI build/test path.
- No device install/runtime verification performed.

## Manual/CI regression checklist

- Build and execute the added Kotlin tests in CI.
- Confirm restored reader menus still open/close across portrait/landscape and all supported themes.
- Import edited presets and colliding foreign rule IDs; confirm local rules are preserved and repeat import is deduplicated.
- Verify scope/exclusion rules on local books with no origin and on online books.
- Preview capture groups, invalid patterns, no-match text and slow patterns; dismiss during preview and edit during preview.
- Fail a chapter request, restore connectivity and retry; ensure errors are not retained in the parser cache.
- Read many chapters; confirm raw-text cache budgets and rule changes on subsequent access.
- Simulate source insert failure; no success notification should appear.
- Simulate directory failure/empty response/timeout; previous directory must remain.
- Switch to a same-title different-author source and to a source with valid directory but failing body; preserve the original source when preflight fails.

## Deliberately deferred

- Separate typed error state throughout the reader UI, including outer preload/render caches (currently parser still returns legacy error text).
- Exact cross-source paragraph/page-offset preservation, undo after a successful switch, richer chapter-number normalization.
- Full import conflict-preview UI with explicit merge/overwrite choices, per-rule match counts and whole-pipeline preview.
- Replacing legacy engine JS execution timeout/restart handling.
- ReaderScreen structural refactoring and automated device UI tests; avoid destabilizing the restored menu baseline.
