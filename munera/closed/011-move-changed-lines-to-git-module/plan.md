# Plan: Move changed-lines querying to the git module

## Approach

Three slices, each keeping the full suite green: move the function into
`structdelta.git` on top of `run-git`, re-point the single core caller and
delete the moved code from core, then migrate and extend the tests at the new
home. The TD-07 fixture extension (argv recording in
`fx/with-git-diff-shim`) is already implemented, so slice 3 is pure test
migration plus two new named cases — no fixture work remains.

1. **New public function (D1/D2/D3).** Add `changed-lines-by-sha(repo-path
   sha-a sha-b path)` to `structdelta.git` after `changed-files-by-sha`. The
   invocation changes: one `run-git` call replaces the hand-built
   `process/shell` block, so the env map, `:(literal)` prefixing (moved into
   the run-args), trimming and never-throws behaviour all come from
   `run-git`; parsing (hunk regex, benign-mode branch, binary check) moves
   verbatim; a private `one-line` is duplicated into git.clj with core's
   existing cross-reference comment pattern (TD-05); the top-level
   `try/catch Exception` is kept for the parse-boundary guarantee. No
   repository pre-check (TD-06). Doc string carries the name-convention note
   (mirrors `changed-files-by-sha`; SHAs are already resolved).

2. **Core re-point and deletion (D4).** `analyse-non-clojure-entry` calls
   `(git/changed-lines-by-sha repo-path sha-a sha-b (entry-new-path entry))`;
   the `:lines`/`:error` mapping is unchanged. Delete from core:
   `changed-lines-result`, `benign-mode-re`, and the
   `[babashka.process :as process]` require. Core keeps its own private
   `one-line`. After this slice AC1 holds in `src/` (grep for git-spawning
   construction sites returns only `run-git`).

