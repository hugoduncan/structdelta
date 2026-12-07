# state

structdelta: Clojure structural diff tool (rewrite-clj → EDN). Scaffolding stage; no analysis implemented.

## Current state

- Systura models initialised (commit 7006311):
  - Decisions model `structdelta`: R-01…R-06, D-01…D-06, Q-01…Q-04; validated, indexes built.
  - Entities model `SD`: core interface, CLI, delta report. Internal pipeline deferred until API/schema/IR decisions exist.
- Deferred design decisions (docs/architecture.md): public API, EDN schema, IR, form identity/matching rules.
- No munera tasks yet.

## Orientation

- Read first: this file, then `mementum/memories/` (1 memory: Systura model declaration form).
- Protocols: AGENTS.md (munera + systura), `.psi/skills/systura/`.
- Validate after Decisions edits: `python3 .psi/skills/systura/scripts/systura.py decisions review validate` (run from repo root).