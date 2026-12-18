# state

structdelta: Clojure structural diff tool (rewrite-clj → EDN). Library + Babashka CLI.

## Current state

- Core pipeline implemented (`src/structdelta/core.clj`):
  - `compare-top-level-forms` — structural comparison of two Clojure sources.
  - `changed-files-between` — list files changed between two revisions.
  - `diff-revision-range` — structured diff over a revision range.
- Parsing (`src/structdelta/parse.clj`, entity `SD-parse`): rewrite-clj is
  confined here; public API `parse-or-error`, `top-level-forms`,
  `ns-context`. Core delegates to it.
- Git support (`src/structdelta/git.clj`): `resolve-revision`,
  `checkout-revision` (shallow), `changed-files`, `changed-lines-by-sha`
  (changed line ranges for one path between two resolved SHAs), `repo-root`.
  Uses babashka.fs/process.
- CLI (`src/structdelta/cli.clj`): `structdelta <before> <after>` prints the
  diff as EDN; one error line + exit 1 on bad input, never throws.
- Tests: cognitect test-runner (`bb -A:test` or `clojure -M:test`).
- Munera tasks 001–015 all closed. No open tasks.
- Systura models: decisions model `structdelta` (R/D/Q series), entities
  model `SD`.

## Deferred design decisions (docs/architecture.md)

Public API, EDN schema, IR, form identity/matching rules.

## Orientation

- Read first: this file, then `mementum/memories/`.
- Protocols: AGENTS.md (munera + systura), `.psi/skills/systura/`.
- Validate after Decisions edits: `python3 .psi/skills/systura/scripts/systura.py decisions review validate` (run from repo root).