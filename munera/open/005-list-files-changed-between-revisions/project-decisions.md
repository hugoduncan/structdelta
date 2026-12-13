# Project decisions: 005 list files changed between revisions

Candidate refinements for the project's Systura model (following the
task 004 format). None are promoted yet.

- PD-01. Plumbing-first convention for reading git state: use plumbing
  commands (`diff-tree`) with `-z` so paths arrive NUL-delimited and
  raw (spaces and non-ASCII survive without quoting). Porcelain v1
  output quotes non-ASCII paths and would need a dequote parser; the
  project avoids that parsing surface.
- PD-02. Closed status keyword vocabulary with unknown-is-error rule:
  parsed git outputs map to a closed set of keywords
  (`:added`/`:modified`/`:deleted`/`:renamed`); any unrecognised token
  returns `{:error ...}` rather than being silently dropped, so output
  can never mislead the consumer. Candidate convention for future
  revision-comparison features.
