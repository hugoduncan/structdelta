# D-10 Extract parse namespace

Revision: 1

**Subject:** Extraction of rewrite-clj parsing and syntax-to-EDN conversion from `structdelta.core` into a dedicated `structdelta.parse` namespace.

**Alternatives:** Keep all parsing logic in `structdelta.core`; extract parsing into multiple smaller namespaces (e.g. one per concern); keep parsing private to core but split the file physically.

**Chosen alternative:** A single new namespace `structdelta.parse` owns all rewrite-clj interaction and syntax-to-EDN conversion. Three functions form the public seam: `parse-or-error`, `top-level-forms`, and `ns-context`. Everything else stays private. `structdelta.core` retains only orchestration and the four public entry points (`compare-top-level-forms`, `changed-files-between`, `diff-revision-range`, `diff`). The small `one-line` helper is duplicated rather than exported, avoiding a wider public surface for one line of logic.

**Rationale:** Confining rewrite-clj to one namespace allows independent review and testing of parsing logic without touching orchestration code (AC 1). A single namespace avoids premature splitting churn. The minimal three-function seam covers every call site in core while keeping internal parsing details encapsulated. `ns-context` is public because `compare-top-level-forms` calls it directly; the alternative of returning a combined payload was rejected as it would couple two independent reads and change return shapes.

**Consequences:** Expected: rewrite-clj requires appear only in `structdelta.parse`; core has no parser dependency beyond the three seam functions. Observed (task 015): grep confirms `src/` references to rewrite-clj resolve only to `structdelta.parse.clj`. Limits: `one-line` is duplicated between core and parse; the public seam is exactly three functions, so any future need for another internal function requires either duplicating it or widening the seam.

## Evidence

- munera/open/015-extract-rewrite-clj-parsing: requirements.md AC 1 (rewrite-clj confined to one namespace), AC 5 (decisions model records the extraction); design.md §Interface contracts; project-decisions.md PD-015.01, PD-015.03; task-decisions.md TD-015.02, TD-015.04.
- src/structdelta/parse.clj: public `parse-or-error`, `top-level-forms`, `ns-context`; all rewrite-clj interaction confined here.
- src/structdelta/core.clj: no rewrite-clj requires; delegates parsing via `[structdelta.parse :as parse]`.

## Relationships

- Related to: [D-02 — rewrite-clj parsing](D-02-rewrite-clj-parsing.md)