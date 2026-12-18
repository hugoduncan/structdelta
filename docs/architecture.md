# Architecture

This document records the architectural decisions for structdelta. It
is kept separate from requirements, which are recorded in
[requirements.md](requirements.md).

## Decisions

- Project name: structdelta. Implementation language: Clojure.
- rewrite-clj is used for parsing and structural source representation.
- EDN is the external data representation; a human-readable text
  rendering of the same result is an alternative CLI output format
  (task 010), produced by the pure leaf module `structdelta.text`.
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
  `defmacro`), plain definition heads (`deftest`), and `ns`.
  clojure.test's `deftest` takes no docstring — its second argument is
  description metadata, not a doc — so it is named but claims no string
  doc (task 012, PD-06). The name is the first plain symbol after any
  intervening metadata (and, for legacy hand-crafted input, at most one
  leading string). Unrecognised or non-symbol heads, and forms whose
  name position is not a plain symbol, stay unnamed.
- Doc: for a form with a recognised head, a post-name string docstring
  for the docstring definition heads above (the real Clojure position;
  wins), else explicit `^{:doc "..."}` metadata in the pre-name region,
  else a legacy leading string for those heads. A legacy leading string
  also wins over a pre-name `^{:doc}` (task 012 ruling). Plain
  definition heads never claim string docs; only `^{:doc}` applies to
  them. Top-level metadata forms report their own `:doc`. Otherwise nil.
- Occurrence label: unnamed forms carry a 1-based index among identical
  unnamed forms within one output list; the label makes no
  cross-version promise.

Cross-file distinguishability comes from the enclosing per-file
entry's `:path`; form descriptions carry no file identity.

Metadata and docstrings are form content: an edit to either is a
detected change like any code edit (PD-03). Reporting then unifies when
the edit leaves a unique [name type] identity match within the
comparison, so a doc-string-only or metadata-only edit reports as one
updated entry rather than a removal plus an addition. Doc strings are
never special-cased in detection; they are output-only descriptive
projections.

## Namespace context

The `compare-top-level-forms` result carries a per-side namespace
context for each side of the comparison:

- `:before` and `:after`, each `{:namespace ns-or-nil :ns-analysis
  status}`. `ns-or-nil` is the namespace string or explicit `nil` when
  absent, so absence is never silent (PD-04).
- `status` is `:plain` when a top-level `ns` form names the namespace;
  `:absent` when no such form exists and no reader conditionals are
  present; `:incomplete` when top-level reader conditionals may hide an
  `ns` form.

An `ns` rename is therefore visible as two differing contexts.

## Cross-revision form matching (within-file)

Within one before/after file comparison, `compare-top-level-forms`
correlates changed forms into unified entries under a bounded rule set
(task 013; PD-07..PD-10):

- Pairing keys on identity `[name type]`, computed on the excess
  (changed) description lists only. A key with exactly one removed and
  exactly one added candidate pairs into one `:updated` entry; every
  other key — no counterpart, or more than one candidate on either side
  — leaves all its entries in `:added` / `:removed`. Position, order,
  value similarity and doc equality are never identity signals.
- Unnamed forms (`name` nil) never pair: their occurrence labels are
  weak (PD-01), so position or order alone cannot establish identity.
- A unified entry carries both sides' descriptions —
  `{:name :type :before {:doc :location} :after {:doc :location}}`,
  always-present keys, no form text anywhere (PD-04 inherited). Paired
  entries move out of `:added` / `:removed`, so each changed form
  appears exactly once.
- `:updated` is always present on the per-file result (an empty vector
  when nothing pairs) and sorted by `[before start-row before start-col
  name type]`; `:added` / `:removed` keep source order. Pairing fails
  closed: unexpected shapes degrade to unpaired entries; parse errors
  short-circuit before pairing.

The rule is deliberately conservative (soundness over compactness): a
false pairing hides two real facts behind fabricated continuity, while
a missed pairing only duplicates information the user already had.

## Deferred decisions

Further decisions are deliberately deferred to later tasks:

- Public API.
- EDN schema.
- Intermediate representation (IR).
- Cross-file form matching and rename detection: correlating forms
  across different files or namespaces, and pairing a renamed form with
  its former self, need rules beyond the within-file case above; both
  stay removal + addition reporting for now. The within-file half of
  "Form identity and matching rules" is done (task 013). Naming through
  top-level reader conditionals stays deferred too.
