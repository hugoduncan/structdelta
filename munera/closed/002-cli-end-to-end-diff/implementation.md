- no ambiguity review feedback
- Plan review follow-ups applied: `bb test` now runs after Slice 1 (shared runner), and `bb fmt check` + `bb lint` added to final verification. Gates live in bb.edn (`fmt` shells out to cljfmt, `lint` to clj-kondo).
- Second plan review (against current source): plan is consistent with the
  design and codebase. One wording fix needed: `structdelta.test-runner` has
  no `run-tests` function; `-main` calls `clojure.test/run-tests` inline, so
  registering `cli-test` means adding `'structdelta.cli-test` to that call.
  Tracked in design-steps.md.

- Plan-review follow-up applied: test-runner registration wording
  corrected in plan.md (Slice 1 step 3) and steps.md. Registration =
  require `[structdelta.cli-test]` + add `'structdelta.cli-test` to the
  `t/run-tests` call inside `structdelta.test-runner/-main`
  (`test/structdelta/test_runner.clj`); there is no `run-tests`
  function in that namespace. design-steps.md item marked done; all
  follow-ups now complete.

- Plan review (third pass, against current source): plan matches the
  codebase. `src/structdelta/cli.clj` is still the placeholder;
  `bb.edn` has no `diff` task and its `:requires` only loads
  `structdelta.test-runner`; `test/structdelta/test_runner.clj` runs
  only `'structdelta.core-test` via an inline `t/run-tests` call in
  `-main`. Core parse errors are already prefixed with the input name
  (`"before: ..."` / `"after: ..."`) by `parse-or-error`, so design
  step 3's stderr message needs no extra naming logic. Last open
  design-steps.md item (stale README Maturity section) resolved:
  decision recorded in task-decisions.md — update Maturity wording as
  part of R7; plan.md and steps.md updated. All follow-ups complete.

- Slice 1 complete: `run`/`-main` verified via CLI invocations (success,
  no args, missing file, directory, parse error all behave per design).
  Added `test/structdelta/cli_test.clj` (9 tests) and registered it in
  `structdelta.test-runner`. `clj -M:test` and `bb test` green (29
  tests); `bb fmt check` and `bb lint` clean. Tests assert stderr
  substrings, not exact wording, per design assumption.

- Slice 2 complete: added `diff` task to `bb.edn` (requires extended
  with `[structdelta.cli]`; body applies `-main`). Verified:
  - `bb diff` no args → exit 1, usage on stderr; `bb test` green (29
    tests).
  - Requirements example under both runtimes → identical stdout
    `{:added [(def bar 2)], :removed []}`, exit 0.
  - Missing-file case under both runtimes → exit 1, empty stdout,
    stderr `structdelta: <path>: not a readable file`.
  - README: added Usage section (bb diff + Clojure invocation, output
    and failure behaviour); Maturity updated per task-decisions.md;
    `bb test`/`bb install` docs untouched.
  - `bb fmt check` and `bb lint` clean.

- Implementation review: no actionable issues found. All acceptance criteria covered by tests or manual verification. Code is clean, correct, and matches design. Tests pass under both runtimes; fmt and lint clean.

- Test review: no actionable issues found. Tests are well-formed, cover all observable behaviours from the design, inject state (not behaviour), have no mocks/stubs, and follow testing guidelines.

- Implementation review (second pass): no new actionable issues. Coverage, consistency, simplification, and correctness all verified against requirements and design.

- Test-shaper review: 1 follow-up step added (assertion style inconsistency).

- Addressed test-shaper follow-up: replaced `.contains` with `str/includes?` in `directory-as-path` test for assertion-style consistency. Tests, fmt, lint all green.

- Docs review: 1 follow-up step added (stale `docs/requirements.md` scope note).

- Addressed docs-review follow-up: updated `docs/requirements.md` "Current scope note" to reflect delivered functionality (library comparison + CLI) instead of claiming no functionality is implemented. Tests, fmt, lint all green.

- Docs review (second pass): no new actionable issues. README, docs/, and systura entity docs are accurate and consistent with the implementation.

- Code-shaper review: 1 follow-up step added (simplify `run` nesting via `fail` helper).

- Addressed code-shaper follow-up: extracted `fail` helper to reduce nesting depth in `run`. Each error branch now calls `(fail err msg)` instead of repeating the print-and-return pattern. Tests, fmt, lint all green.

- Code-shaper review (second pass): 1 follow-up step added (rename `fail` to `fail!` for naming consistency).

- Addressed code-shaper second-pass follow-up: renamed `fail` to `fail!` in `cli.clj` (definition + 4 call sites) for naming consistency with `print-line!`. Tests, fmt, lint all green.
