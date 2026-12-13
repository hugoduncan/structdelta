# Requirements: Structured diff for a revision range

## Purpose

Give structdelta one core function that takes a diff range (a local
repository plus two revisions) and returns the structured diff for
that range. It composes the capabilities built by earlier tasks:
the changed-file list (`structdelta.core/changed-files-between`,
task 005), shallow checkouts of each revision
(`structdelta.git/checkout-revision`, task 003), and the top-level
structural comparison (`structdelta.core/compare-top-level-forms`,
task 001). This is the step that turns "which files changed" into
"what structurally changed".

## Context

- `changed-files-between` returns entries with statuses `:added`,
  `:modified`, `:deleted`, and `:renamed`. A modified or renamed
  entry has content on both sides; an added or deleted entry has
  content on one side only.
- The user decisions for this task (2026-12-13):
  - All changed files appear in the result, whatever their type.
    Clojure source files (`.clj`, `.cljc`, `.cljs`) get a structural
    diff; every other file gets reported line ranges instead of
    parsed forms.
  - No content diffing at all: no added/removed line text, no word
    diffs. The output is the result of the existing diff
    functionality (top-level form comparison) plus line-range
    summaries for non-Clojure files.
  - This is an exploratory analysis tool; failure consequences are
    low.

## Requirements

- R1. Provide one public function in `structdelta.core`. It accepts:
  - a path to a local git repository directory, and
  - two revision strings (the diff range), plus a destination for the
    temporary checkout directories (an existing project decision may
    fix how this is supplied; see ambiguities).
  It returns the structured diff across that range.
- R2. The changed-file list comes from `changed-files-between`.
  Revision resolution rules are reused unchanged: full 40-hex SHA,
  tag name, or branch name only. Abbreviated SHAs and expressions
  are rejected in the existing style. This task must not silently
  widen accepted revision syntax.
- R3. File contents come from shallow checkouts of the two revisions
  via `checkout-revision`. Checkout directories must be cleaned up
  when the function returns, including on failure paths where a
  checkout was created (accepted limitation: an abnormal termination
  may leave stray directories).
- R4. For each changed Clojure file (extension `.clj`, `.cljc`, or
  `.cljs`) with content on both sides, the entry carries the result
  of `compare-top-level-forms` applied to the before and after
  contents: `{:added [...] :removed [...]}`, or the parse-error map
  for unparseable input. One-sided Clojure files (added/deleted) are
  compared against empty content, so all forms report as added or
  removed; renamed Clojure files use their from/to paths.
- R5. For each changed non-Clojure file, the entry reports line
  ranges for the changed regions only. No line text and no parsed
  forms appear in such entries. The line ranges are provided by git
  (e.g. hunk headers from `git diff -U0`, or counts via `--numstat`),
  not computed by this implementation; so the implementation never
  decodes file content for these files, and encoding/binary handling
  stays git's concern. The exact shape of a line-range report
  (per-side ranges, or range pairs) is a design decision.
- R6. Expected errors never throw. On failure the function returns an
  `{:error msg}` map matching the existing convention. A parse error
  or per-file failure must not abort the whole range; it is recorded
  in that file's entry (design decides the exact key). Unparseable
  Clojure input still follows R4's parse-error result.
- R7. On success the return value is EDN-serialisable Clojure data,
  deterministic for the same inputs (entries in a stable order), and
  covers every file in the changed list exactly once.
- R8. The implementation works unchanged under both Clojure and
  Babashka, and uses `babashka.fs` / `babashka.process` (existing
  project constraint).

## Domain and range

- Input domain: a local git repository directory path; two revision
  strings resolvable per R2; a checkout destination per R1.
- Output range: on success, one value containing exactly the changed
  files of the range, each with either structural-diff data (R4),
  line-range data (R5), or an error record (R6). On failure,
  `{:error msg}`.

## Constraints from the wider project

- Revision resolution rules of `structdelta.git` (task 003 design):
  affects R2 — reuse, never fork.
- Babashka compatibility and `babashka.fs`/`babashka.process` usage
  (task 004 decision): affects R8.
