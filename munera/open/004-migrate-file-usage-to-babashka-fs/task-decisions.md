# Task decisions: task 004

Decisions internal to this task's execution.

## Design decisions

- D1: Pin `babashka/fs {:mvn/version "0.5.34"}` in deps.edn (latest at
  design time). Verified resolving and running on Clojure CLI, and
  verified babashka.fs built-in availability on Babashka v1.13.231.
  Rejected java.nio.file alternatives: no simplification, not the D-08
  choice.
- Only calls verified present on both runtimes are used:
  `regular-file?`, `directory?`, `canonicalize`, `create-temp-dir`,
  `delete-tree`, `list-dir`, `exists?`, `create-dirs`, and the def
  `file-separator` (a string, used bare — not callable). Probed absent
  on both: `file?`, `subpath?`.
- Separator for the inside-repo prefix check: `fs/file-separator`
  replaces `File/separator`; verified equal to `java.io.File/separator`
  on both runtimes. Implementation correction: it is a def, so it is
  used as the bare symbol `fs/file-separator`, never `(fs/file-separator)`.
  Parent-walk alternative rejected as more code for identical result.
- `fs/create-dirs` throws on failure where `.mkdirs` returns a
  boolean; guard it so the existing "could not create checkout
  directory" error map is preserved. This keeps the total-for-expected-
  errors contract of task 003.

## Execution decisions

- Slice order (plan): dependency first; then cli.clj alone, then
  git.clj site by site, each gated by both suites; test helpers last.
  Chosen so a regression is attributable to exactly one change.
  Alternative considered: migrate all src in one commit — rejected as
  harder to bisect for an equivalence refactor where any single call's
  semantics could surprise.
- No new tests planned: behaviour is unchanged by design, and every
  migration site has an existing pinning test named in the plan steps.
  New tests would assert already-covered behaviour.
- Correction found during execution: `fs/file-separator` is a def of
  the separator string, not a function. Design D2's call form
  `(fs/file-separator)` throws ClassCastException on both runtimes;
  correct use is the bare symbol `fs/file-separator`. Updated in code;
  design note corrected accordingly. This validates the plan's
  per-site gating: the failure appeared in exactly one change and was
  attributed immediately.