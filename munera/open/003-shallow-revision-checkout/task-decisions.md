# Task decisions: task 003

Internal execution decisions for this task. Created during design;
revised during execution if needed.

## Design decisions

- Namespace `structdelta.git`, public function `checkout-revision`.
  Private helper `run-git` wraps `babashka.process/shell` (with
  `:continue true`) with a uniform `{:exit :out :err}` return shape.
- Dependency: `babashka/process {:mvn/version "0.6.26"}` added to
  `deps.edn`. Built into Babashka; no `bb.edn` change. User-directed
  revision of the original ProcessBuilder design (which assumed
  babashka.process was unavailable under Clojure CLI — it is available
  as a Maven artifact, verified by spike).
- Error values (`{:error msg}`) for all expected failures; exceptions
  propagate only for unexpected infrastructure faults (missing git
  binary, OS-level IO failure). Consistent with task 001 convention.
- Strict revision validation: 40-hex regex for SHAs, `show-ref --verify
  --quiet` against `refs/tags/` and `refs/heads/` for named refs. This
  rejects HEAD and relative specifiers without special-casing.
- Abbreviated commit SHAs (7–39 hex characters) are explicitly rejected
  with a dedicated error message ("abbreviated commit SHAs are not
  accepted; provide the full 40-character SHA"). Without this guard,
  they would fall through to tag/branch checks and produce a misleading
  "revision not found" error. Decision made during design review
  follow-up: reject rather than accept-with-uniqueness-check, because
  R1 says "commit SHA" without specifying length, and the strictest
  interpretation (full 40 chars only) is simplest and most predictable.
- Resolve revision to full SHA in source repo before fetching. Fetch by
  resolved SHA eliminates ambiguity and provides `:sha` for free.
- Checkout via init + fetch-from-path (no clone, no remote left behind).
  Detached HEAD at FETCH_HEAD, depth 1.
- Canonical-path containment check rejects both exact equality
  (`checkout-dir == repo-path`) and strict containment (prefix +
  separator). Handles symlinks and relative paths correctly. Review
  finding: original draft only checked prefix, missing the equality
  case; fixed during design review.
- Sequential stdout/stderr reads in `run-git`; all git commands produce
  small output, so no concurrent-read complexity is needed.
- Tests build real fixture git repos in temp directories using the same
  `run-git` helper / `babashka.process/shell`. No mocks. Each test
  cleans up its temp tree.
- New test namespace `structdelta.git-test`, registered in
  `structdelta.test-runner`.

## Plan decisions

- Two-slice strategy: slice 1 builds implementation and unit tests against real fixture repos; slice 2 verifies both runtimes end-to-end (AC6) and updates task artifacts. This separates functional correctness from runtime compatibility verification.
- Test organization: single test namespace `structdelta.git-test` registered in existing `structdelta.test-runner`. Tests use `with-temp-dir` macro for lexical binding and cleanup, avoiding dynamic vars and `use-fixtures` per coding standards.
- Runtime verification approach: run full test suite under both `clj -M:test` and `bb test` to verify AC6 (R8 dual-runtime constraint). No separate integration tier; all 51 tests run quickly with real git CLI calls on small temp repos.

## Execution decisions

- Test fixture macro `with-checkout-fixture`: introduced to compress the
  repeated setup shared by tests that only need the standard two-commit
  fixture checked out at sha1. Scope is deliberately narrow — it applies
  to the 6 such tests and binds `repo`, `sha1`, `checkout-dir`, `result`.
  The remaining 23 tests keep the explicit form because they need custom
  setup (distinct checkout-dir name, pre-call tag/branch/file creation,
  refs-before capture, or sha2); forcing them through a parameterised
  macro would add optional arguments and hide intent, contrary to the
  test-shaper guidance that helpers should compress ceremony without
  hiding intent. Cleanup uses `try/finally` covering both fixture setup
  and body so a throw during setup still removes the temp dir. Macro
  hygiene: gensym `{:keys [repo# sha1#]}` destructuring of an inlined
  call silently bound nil; the working form binds the fixture map to a
  gensym first, then extracts with `(:repo fx#)` / `(:sha1 fx#)`. New
  binding names added to the clj-kondo unresolved-symbol exclude list,
  matching the existing `temp-dir` precedent.