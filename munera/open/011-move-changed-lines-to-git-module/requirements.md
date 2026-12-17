# Requirements: Move changed-lines querying to the git module

## Purpose

All read-only git queries live in `structdelta.git` (revision resolution,
repository checks, shallow checkout, changed-file listing). One query does
not: `changed-lines-result`, which runs `git diff -U0` for one path and
parses hunk headers, sits as a private function in `structdelta.core`.

Move it to `structdelta.git` alongside the other git operations. Task 006
invoked git directly from `core` because `run-git` was private; that design
noted an alternative of putting this helper in `structdelta.git`, and its
project-decisions flagged the duplication for promotion "if a second consumer
appears". This task is that cleanup: it removes duplicated git-invocation
code (spawn options, environment hygiene, output trimming) instead of
extending it.

## Context

- `changed-lines-result` in `src/structdelta/core.clj` runs
  `git diff -U0 <sha-a> <sha-b> -- :(literal)<path>` via
  `babashka.process/shell`, with its own copy of the environment hygiene
  that `structdelta.git/run-git` already owns (GIT_CONFIG_* cleared, C
  locale forced, trimmed output, `:continue true`). Task 006 decision D4
  accepted this duplication as a stopgap.
- The one caller is `analyse-non-clojure-entry` in the same namespace; the
  result feeds the `:lines` key of delta-report entries for non-Clojure
  files.
- Behaviour is pinned by tests in `test/structdelta/core_test.clj`,
  including a newline-in-path error test that rebinds
  `babashka.process/shell`. The test seam uses private-var references.
- Project constraints (task 004 decisions): dual runtime (JVM Clojure and
  Babashka), `babashka.fs`/`babashka.process` for process and filesystem
  work.
- Memories that constrain this code: `:(literal)` pathspec prefixing is
  required for repo-controlled paths; the C locale must be forced when git
  output feeds text classifiers.

## Requirements

- R1. After the task, querying changed line ranges of one path between two
  commits is provided by `structdelta.git`, not by `structdelta.core`.
  The public shape (name, parameters, result map) is a design decision.
- R2. The behaviour of `diff-revision-range` is unchanged: same delta
  reports for the same inputs, including all edge cases the current tests
  pin (binary files error, mode-only changes report no ranges, empty-file
  add/delete reports no ranges, one-line errors, `:(literal)` pathspec
  handling).
- R3. The moved code reuses the existing git invocation infrastructure in
  `structdelta.git` (currently the private `run-git`) rather than keeping a
  second copy of spawn options and environment hygiene. If the C locale
  forcing must differ from the shared helper's defaults, that divergence is
  a design decision to record, not a silent fork.
- R4. Expected failures still never throw: git failure and unparsable diff
  output surface as `{:error msg}` maps with the same one-line guarantee
  (path quoted via `pr-str`, newlines collapsed).
- R5. Tests cover the moved capability at its new home, including the
  forced-failure error tests currently in `core_test.clj`. No test may pass
  vacuously: a forced-failure test must assert that its shim fired.
- R6. The implementation works unchanged under both Clojure and Babashka.

## Failure semantics

- Objective failure (the moved code changes delta-report output) is a task
  failure, caught by the existing behaviour tests plus any new tests.
- Contract failures of the underlying query (git error, unparsable output)
  keep their current per-file isolation: one bad path must not abort the
  range; the entry carries `{:error msg}` under `:lines` exactly as today.

## Domain and range

- Input: repository directory path (string), two already-resolved commit
  SHAs, one repo-controlled path string. Cardinality unchanged: one query
  per non-Clojure changed file.
- Output: `{:lines [...]}` of hunk-range records or `{:error msg}`, same as
  today. All values are realised in full; nothing is streamed.

## Competing requirements and trade-offs

- R3 (reuse) versus stability of the private `run-git` helper: exposing or
  restructuring `run-git` touches shipped, tested code. The design must keep
  R2 (behaviour unchanged) as the stronger requirement.
- Module cohesion (R1) versus test-seam churn (R5): tests referencing the
  old private var and rebinding `babashka.process/shell` will move or be
  rewritten; coverage of the pinned behaviours must not shrink.

## Existing requirements and decisions that constrain the task

- Task 004 (babashka.fs / babashka.process, dual runtime): affects R6. Any
  invocation code must stay within these libraries.
- Task 006 design and D4: accepted the direct-git duplication in core as a
  stopgap; this task discharges it. The `:(literal)` pathspec rule (D15) and
  C-locale rule (D24) are behavioural requirements the moved code keeps.
- Task 010 D5/PD-02 (unknown status carry-through): not in scope here, but
  the `:lines` consumer (`analyse-non-clojure-entry`) handles those entries;
  R2 covers them by unchanged behaviour.
- Systura D-04 (git as revision source) and SD-core-interface boundary: the
  core interface's contract is input/output values, not which internal
  module runs git; moving the query does not change that entity's boundary.

## Maturity and criticality

structdelta is an early-stage personal tool. Consequence of failure: a
wrong delta report is visible to users as incorrect output, so R2 (unchanged
behaviour) matters more than any internal tidiness gain. No safety or data
integrity concerns; no approval gates beyond the normal review flow.

## Scope and exclusions

In scope:

- Moving the changed-lines query out of `structdelta.core` into
  `structdelta.git`, reusing the git invocation infrastructure.
- Updating the single caller, moving/adapting its tests, keeping both
  runtime test suites green.

Not in scope (separate tasks):

- Any change to delta-report structure or public API shape (deferred
  design decisions in docs/architecture.md).
- Revisiting how non-Clojure files are analysed overall (for example,
  batch querying instead of one git call per file).
- CLI or text-renderer changes.

## Acceptance criteria

- AC1. No code in `structdelta.core` spawns a git process; the changed-lines
  capability is provided by `structdelta.git`.
- AC2. All existing tests pass unchanged except where they reference moved
  private vars; behaviour tests for changed-line edge cases (binary, mode
  change, empty file, error one-lining) still exist and pass at the new
  home or via the public entry point.
- AC3. `bb fmt check`, `bb lint`, `clj -M:test`, and `bb test` all succeed.
- AC4. The spawn-options duplication is gone: exactly one place in the
  codebase constructs git invocations (R3), or any necessary divergence is
  recorded as a design decision.