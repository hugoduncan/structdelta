# Plan: Top-level structural comparison

## Approach

One pure function, `structdelta.core/compare-top-level-forms`, in the
existing (currently empty) `structdelta.core` namespace. Tests go in
the existing `test/structdelta/core_test.clj`, run via the existing
`structdelta.test-runner`. No new namespaces, so no new alias
decisions.

Implementation order: two slices. Slice 1 builds the parse-and-extract
foundation and proves it with tests. Slice 2 adds the multiset
difference and the full acceptance-criteria test suite on top of it.

## Slice 1: Parse and extract top-level forms

Internal helper functions in `structdelta.core` (private, not part of
the public interface):

- `parse-root`: parse a source string with
  `rewrite-clj.parser/parse-string`; return either the parsed root or
  an error value. Implements D6 (no evaluation) and R7 groundwork.
- `top-level-forms`: from a parsed root, take `zip/children`, filter
  out nodes where `(node/whitespace? n)` or `(node/comment? n)`, and
  convert each kept node with `zip/of`. Implements Algorithm step 2
  and D5; this is what makes R3 hold.

Steps:

1. Add the two helpers to `structdelta.core`. Requires: nothing.
   Check: namespace loads (`clj -M:dev` REPL or test run).
2. Add unit tests for extraction: whitespace-only source yields zero
   forms; comment-only source yields zero forms; a source with mixed
   whitespace/comments/forms yields only the form values. Implements
   R3 groundwork. Check: `clj -M:test` passes.

Decisions implemented: D1 (namespace), D5 (`zip/of`, fallback
`node/sexp` if a construct is not representable), D6 (no evaluation).

Edge cases for tests: empty string; whitespace-only; comment-only;
multiple forms with interleaved comments and blank lines; reader-level
constructs (tagged literal, reader conditional) — see Slice 2's
no-evaluation test.

Acceptance criteria unblocked: "Empty source valid" groundwork, R3
groundwork.

## Slice 2: Multiset difference and public function

1. Add `compare-top-level-forms` implementing Algorithm steps 1–4:
   parse `before` (short-circuit on failure), then `after`; extract
   forms; frequency-count each side; compute excess occurrences in
   source order for `:added` and `:removed`. Implements D2, D3, D4.
   Requires: Slice 1 helpers. Check: manual REPL check against the
   requirements example.
2. Add the full acceptance-criteria test suite to
   `structdelta.core-test`, one test per row of the requirements
   table plus the three additional criteria (EDN-compatibility, no
   evaluation, determinism). Requires: step 1. Check:
   `clj -M:test` green.

Decisions implemented: D2 (`{:added [...] :removed [...]}` /
`{:error msg}`, disjoint shapes), D3 (source order), D4 (frequency
counting, structural equality).

Edge cases for tests:

- Identical source → empty vectors on both sides.
- Whitespace-only change and comment-only change → no changes.
- Added form; removed form; modified form (one removal + one addition).
- Duplicate form added once → exactly one addition.
- Empty vs empty; empty vs non-empty; non-empty vs empty.
- Invalid `before` → `{:error ...}` naming `before`; invalid `after`
  (valid `before`) → error naming `after`; both invalid → the `before`
  error only (first-input-wins, per design).
- Reader-level constructs (no evaluation): source containing a tagged
  literal (`#foo {:x 1}`) and a reader conditional (`#?(:clj 1 :cljs 2)`)
  parses successfully and compares without any read/eval side effect.
  "No evaluation" is demonstrated by: the comparison succeeds on such
  source (a pipeline that evaluated would fail or trigger user tag
  readers), and no user-defined tag reader is registered — if the
  implementation called `read-string`/`eval`, parsing the tagged literal
  would throw. The test asserts a successful result map, not an error.
- EDN compatibility (R6): for a representative result containing forms
  with tagged literals, assert `(edn/read-string (pr-str result))`
  round-trips to an `=` value.
- Determinism: two calls with equal inputs return `=` results.

Acceptance criteria unblocked: all nine table rows plus the three
additional criteria.

## Verification

Run `clj -M:test` after each slice; final check is a green suite
covering every acceptance criterion. After Slice 2, also run `bb test`
to exercise the Babashka compatibility constraint (`bb.edn` already
provides a `test` task); record the outcome in implementation.md.

## Decisions

Inherited from design (no new project decisions): D1–D6. Task-execution
decisions: none beyond the two-slice ordering above; recorded in
task-decisions.md only if execution changes something.