# Requirements: Move changed-lines querying to the git module

## Purpose

All read-only git queries live in `structdelta.git` (revision resolution,
repository checks, shallow checkout, changed-file listing). One query does
not: `changed-lines-result`, which runs `git diff -U0` for one path and
parses hunk headers, sits as a private function in `structdelta.core`.

Move it to `structdelta.git` alongside the other git operations. Task 006
invoked git directly from `core` because `run-git` was private; its design
(`design.md`, "Line ranges for non-Clojure files") acknowledged the resulting
duplication as an "acknowledged duplication risk" and named exactly this move —
a small hunk-header helper in `structdelta.git` — as an alternative, noted but
not chosen. This task discharges that note (human owner decision option (a),
recorded in `requirements-questions.md`). The underlying invocation decision is
task 006's `task-decisions.md` D4 (per-file single-pathspec invocation shape;
linear cost accepted). Task 006 has no project-level record, so this task
creates none. This task is that cleanup: it removes duplicated
git-invocation code (spawn options and environment hygiene; `run-git`'s
shared helper also trims its output) instead of extending it.

## Context

- `changed-lines-result` in `src/structdelta/core.clj` runs
  `git diff -U0 <sha-a> <sha-b> -- :(literal)<path>` via
  `babashka.process/shell`, with its own copy of the environment hygiene
  that `structdelta.git/run-git` already owns (GIT_CONFIG_* cleared, C
  locale forced, `:continue true`). The two copies differ in one respect:
  `run-git` trims its output; `changed-lines-result` does not. This is an
  internal-only difference (raw stdout never leaves the function), so adopting
  `run-git`'s trimming is permitted under R2 and needs no divergence record.
  Task 006's design (`design.md`, "Line ranges for non-Clojure files") noted
  this duplication with the helper alternative "not chosen"; that note is the
  governing basis for this task (human owner decision, recorded in
  `requirements-questions.md`). Neither record uses the word "stopgap".
- The one caller is `analyse-non-clojure-entry` in the same namespace; the
  result feeds the `:lines` key of delta-report entries for non-Clojure
  files.
- Behaviour is pinned by tests in `test/structdelta/core_test.clj`,
  including a newline-in-path error test that rebinds
  `babashka.process/shell`. The test seam uses private-var references.
- Project constraints (Systura D-01, D-08): dual runtime (JVM Clojure and
  Babashka from one codebase), `babashka.fs`/`babashka.process` for process
  and filesystem work. Task 004 applied these; it recorded no new decisions.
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
  (path quoted via `pr-str`, newlines collapsed). This is a shape guarantee,
  not a byte-identical-text guarantee: R2 concerns parsed `{lines}`/`{:error}`
  values and delta-report output, so the exact error text for environment-level
  failures (e.g. a missing repository directory) is not pinned by R2 and may
  change when reusing `run-git`, provided it stays one-line and correctly shaped.
- R5. Tests cover the moved capability at its new home, including the
  forced-failure error tests currently in `core_test.clj`. No test may pass
  vacuously: a forced-failure test must assert that its shim fired. Two cases
  must be named explicitly in the new test set: (a) a mode change combined with
  content changes reports real line ranges (not empty, not an error); (b) a
  filename containing pathspec metacharacters (`*`, `?`) or starting with `:`
  is matched literally and returns only that file's ranges.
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

- Systura D-01 (dual runtime from one codebase) and D-08 (babashka.fs, with
  babashka.process for subprocesses): affect R6. Any invocation code must stay
  within these libraries. Task 004 applied D-01/D-08 without recording new
  project decisions; its `task-decisions.md` only verifies call presence per
  migration site.
- Task 006 design and plan: noted the direct-git duplication in core with the
  helper alternative "not chosen" (`design.md`); this task discharges that note
  (human owner decision option (a), recorded in `requirements-questions.md`).
  The earlier plan-step-9 framing ("promotion if a second consumer appears")
  mis-cited `task-decisions.md` and is not the basis for this task.
  D4 records the per-file invocation shape but not the duplication wording.
  The `:(literal)` pathspec rule (D15) and
  C-locale rule (D24) are behavioural requirements the moved code keeps.
  Human owner decision option (a), recorded and answered in
  `requirements-questions.md` (2026-12-16): the governing basis for this
  task is exclusively task 006's design note — the hunk-header helper
  alternative was "noted but not chosen"; no second consumer is required,
  and none exists. The promotion-trigger framing ("if a second consumer
  appears" / "promotion once revisited") and any "stopgap" wording were
  mis-citations: neither task 006's `design.md` nor its
  `task-decisions.md` uses the word, and decision D4 carries no
  duplication or promotion wording. These are removed from this task's
  requirements. The
  C locale is forced by `run-git`'s existing env map, so reuse satisfies the
  C-locale rule with no separate mechanism or dedicated new test; a *new*
  unit-level test asserting env contents would test `run-git`, not this task.
  The existing D24 pin test (`diff-revision-range-git-diff-runs-in-c-locale-
  succeeds`) is retained: it drives the public entry point through a
  record-only shim and stays green via `run-git`; deleting it would drop the
  fix for governing decision D24 and violate AC2's non-shrinking coverage.
- Rename handling: for a renamed non-Clojure file the moved capability must keep
  diffing the rename's `:to` (new) path, as today. This is a behaviour contract
  (diffing the wrong side of a rename yields silently wrong ranges), not an
  implementation detail; how the path parameter is named or shaped remains open
  under R1.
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
- AC3. The new test set at the moved capability's home names R5's
  obligations explicitly: a mode change combined with content changes reports
  real line ranges (R5a); a filename containing pathspec metacharacters or
  starting with `:` is matched literally (R5b); and every forced-failure test
  asserts its shim fired (no vacuous passes).
- AC4. `bb fmt check`, `bb lint`, `clj -M:test`, and `bb test` all succeed.
- AC5. The production-code (`src/`) spawn-options duplication is gone:
  within `src/`, exactly one place constructs git invocations with spawn
  options and environment hygiene (R3), or any necessary divergence is
  recorded as a design decision. Test fixtures are excluded: fixture
  helpers in `test/` construct their own git invocations deliberately, so
  the git-module tests do not become self-referential by building repos
  through the module under test. This AC targets R3's production-code
  duplication; it does not target fixtures or other test infrastructure.