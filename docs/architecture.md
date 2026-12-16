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

## Form identity and labelling

Each top-level form in the output of `structdelta.core` is described by
a closed set of rules, recorded as project decisions (PD-01, PD-02):

- Type: a list whose head is a plain symbol gets its head keyword
  (`defn` → `:defn`). All other shapes get fixed sentinel keywords
  (`:vector`, `:map`, `:set`, `:literal`, `:reader-macro`, `:meta`) or
  `:unknown-head`; top-level reader conditionals get
  `:reader-conditional`, derived from the `?`/`?@` first-child marker.
- Name: a fixed, closed set of recognised head symbols — value-binding
  heads (`def`, `defonce`, `defmulti`, `defprotocol`, `deftype`,
  `defrecord`), docstring definition heads (`defn`, `defn-`,
  `defmacro`), and `ns`. The name is the first plain symbol after any
  intervening metadata (and, for legacy hand-crafted input, at most one
  leading string). Unrecognised or non-symbol heads, and forms
  whose name position is not a plain symbol, stay unnamed.
- Doc: for a form with a recognised head, a post-name string docstring
  for the docstring definition heads above (the real Clojure position;
  wins), else explicit `^{:doc "..."}` metadata in the pre-name region,
  else a legacy leading string for those heads; top-level metadata
  forms report their own `:doc`. Otherwise nil.
- Occurrence label: unnamed forms carry a 1-based index among identical
  unnamed forms within one output list; the label makes no
  cross-version promise.

Cross-file distinguishability comes from the enclosing per-file
entry's `:path`; form descriptions carry no file identity.

## Deferred decisions

Further decisions are deliberately deferred to later tasks:

- Public API.
- EDN schema.
- Intermediate representation (IR).
- Cross-revision form matching (updated/renamed detection): correlating
  labelled forms across revisions. The labelling half of "Form identity
  and matching rules" is done; this is the remaining half. Naming
  through top-level reader conditionals stays deferred too.
