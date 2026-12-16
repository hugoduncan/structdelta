# Task decisions: task 010

Execution-internal decisions for this task only. Not promoted.

## TD-01: exact line wording is deferred to implementation/tests

Design fixes marker semantics and greppability (D8 table) but not the
final literal strings; exact wording will be pinned by tests during
implementation and adjusted in one place (the private marker table).

## TD-02: code lines ordered added-before-removed per file, plus +/-

Marker carries the category so order is presentational only; source
order within each of :added/:removed is preserved verbatim from the
result map.

## TD-03: CLI validates format before repository discovery

Bad-format errors precede `repo-root`/resolve work so argument mistakes
fail fast and never touch the filesystem beyond usage text.

## TD-04: no-extension group placement

`(no extension)` sorts first within the extension-group ordering. Chosen
for determinism; collation of a synthetic label is not locale-stable,
so a fixed position avoids machine-dependent order for this one group.