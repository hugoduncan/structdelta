# D-04 Git revision source

Revision: 1

**Subject:** Revision source for comparison inputs.

**Model:** structdelta

**Alternatives:** Pluggable revision sources from the start; Git only; filesystem snapshots only.

**Chosen alternative:** Git as the initial and only revision source.

**Rationale:** Git is the dominant revision store for the target users and provides revisions, working-tree state and commit ranges directly. Deferring other sources keeps the initial scope small.

**Consequences:** Expected: direct support for revision comparison, working-tree comparison and commit-range history. Limits: other version-control systems are out of scope until a later decision; the revision-source abstraction is not yet fixed (deferred decision).

## Relationships

- Addresses: [R-01@1 — Revision comparison](../requirements/R-01-revision-comparison.md)
- Addresses: [R-05@1 — Net and historical change analysis](../requirements/R-05-change-analysis.md)