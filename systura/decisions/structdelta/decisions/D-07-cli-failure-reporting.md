# D-07 CLI failure reporting and exit status

Revision: 1

**Subject:** Command-line failure reporting and process exit status for structdelta.

**Model:** structdelta

**Alternatives:** Full stack traces on failure; fine-grained exit codes per failure class; structured diagnostics emitted on standard output; relying on platform-specific read exceptions to detect unreadable paths.

**Chosen alternative:** Exactly one line on standard error prefixed `structdelta:`, nothing on standard output, and exit status 0 (success) or 1 (any failure) only. Non-regular file paths are rejected deterministically before reading, so missing-path and directory failures do not depend on platform exception behaviour.

**Rationale:** Failures at the command line are expected user errors with low consequence, so the simplest handling is justified; stack traces add noise without value. Exit-status granularity of zero/non-zero is fixed by the task requirements scope (munera/closed/002-cli-end-to-end-diff/requirements.md R4), and fine-grained codes were explicitly deferred. The deterministic regular-file pre-check makes the directory failure case reliable across Clojure and Babashka platforms.

**Consequences:** Expected: a simple, runtime-independent contract; standard output carries the diff if and only if exit status is 0, keeping output composable. Limits: no machine-readable error diagnostics yet; when versioned EDN diagnostics become required (R-06), this contract may need revision. Observed: both runtimes verified to produce identical failure behaviour for missing-file and usage cases (munera/closed/002-cli-end-to-end-diff/implementation.md, Slice 2).

## Evidence

- munera/closed/002-cli-end-to-end-diff/design.md, decisions D2 (exit status 0/1 only) and D5 (one stderr line prefixed `structdelta:`); task-decisions.md design decisions.
- Commit 62dff00 (requirements, design, and decisions recorded); commit 1f81c3e (`run`/`fail!` implementation with `.isFile` pre-check and `structdelta:` prefix in src/structdelta/cli.clj).