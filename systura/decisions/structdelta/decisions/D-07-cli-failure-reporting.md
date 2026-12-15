# D-07 CLI failure reporting and exit status

Revision: 2

**Subject:** Command-line failure reporting and process exit status for structdelta.

**Model:** structdelta

**Alternatives:** Full stack traces on failure; fine-grained exit codes per failure class; structured diagnostics emitted on standard output; relying on platform exception behaviour for expected failures.

**Chosen alternative:** Exactly one line on standard error prefixed `structdelta:`, nothing on standard output, and exit status 0 (success) or 1 (any handled failure) only. Handled failures never surface as exceptions: wrong argument count and repository discovery are checked before delegating to the library, and revision-resolution failures come back as an `{:error msg}` value from `diff-revision-range` and are reported through that value. Unexpected internal errors may still throw.

**Rationale:** Failures at the command line are expected user errors with low consequence, so the simplest handling is justified; stack traces add noise without value. Exit-status granularity of zero/non-zero is fixed by the task requirements scope, and fine-grained codes were explicitly deferred. Task 007 replaced single-file mode with revision-range diffing: the former deterministic non-regular-file pre-check (`.isFile`) was removed with that mode; handled failures are now argument-count and repository/revision-resolution checks.

**Consequences:** Expected: a simple, runtime-independent contract; standard output carries the diff if and only if exit status is 0, keeping output composable. Limits: no machine-readable error diagnostics yet; when versioned EDN diagnostics become required, this contract may need revision. Observed: failure paths (argument count, non-repo cwd, bad ref) verified to produce one stderr line, empty stdout, and exit 1 (munera/closed/007-cli-revision-range-diff).

## Evidence

- munera/closed/002-cli-end-to-end-diff/design.md, decisions D2 (exit status 0/1 only) and D5 (one stderr line prefixed `structdelta:`); task-decisions.md design decisions.
- Commit 62dff00 (requirements, design, and decisions recorded); commit 1f81c3e (`run`/`fail!` implementation with `.isFile` pre-check and `structdelta:` prefix in src/structdelta/cli.clj).
- munera/closed/007-cli-revision-range-diff/requirements.md (R4) and implementation.md slice 1: single-file mode and its `.isFile` pre-check removed; revision-range CLI keeps the one-line stderr / empty stdout contract.