3. **Test migration at the new home (D5, R5).** In `git_test.clj`:
   - Migrate the newline-in-path one-line error test from core_test: call
     `git/changed-lines-by-sha` directly; use the extended
     `fx/with-git-diff-shim`, reading argv from `*git-diff-shim-calls*` to
     force the failure for the tricky pathspec only; assert the shim fired
     exactly once (R5, no vacuous passes).
   - Migrate the mode-change / empty-file-add-delete edge-case forced-failure
     coverage; keep behaviour-level pins on `core/diff-revision-range` where
     they already exercise the public entry point (D5 item 4).
   - Add R5a: mode change combined with content changes reports real line
     ranges — not `{:lines []}`, not an error.
   - Add R5b: a filename containing `*`/`?` or starting with `:` is matched
     literally; only that file's ranges are returned (pins the `:(literal)`
     prefix at unit level, reading argv from the shim recording).
   - Leave `diff-revision-range-git-diff-runs-in-c-locale-succeeds` in
     core_test untouched (D5 item 3: it pins D24 through the public entry
     point and stays green via `run-git`'s env map).
   - Remove from core_test only what references moved private vars or is
     superseded at the new home; the union of coverage across both files is
     a superset of today's (AC2/AC3).

Final verification (AC4): `bb fmt check`, `bb lint`, `clj -M:test`,
`bb test`. Both runtimes are re-checked after each slice.

Implementation order: slice 1 → slice 2 → slice 3 → final sweep. Slice 1 is
additive; slice 2 removes the old code so nothing calls it twice; slice 3
moves and extends the tests last, once the public surface exists.

## Slice 1: `changed-lines-by-sha` in structdelta.git

Steps:

1. Add a private `one-line` to git.clj (copy of core's; cross-reference
   comment mirroring the idiom already accepted there). Check: namespace
   compiles under both runtimes.
2. Add `changed-lines-by-sha` per D1/D2: doc string (public contract, SHAs
   pre-resolved, never throws); call
   `(run-git repo-path "diff" "-U0" sha-a sha-b "--" (str ":(literal)" path))`;
   keep the non-zero-exit error branch with today's text shape
   (`git diff failed for <pr-str path>: <one-line err>`); move hunk parsing,
   benign-mode branching and the binary check verbatim; keep the top-level
   `try/catch` returning a one-line `{:error msg}`. The moved comments carry
   over (D15 `:(literal)`, D24 locale-via-run-git, D16/D22 benign/binary
   branches), with env-hygiene prose replaced by a pointer to `run-git`.
   Check: git_test gains a happy-path pin — real repo fixture, one modified
   file, correct `{:lines [...]}` records including omitted-count default of
   1; existing git tests green.

## Slice 2: core call site and deletion

Steps:

1. Re-point `analyse-non-clojure-entry` at `git/changed-lines-by-sha`.
   Check: `core/diff-revision-range` integration tests still green (they
   exercise the public entry point, so this validates D4's "call site only"
   claim; R2 holds).
2. Delete `changed-lines-result`, `benign-mode-re` and the
   `babashka.process` require from core.clj; keep `one-line`. Check: grep
   confirms no `process/shell` or spawn-option map remains in src/ outside
   git.clj's `run-git` (AC5); full suite green under both runtimes except
   the tests that reference the moved private vars — those are updated in
   slice 3, so any interim redness is confined to them; if a referencing
   test breaks compilation, adjust it minimally now and finish its migration
   in slice 3.

## Slice 3: test migration and new named cases

Steps:

1. In git_test.clj, migrate the newline-in-path one-line error test per D5
   item 1: call `git/changed-lines-by-sha`, drive the forced failure through
   `fx/with-git-diff-shim` reading argv from `*git-diff-shim-calls*`, assert
   fired-exactly-once, one line, pr-str-wrapped path, collapsed stderr (R5).
2. Add R5a and R5b named tests per D5 item 2 (fixture: real repo with the
   required content; no shims needed for R5a's success case — use a
   mode-change-plus-content fixture; R5b asserts ranges only for the
   metacharacter path when sibling files match the glob pattern).
3. Move/retire superseded forced-failure and private-var-referencing tests
   in core_test.clj (D5 items 1, 4): behaviour-level pins stay where they
   cover the public entry point; unit-level ones move to git_test. Keep the
   C-locale pin in place (D5 item 3). Check: both suites green; every
   forced-failure test asserts its shim fired.

## Slice 4: final verification sweep

Steps:

1. Run `bb fmt check`, `bb lint`, `clj -M:test`, `bb test`; record counts in
   implementation.md (AC4). Fix any formatting/lint drift from the move.
2. Grep sweep: no stale references to `changed-lines-result` remain in
   src/; doc strings and namespace docs current (no user-facing doc changes
   expected — the public function is library API, README unaffected).

## Review — plan coverage of requirements and decisions

- AC1 (no git spawn in core; capability in git): slices 1–2.
- AC2 (tests pass except moved-var references; edge cases still covered at
  new home or via public entry point): slice 3 steps 1, 3 + retained pins.
- AC3 / R5a / R5b (named cases; no vacuous forced-failure tests): slice 3
  steps 1–2 and the fired-count assertions throughout.
- AC4 (fmt/lint/both test runners): slice 4 step 1.
- AC5 / R3 (single spawn-options construction in src/): slice 2 step 2 grep
  check; reuse of `run-git` per TD-04.
- D1/TD-03 (public shape `changed-lines-by-sha`, SHAs-only, unchanged result
  map): slice 1 step 2.
- D2/TD-04 (private `run-git` reuse; trimming and guard widening accepted as
  internal-only under R2/R4): slice 1 step 2, no compat shim (TD-07
  confirmation).
- D3/TD-05 (duplicated `one-line`): slice 1 step 1.
- D4: slice 2 step 1 (call site only; `entry-new-path` stays in core).
- D5 items 1–4: slice 3; TD-07 fixture extension already implemented
  (implementation.md), so argv-based tests need no fixture change.
- TD-06 (no repo pre-check): slice 1 step 2 — nothing added.
- Not covered by the plan: out-of-scope items per requirements ("batch
  querying", CLI/text-renderer changes) are excluded intentionally; the open
  question about future revision-input wrappers is noted in design.md and
  needs no action here.