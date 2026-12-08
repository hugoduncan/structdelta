# Project decisions: task 002

Decisions from this task that may be promoted to the project's Systura
model. Format is suitable for later inclusion in a systura model.

## Candidate requirement refinement

- The CLI (task 002) instantiates part of R-03 at file level: two file
  paths in, the top-level-form delta as EDN on stdout out. Parse and IO
  failures are reported on stderr with non-zero exit; no diff is
  printed on failure.

## Candidate decisions

- CLI success output is the raw `pr-str` of the core comparison result
  map plus a newline; the CLI does not reshape or version the schema
  (public schema remains deferred, R-06).
- CLI failure contract: exactly one line on stderr prefixed
  `structdelta:`, nothing on stdout, exit status 1. Exit statuses are
  zero/non-zero only for now.
- The Babashka entry point is a `bb diff` task that calls the same
  `structdelta.cli/-main` as `clojure -M -m structdelta.cli`; there is
  no CLI logic in `bb.edn`.
- File inputs must be regular files; non-regular paths (missing,
  directory) are rejected deterministically before reading.

## Candidate entity updates

- SD-cli: the entity's boundary now has a concrete first instance —
  argument checking, file reading, delegation to the core interface,
  EDN rendering, exit status. Its "accepts revision arguments" wording
  still describes the eventual Git-facing contract; file-path input is
  the current instantiation.