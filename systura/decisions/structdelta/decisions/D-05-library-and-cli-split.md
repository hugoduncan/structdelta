# D-05 Library and CLI split

Revision: 1

**Subject:** Interface structure of structdelta.

**Model:** structdelta

**Alternatives:** Single entry point serving both library and CLI use; separate implementations for library and CLI.

**Chosen alternative:** One shared implementation, with command-line concerns separated into `structdelta.cli` and the programmatic interface in `structdelta.core`.

**Rationale:** Library and CLI consumers need different ergonomics but identical analysis behaviour. A thin CLI over the core keeps one implementation (per D-01) while isolating argument parsing and output formatting.

**Consequences:** Expected: both interfaces share all analysis logic; CLI stays testable separately. Limits: the public API boundary is a deferred decision, so the split may need refinement once the API is designed.

## Relationships

- Addresses: [R-06@1 — Versioned EDN output](../requirements/R-06-versioned-edn-output.md)