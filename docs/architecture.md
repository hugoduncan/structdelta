# Architecture

This document records the architectural decisions for structdelta. It
is kept separate from requirements, which are recorded in
[requirements.md](requirements.md).

## Decisions

- Project name: structdelta. Implementation language: Clojure.
- rewrite-clj is used for parsing and structural source representation.
- EDN is the external data representation.
- Git is the initial revision source.
- The tool is usable as a Clojure library and as a Babashka
  command-line tool. Both share the same implementation.
- Command-line concerns are kept separate from the programmatic
  interface: `structdelta.cli` versus `structdelta.core`.
- Structural comparison does not imply semantic equivalence.

## Deferred decisions

Further decisions are deliberately deferred to later tasks:

- Public API.
- EDN schema.
- Intermediate representation (IR).
- Form identity and matching rules.