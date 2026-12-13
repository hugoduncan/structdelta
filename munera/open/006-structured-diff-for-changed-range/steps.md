# Steps: 006 structured diff for a revision range

## Slice 1: pipeline skeleton — listing, checkout, Clojure files

- [x] Step 1: scaffold `diff-revision-range` with listing
      pass-through to `changed-files-between`; docstring states both
      result shapes (D1, R2, D7)
- [x] Step 2: add checkout lifecycle — two temp dirs via
      `create-temp-dir`, `checkout-revision` per endpoint, cleanup in
      `finally`, capture resolved SHAs (D2, R3)
      (resolved SHAs captured but not yet consumed; slice 2 uses them)
- [x] Step 3: analyse Clojure entries — read contents from checkouts
      (missing side = `""`), call `compare-top-level-forms`, merge as
      `:diff`, per-entry `try` guard; return `{:files [...]}` in
      listing order (R4, R6, R7, D3, D6); non-Clojure entries pass
      through for now

## Slice 2: non-Clojure line ranges and error isolation

- [x] Step 4: private line-range helper — `git diff -U0 <sha-a>
      <sha-b> -- <path>` via `babashka.process/shell` against the
      original repo; regex-parse hunk headers (omitted counts = 1);
      return `{:lines [...]}` or `{:error msg}` (D4)
- [x] Step 5: wire non-Clojure entries through the helper; renamed
      non-Clojure keep `:from`/`:to`; no text or forms in any
      non-Clojure entry (R5, R6, D5)

## Slice 3: acceptance tests, quality gates, artifacts

- [x] Step 6: extend `test/structdelta/git_fixtures.clj` with a
      builder covering the full status matrix plus unparseable `.clj`,
      non-Clojure change, tags/branches (AC1–AC4, AC6 fixtures)
- [x] Step 7: acceptance tests AC1–AC7 in `core_test.clj`, including
      empty-range edge case and hunk-count default; AC5 uses a forced
      post-checkout failure (see plan.md risk fallbacks)
- [x] Step 8: quality gates — `bb fmt check`, `bb lint`, `clj -M:test`
      and `bb test` all green (R8, AC7)
- [x] Step 9: record execution decisions in `task-decisions.md`; fill
      `implementation.md`; commit