- `compare-top-level-forms` conventions (task 001): error maps are
  `{:error msg}`; the function never evaluates source. Affects R4:
  unparseable files produce that shape inside an entry, not a thrown
  exception.
- `structdelta.core` vs `structdelta.cli` separation
  (docs/architecture.md): no CLI surface in this task.
- EDN as the external data representation: affects R7.

## Scope and exclusions

In scope:

- One public function in `structdelta.core` returning the structured
  diff for a revision range, with tests.

Not in scope (separate tasks):

- Any CLI command or output rendering for this capability.
- Content-level diffing of any kind (line text, word diffs). Explicit
  user decision; do not add it here.
- Deep (form-nested) structural comparison; only top-level forms.
- Filtering by path, extension, or status; binary-file detection.
- Performance tuning for large repositories.

## Criticality and maturity

Low criticality: exploratory analysis tool. A wrong result misleads a
reader but damages nothing; the function is re-runnable. Maturity
expectation: early, correct utility with good tests; not optimised.

## Causes of complexity

Inherent:

- Four change statuses meeting three input types (Clojure-with-two-
  sides, Clojure-one-side, non-Clojure) produce a per-entry shape
  matrix that must stay simple.
- Line ranges come from git's own diff machinery, so encoding and
  binary-content handling are git's concern; the residual risk is
  only parsing git's output reliably (e.g. paths with spaces, rename
  pairings).
- Checkout lifecycle: two temporary directories per call, cleanup on
  all return paths.

Incidental:

- Keeping determinism while combining sorted file lists with
  per-entry processing.
- Avoiding duplicated revision-resolution or error-guard logic that
  already lives in `structdelta.git`.

## Ambiguities noted

- Checkout destination supply is not fixed by these requirements: the
  caller may pass a directory, or the function may create temporary
  directories itself (babashka.fs supports temp dirs; cleanup then
  becomes mandatory). Design decides; R3 and R7 hold either way.
- Whether a line-range report for non-Clojure files should also cover
  renamed non-Clojure files as from-side/to-side pairs, or reuse the
  to-path only, is a design decision consistent with R5.
- Empty range (no changed files) must return an empty success result,
  not an error; design may choose the exact shape.

## Minimal-requirements challenge

- Is `changed-files-between` itself needed in the public API once
  this function exists? Yes — it stays as the lower-level listing
  used here and by other consumers; no removal in this task.
- Could R5 be dropped (report non-Clojure files status-only) for a
  smaller first step? Possible, but the user explicitly chose line
  ranges; recorded decision, not challenged further.
- Does "the diff range" imply more than two revisions? No — exactly
  two endpoints, matching `changed-files-between`.

## Acceptance criteria

Each criterion names the requirement(s) it verifies. Tests use a
fixture git repository built by the tests themselves.

- AC1 (R1, R2, R4): Given a fixture repository whose second commit
  modifies one `.clj` file by adding and removing a top-level form,
  calling the function on the two commits returns that file with the
  exact `:added`/`:removed` form lists produced by
  `compare-top-level-forms`. Verifies composition of listing,
  checkout, and structural comparison.
- AC2 (R4): Added and deleted `.clj` files report all forms as added
  or removed respectively; a renamed `.clj` file is diffed using its
  from/to paths. Verifies one-sided handling per the user decision.
- AC3 (R5): A changed non-Clojure file (e.g. `.md` or `.txt`) yields
  an entry with line ranges and no content text; no parsed forms
  appear anywhere in its entry. Verifies the type split.
- AC4 (R6): A range containing one unparseable `.clj` file still
  returns entries for all other files, with the parse error recorded
  in the offending entry. Verifies per-file error isolation and the
  never-throws rule for expected failures.
- AC5 (R3, R7): After a successful call and after a failed call that
  performed checkouts, no checkout directory created by the function
  remains on disk. Verifies cleanup.
- AC6 (R2): An abbreviated SHA or unknown revision as either endpoint
  returns `{:error ...}` in the existing style; tag and branch names
  resolve. Verifies reuse of resolution rules.
- AC7 (R7, R8): The result is deterministic across two identical
  calls, EDN-serialisable with `pr-str`, and the test suite passes
  unchanged under both `clj` and `bb`.