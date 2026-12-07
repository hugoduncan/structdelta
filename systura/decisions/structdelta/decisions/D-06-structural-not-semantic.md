# D-06 Structural not semantic comparison

Revision: 1

**Subject:** Meaning of comparison results.

**Model:** structdelta

**Alternatives:** Semantic equivalence analysis (for example via type or evaluation-aware comparison); purely structural comparison.

**Chosen alternative:** Structural comparison only; results do not imply semantic equivalence.

**Rationale:** Structural comparison is decidable, deterministic and safe on untrusted code. Claiming semantic equivalence would require loading or evaluating code, which the requirements forbid.

**Consequences:** Expected: sound, isolated, reproducible results (Q-02, Q-03). Limits: consumers must not read "unchanged" as "semantically equivalent"; this boundary must stay explicit in documentation and output.

## Relationships

- Addresses: [R-03@1 — Top-level form changes](../requirements/R-03-top-level-form-changes.md)
- Affects: [Q-01 — Determinism](../qualities/Q-01-determinism.md)
- Affects: [Q-02 — Sound change identification](../qualities/Q-02-soundness.md)