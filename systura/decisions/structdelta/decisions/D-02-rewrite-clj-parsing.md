# D-02 rewrite-clj parsing

Revision: 1

**Subject:** Source parsing and structural source representation.

**Model:** structdelta

**Alternatives:** Hand-written reader; compiler-level analysis (loading code); another parse library.

**Chosen alternative:** rewrite-clj for parsing and structural source representation.

**Rationale:** rewrite-clj preserves the full source structure, including comments, metadata and reader conditionals, without evaluating code. This matches the requirements for preserving evaluation-relevant distinctions and never loading analysed code.

**Consequences:** Expected: lossless structural input for comparison; safe analysis of untrusted sources. Limits: rewrite-clj represents source, not semantics; structural equivalence rules must be built on top (see R-04).

## Relationships

- Addresses: [R-03@1 — Top-level form changes](../requirements/R-03-top-level-form-changes.md)
- Addresses: [R-04@1 — Configurable structural equivalence](../requirements/R-04-configurable-equivalence.md)
- Affects: [Q-02 — Sound change identification](../qualities/Q-02-soundness.md)
- Affects: [Q-03 — Failure isolation](../qualities/Q-03-isolation.md)