# D-01 Clojure implementation

Revision: 1

**Subject:** Implementation language and runtime for structdelta.

**Model:** structdelta

**Alternatives:** Another JVM or non-JVM language; a Clojure/Babashka implementation sharing one codebase.

**Chosen alternative:** Clojure, running under both Clojure and Babashka from the same implementation.

**Rationale:** The tool analyses Clojure source; staying in the target ecosystem keeps parsing libraries natural and lowers contributor cost. Babashka support gives a fast native CLI without a separate codebase.

**Consequences:** Expected: single implementation for library and CLI; access to rewrite-clj and the Clojure data ecosystem. Limits: JVM/Babashka runtime requirement; extensibility to other languages must be designed in (see Q-04).

## Relationships

- Addresses: [R-02@1 — Clojure source analysis](../requirements/R-02-clojure-source-analysis.md)
- Affects: [Q-04 — Extensibility](../qualities/Q-04-extensibility.md)