# Project decisions: task 009

Decisions from this task for promotion to the project's Systura model.
Format is suitable for later inclusion in a systura model. Together
these promote the deferred "Form identity and matching rules"
architecture decision as far as labelling; cross-revision matching
remains deferred.

## PD-01 (promotes deferred decision): form identity is per-file labelling

Identity of a top-level form is a deterministic, parse-only label:
name (from recognised definition-like heads), type (head keyword or
fixed sentinel for non-list / unknown-head forms), and — for unnamed
forms only — an occurrence index that is unique within one output list.
No cross-revision identity is promised; occurrence labels are weak
(QA6) and line positions never affect what counts as changed (Q2).
Updated/renamed/moved detection is follow-on work that must define its
own correlation rules on top of these labels.

## PD-02: recognised definition-like head-symbol set (fixed, closed)

Value-binding heads (`def`, `defonce`, `defmulti`, `defprotocol`,
`deftype`, `defrecord`): name is the first argument symbol.
Definition heads with optional docstring (`defn`,
`defn-`, `defmacro`): optional metadata, then a plain-symbol name; the
optional string docstring follows the name in real Clojure position
(2026-12-16 ruling — post-name claiming, post-name wins over `^{:doc}`).
A non-symbol in the name position
(in valid Clojure this cannot occur for these heads) degrades to
unnamed. `ns`: recognised for entry naming (name = first-argument symbol,
degrading to unnamed otherwise); separately drives the per-file namespace
context only. Everything else
is unnamed; the set is closed and extending it is a documentation-level
change, not a schema change. Excluded with reason: `declare` (no
binding), `defmethod` (name not a single first argument), incubator
variants (arity rules unjustified).

## PD-03: metadata participates in change detection uniformly

Metadata is form content (R5): conversion includes it, an `^{:doc}` edit
is one removal + one addition like any code edit, nested and top-level
alike. Doc strings are never special-cased in detection; they are
output-only descriptive projections extracted by two fixed conventions
(`^{:doc}` on the form; post-name string for `defn`/`defn-`/`defmacro`,
which wins over `^{:doc}`, 2026-12-16 ruling).
This supersedes task 001's metadata-stripping conversion.

## PD-04: diff output entries replace full form text (breaking)

`:added` / `:removed` entries are shallow maps — `:name`, `:type`,
`:doc`, `:location` (`{:start-row :start-col :end-row :end-col}`,
display-only), `:occurrence` — and never carry form content (Q3). The
result envelope gains per-side namespace contexts (`:before` / `:after`,
each `{:namespace ns-or-nil :ns-analysis plain|absent|incomplete}`).
This supersedes task 001's output shape; callers needing content re-read
the source. Namespace is per-file (Q6), reported on both sides, with an
explicit incomplete marker when reader conditionals block plain
extraction (QA4/QA7).
