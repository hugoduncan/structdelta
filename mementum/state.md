# state

structdelta: Clojure structural diff tool (rewrite-clj → EDN). Library + Babashka CLI.

## Current state

- Core pipeline implemented (`src/structdelta/core.clj`):
  - `compare-top-level-forms` — structural comparison of two Clojure sources.
  - `changed-files-between` — list files changed between two revisions.
  - `diff-revision-range` — structured diff over a revision range.
- Git support (`src/structdelta/git.clj`): `resolve-revision`,
  `checkout-revision` (shallow), `changed-files`, `changed-lines-by-sha`
  (changed line ranges for one path between two resolved SHAs), `repo-root`.
  Uses babashka.fs/process.
- CLI (`src/structdelta/cli.clj`): `structdelta <before> <after>` prints the
  diff as EDN; one error line + exit 1 on bad input, never throws.
- Tests: cognitect test-runner (`bb -A:test` or `clojure -M:test`).
- Munera tasks 001–007 closed (007 knowledge extracted: test-seam and git-path-oracle memories). Task 008 (broaden accepted commit refs to git rev-parse syntax) open; requirements committed.
- Systura models: decisions model `structdelta` (R/D/Q series), entities
  model `SD`.

## Deferred design decisions (docs/architecture.md)

Public API, EDN schema, IR, form identity/matching rules.

## Orientation

- Read first: this file, then `mementum/memories/`.
- Protocols: AGENTS.md (munera + systura), `.psi/skills/systura/`.
- Validate after Decisions edits: `python3 .psi/skills/systura/scripts/systura.py decisions review validate` (run from repo root).