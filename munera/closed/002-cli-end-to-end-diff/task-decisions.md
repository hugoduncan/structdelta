# Task decisions: task 002

Internal execution decisions for this task. Created during design;
revised during execution if needed.

## Design decisions

- CLI logic lives in `structdelta.cli/run`, which takes args and both
  output streams as data and returns an exit status (0 or 1). `-main`
  is a thin wrapper: `(System/exit (run *command-line-args* *out*
  *err*))`. This makes all acceptance cases testable in-process.
- Exit statuses are 0 (success) or 1 (any failure); fine-grained codes
  are out of scope per requirements.
- File reading: regular-file pre-check via `java.io.File/.isFile`
  (covers missing path and directory deterministically), then `slurp`
  inside `try/catch` for remaining IO errors.
- Success output is `(pr-str result)` plus newline; the core result map
  is printed unreshaped. Determinism comes from source-order vectors
  (task 001) and stable two-key map print order in both runtimes.
- Error messages: one line, format `structdelta: <detail>`, to stderr
  only. Tests assert on path/core-message content, not exact wording.
- Babashka wiring: a `diff` task in `bb.edn` whose `:requires` adds
  `[structdelta.cli]`; the task body is `(apply structdelta.cli/-main
  *command-line-args*)`. No logic in bb.edn.
- Tests: new `test/structdelta/cli_test.clj` calling `run` with temp
  files and `StringWriter`s; registered in `structdelta.test-runner`.
  No process spawning in tests.

## Plan decisions

- Two slices: (1) `run` + `-main` + full in-process test suite;
  (2) `bb.edn` wiring, both-runtimes manual verification, README.
- Test namespace required as `[structdelta.cli-test]`, matching the
  existing `[structdelta.core-test]` convention; no alias needed.
- Plan-review follow-up applied: README Maturity section. The current
  README says "Scaffolding stage only... The tool is not usable for
  diffing", which becomes false once `bb diff` ships. Decision: update
  the Maturity wording as part of R7 (documentation accuracy, not scope
  creep) — preferred over deferring a known-false statement. Plan Slice
  2 step 3 and steps.md updated; implementation must follow.
