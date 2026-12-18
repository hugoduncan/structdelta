# Project decisions — 015

## PD-015.01: New namespace for rewrite-clj parsing

**Decision:** Extract `structdelta.parse` as a new production namespace.
It owns all rewrite-clj interaction and syntax-to-EDN conversion.
`structdelta.core` keeps only orchestration and the four public functions.

**Rationale:** Confinement of rewrite-clj to one namespace (AC 1);
separation allows independent review and testing of parsing logic.

**Status:** Decided. Implemented: `structdelta.parse` created; core rewired.

## PD-015.02: Conversion keywords renamed to `:structdelta/...`

**Decision:** Internal conversion keywords move from
`:structdelta.core/...` to `:structdelta/...`. The discriminator set for
tagged literals uses explicit `:structdelta/tagged-literal` rather than
auto-resolved `::tagged-literal` (which would shift namespace on move).

**Rationale:** User ruling 2026-12-18. Keywords are internal values used
only for change detection; they never appear in output entries.

**Status:** Decided (user ruling, 2026-12-18).

## PD-015.03: New systura entity for the parsing layer

**Decision:** Add a new entity to the `structdelta` (SD) entities model
representing the extracted parsing namespace.

**Rationale:** AGENTS.md Systura protocol requires component creation to
be modelled. User ruling 2026-12-18 amended AC 5 to permit this addition.

**Status:** Decided. Implemented: entity SD-parse created and index updated.