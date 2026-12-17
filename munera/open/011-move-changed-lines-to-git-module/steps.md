# Steps: Move changed-lines querying to the git module

## Slice 1: `changed-lines-by-sha` in structdelta.git

- [x] Add private `one-line` to git.clj (copy of core's, with the
      cross-reference comment idiom) — TD-05
- [x] Add public `changed-lines-by-sha(repo-path sha-a sha-b path)` after
      `changed-files-by-sha`: doc string per D1; single `run-git` call for
      `git diff -U0 <sha-a> <sha-b> -- :(literal)<path>` (D2, TD-04);
      hunk parsing, benign-mode branch and binary check moved verbatim from
      `changed-lines-result`; top-level try/catch kept; no repo pre-check
      (TD-06); carry D15/D16/D22/D24 comments with run-git pointers
- [x] Test: happy-path pin in git_test on a real fixture — modified file
      yields correct `{:lines [...]}` records, omitted counts default to 1;
      suite green on both runtimes

## Slice 2: core call site and deletion

- [x] Re-point `analyse-non-clojure-entry` to
      `(git/changed-lines-by-sha repo-path sha-a sha-b (entry-new-path
      entry))`; mapping into the entry unchanged (D4)
- [x] Check: `diff-revision-range` integration tests green via the public
      entry point (R2/D4)
- [x] Delete `changed-lines-result`, `benign-mode-re` and the
      `babashka.process` require from core.clj; keep private `one-line`
- [x] Check: grep confirms no git spawn-options construction in src/ outside
      `run-git` (AC1/AC5); any test broken by the deletions is adjusted
      minimally now, finished in slice 3

## Slice 3: test migration and new named cases

- [x] Extend `fx/with-git-diff-shim` consumers — DONE already (TD-07: argv
      recorded as `{:opts opts :argv argv}` in `*git-diff-shim-calls*`; see
      git_fixtures.clj); verify existing consumers unaffected
- [x] Migrate the newline-in-path one-line error test into git_test.clj:
      call `git/changed-lines-by-sha`, force failure via the shim reading
      argv, assert fired exactly once, one line, pr-str path, collapsed
      stderr (R5, D5 item 1)
- [x] Migrate remaining private-var-referencing / unit-level forced-failure
      coverage from core_test into git_test; retain behaviour-level pins on
      `core/diff-revision-range` (D5 items 1, 4); keep the C-locale pin in
      core_test untouched (D5 item 3)
- [x] Add R5a: mode change combined with content changes reports real line
      ranges — not `{:lines []}`, not an error (AC3)
- [x] Add R5b: filename with `*`/`?` or leading `:` matched literally; only
      that file's ranges returned, using the shim's argv recording where a
      forced path is involved (AC3)
- [x] Check: both suites green; every forced-failure test asserts its shim
      fired; union of coverage across core_test + git_test is a superset of
      today's (AC2)

## Slice 4: final verification sweep

- [x] `bb fmt check`, `bb lint`, `clj -M:test`, `bb test` all succeed; fix
      any drift from the move (AC4); record counts in implementation.md
- [x] Grep sweep: no stale `changed-lines-result` references in src/; doc
      strings current

## Review advisory batch (2026-12-16)

- [x] TTR-01 — add unit-level pins for changed-lines-by-sha guard-widening
      error paths (NUL-byte repo path, non-existent directory): two deftests
      in git_test.clj asserting non-nil :error with no throw; no production
      changes
- [x] TS-1 — rewrite the R5a mode+content test to use
      fx/create-two-commit-fixture! ([thunk false] self-staging form), all
      assertions preserved
- [x] CS-01 — extend the structdelta.git ns docstring to mention changed
      line range reporting
- [x] RTD-01 — add changed-lines-by-sha to the git-support bullet in
      mementum/state.md (bullet only; wider state.md staleness out of scope)

Excluded from this batch: M-01 (R01/CS-03 redundant `(str out)`), CS-02
(one-line comment drift) — both mechanical class, never authorise work.
Test-shaper `?` metacharacter note and R5b pathspec-value gap rejected by
the reviewing report; not findings.