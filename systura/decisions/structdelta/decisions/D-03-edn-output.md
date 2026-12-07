# D-03 EDN output

Revision: 1

**Subject:** External data representation for analysis results.

**Model:** structdelta

**Alternatives:** JSON; custom binary format; EDN.

**Chosen alternative:** EDN, versioned, as the external data representation.

**Rationale:** EDN is native to the Clojure/Babashka implementation, composable with other tooling, and can carry revision identities, changes, locations, diagnostics and uncertainties in one machine-readable document.

**Consequences:** Expected: zero-conversion results for Clojure consumers; versioned schema allows evolution. Limits: non-Clojure consumers need an EDN reader; the schema itself is a deferred decision (see docs/architecture.md).

## Relationships

- Addresses: [R-06@1 — Versioned EDN output](../requirements/R-06-versioned-edn-output.md)