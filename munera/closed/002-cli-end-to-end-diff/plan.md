# Plan: CLI end-to-end diff of two Clojure files

## Approach

Replace the placeholder `structdelta.cli/-main` with a working entry
point built on one new function, `run`, in the same namespace. Tests go
in a new `test/structdelta/cli_test.clj`, registered in the existing
`structdelta.test-runner`. The Babashka wiring is a `diff` task in
`bb.edn` that calls the same `-main`. No new namespaces beyond the test
namespace, so the only alias decision is for it: require it as
`[structdelta.cli-test]` (matching the existing `[structdelta.core-test]`
convention; no alias needed).

Implementation order: two slices. Slice 1 builds `run` and `-main` and
proves them with the full in-process test suite. Slice 2 wires Babashka,
verifies both runtimes end to end, and updates the README.

## Slice 1: CLI implementation and tests

Steps:

1. Implement `structdelta.cli/run` per design Interface steps 1–4:
   argument count check; regular-file pre-check (`java.io.File/.isFile`)
   plus `slurp` in `try/catch` per path, before then after; delegate to
   `structdelta.core/compare-top-level-forms`; on success print
   `(pr-str result)` + newline to `out`, return 0; on any failure print
   one `structdelta: <detail>` line to `err`, return 1. Implements D1,
   D2, D3, D4, D5 and the design invariants (`run` is total; stdout iff
   status 0). Requires: nothing (core comparison already exists).
   Check: namespace loads; quick REPL call of `run` with a temp file
   pair returns 0 and prints the expected map.
2. Replace the placeholder `-main` with
   `(System/exit (run *command-line-args* *out* *err*))`. Implements D1,
   D2. Requires: step 1. Check: `clojure -M -m structdelta.cli` with no
   args prints a usage line to stderr and exits non-zero; with two valid
   files prints the diff and exits 0.
3. Add `test/structdelta/cli_test.clj` and register it in
   `structdelta.test-runner`: require `[structdelta.cli-test]` and add
   `'structdelta.cli-test` to the existing `t/run-tests` call (the
   runner has no `run-tests` function; `-main` calls
   `clojure.test/run-tests` inline). Tests use
   temp files/dirs and `StringWriter`s, calling `run` directly (D1, D7).
   One test per acceptance row; see edge cases below. Requires: step 1.
   Check: `clj -M:test` green; `bb test` also green (the runner is
   shared with the Babashka task, so an early check catches
   registration breakage).

Decisions implemented: D1 (`run`/`-main` split), D2 (0/1 statuses,
`System/exit`), D3 (`.isFile` pre-check + `try/catch`), D4 (unreshaped
`pr-str` output), D5 (one-line `structdelta:` stderr messages), D7
(in-process tests).

Edge cases for unit tests:

- Success paths: one added form; one removed form; identical files
  (empty `:added`/`:removed`); assert exact stdout content is the
  `pr-str` of the expected map plus newline, and status 0.
- Argument count: 0, 1, and 3 arguments → status 1, empty stdout, one
  stderr line.
- Missing path (before and after positions) → status 1, stderr names
  the path.
- Directory as a path → status 1, stderr names the path (deterministic
  via `.isFile`, D3).
- Invalid Clojure in `before` → status 1, stderr contains the core
  error message naming `before`; invalid `after` → same for `after`.
- No evaluation: a file whose top-level form is
  `(throw (Exception. "boom"))` diffs successfully with status 0 —
  evaluation would throw, parsing does not.
- Determinism: two `run` calls with the same inputs produce identical
  stdout strings.
- Assertion style per design assumption: assert stderr contains the
  path or core message substring, not exact wording.

Acceptance criteria unblocked: all nine test-marked table rows except
the `bb diff` MV row; both additional criteria (determinism MV via the
double-call test plus manual check; no-evaluation test).

## Slice 2: Babashka wiring, end-to-end verification, README

Steps:

1. Add the `diff` task to `bb.edn`: extend the existing task
   `:requires` with `[structdelta.cli]` and add
   `diff {:doc "Diff two Clojure files: bb diff <before> <after>" :task (apply structdelta.cli/-main *command-line-args*)}`.
   Implements D6, R5. Requires: Slice 1 step 2. Check: `bb diff` with no
   args prints usage and exits non-zero; `bb test` still green.
2. Manual verification from the repo root (R5, R6): run the requirements
   example under both `bb diff before.clj after.clj` and
   `clojure -M -m structdelta.cli before.clj after.clj`; confirm
   byte-identical stdout, exit 0; also confirm a failure case exits
   non-zero under both. Record outcomes in implementation.md.
3. Update README: add a "Usage" section documenting
   `bb diff <before> <after>` — EDN map with `:added`/`:removed` on
   stdout, exit 0; on failure one error line on stderr and non-zero
   exit. Also document the Clojure invocation
   (`clojure -M -m structdelta.cli ...`). Leave the existing `bb test`
   and `bb install` documentation unchanged (R7). Also update the
   Maturity section, which currently claims "The tool is not usable for
   diffing" and would be false after this task; replace it with wording
   that reflects the delivered file-level `bb diff` command while noting
   that Git revision input remains future work (recorded in
   task-decisions.md). Requires: step 2 confirms behaviour. Check:
   re-read README against R7 wording; confirm no other sections changed.

Decisions implemented: D6 (task calls shared `-main`; no logic in
bb.edn), R7 (README scope).

Edge cases: none new — Slice 2 adds no unit-testable logic; the MV
checks cover it.

Acceptance criteria unblocked: `bb diff` MV row (R5, R6); README MV row
(R7).

## Verification

- After each slice: `clj -M:test` green; `bb test` green after both
  slices (Slice 1 modifies the shared test runner, so it is checked
  early).
- Formatting and lint gates on the new files
  (`src/structdelta/cli.clj`, `test/structdelta/cli_test.clj`):
  `bb fmt check` and `bb lint` green in the final verification pass.
- Final manual pass: requirements example under both runtimes produces
  identical output and exit 0; one failure case (e.g. missing file)
  exits non-zero with stderr-only output under both runtimes.
- Record verification outcomes in implementation.md.

## Decisions

Inherited from design: D1–D7 (no new project decisions). Task-execution
decisions: the two-slice ordering above and the test namespace name/
require convention (`structdelta.cli-test`, no alias); recorded in
task-decisions.md only if execution changes something.