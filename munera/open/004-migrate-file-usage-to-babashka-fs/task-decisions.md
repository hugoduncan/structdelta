# Task decisions: task 004

Decisions internal to this task's execution.

## Design decisions

- D1: Pin `babashka/fs {:mvn/version "0.5.27"}` in deps.edn. Verified
  resolving and running on Clojure CLI, and verified babashka.fs
  built-in availability on Babashka v1.13.231. Rejected java.nio.file
  alternatives: no simplification, not the D-08 choice.
- Only calls verified present on both runtimes are used:
  `regular-file?`, `directory?`, `canonicalize`, `create-temp-dir`,
  `delete-tree`, `list-dir`, `exists?`, `create-dirs`. Probed absent
  on both: `file?`, `subpath?`, `path-separator`.
- Separator for the inside-repo prefix check: `(System/getProperty
  "file.separator")` replaces `File/separator` (core, no import).
  Parent-walk alternative rejected as more code for identical result.
- `fs/create-dirs` throws on failure where `.mkdirs` returns a
  boolean; guard it so the existing "could not create checkout
  directory" error map is preserved. This keeps the total-for-expected-
  errors contract of task 003.

## Execution decisions

(none yet)