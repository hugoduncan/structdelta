# Design: Top-level structural comparison of Clojure source strings

## Summary

Add one pure function to `structdelta.core` that takes two Clojure
source strings, parses each with rewrite-clj, extracts top-level forms,
and returns the multiset difference as EDN-compatible data. No Git,
file, namespace, or CLI involvement.

## Interface

```clojure
(structdelta.core/compare-top-level-forms before after)
```

- `before`, `after`: strings of Clojure source code.
- Returns one map:
  - Success: `{:added [...] :removed [...]}` where each value is a
    vector of forms in source order.
  - Parse failure: `{:error "message"}` where the message names the
    failing input (`before` or `after`) and the parse error. If both
    strings fail to parse, only one failure is reported: the `before`
    failure (see Algorithm step 1). Tests for invalid input must use
    this single-failure behavior; a test with both inputs invalid
    expects the `before` error message.

The function never throws for parse errors; failures are values, per
the requirements' range ("explicit failure value").

## Algorithm

1. Parse `before` with `rewrite-clj.parser/parse-string` (no
   evaluation). If it throws, return the error map describing the
   `before` failure and stop; do not parse `after`. Otherwise parse
   `after`; if it throws, return the error map describing the `after`
   failure. When both inputs are invalid, exactly one failure is
   reported: the `before` failure (deterministic, first-input-wins).
2. Extract top-level forms from each parsed root: take the root's
   child nodes (`zip/children`) and keep only form nodes, discarding
   nodes where `(node/whitespace? n)` or `(node/comment? n)` is true.
   Convert each kept node to an EDN-compatible value with `zip/of`.
3. Compute the multiset difference:
   - Count occurrences of each form in `before` and in `after`.
   - `:added` = forms whose count in `after` exceeds their count in
     `before`, listed once per excess occurrence, in source order.
   - `:removed` = symmetric, for `before`.
4. Return the result map.

Counts use a frequency map keyed by the converted form values;
structural equality (`=`) is the equivalence relation (fixed scope
decision).

## Design decisions

### D1. Function lives in `structdelta.core`

The architecture names `structdelta.core` as the programmatic library
entry point. A separate namespace would add indirection with no benefit
at this size. The name `compare-top-level-forms` states the scope
explicitly, leaving room for later, broader comparison functions.

Alternative considered: a new `structdelta.diff` namespace. Rejected:
premature decomposition; core is currently empty and this is its first
function.

### D2. Result shape: `{:added [...] :removed [...]}` on success, `{:error msg}` on failure

Matches the requirements example exactly. The two shapes are disjoint
(a success map has no `:error` key), so callers can discriminate with a
single key check. Vectors (not sets) preserve multiplicity and source
order.

Alternative considered: throwing an exception on parse failure.
Rejected: the requirements specify an explicit failure *value*, and a
value keeps the function total, which also simplifies determinism
testing.

### D3. Deterministic ordering by source order

Added and removed forms appear in the order they occur in their source
string. This is deterministic for identical inputs without requiring a
total order over arbitrary EDN values (which `sort` cannot provide).
Ordering *changes* between versions remain out of scope; this only
fixes result ordering.

### D4. Multiset difference via frequency counting

One pass per side, O(n) hash lookups. Simpler and faster than pairwise
matching, and it is exactly the semantics required (no identity or
matching rules). Duplicate forms are handled naturally: a duplicate
appears once in `:added` only if its count increased.

### D5. Forms represented as EDN-compatible values via `zip/of`

`zip/of` converts rewrite-clj zippers to plain Clojure data, which is
EDN-compatible (R6) and supports structural equality for comparison
(R4). Tagged literals survive as `TaggedLiteral`. Using node strings
instead was rejected: they retain whitespace and comments, breaking R3.

The raw top-level child sequence includes whitespace and comment nodes,
so extraction filters them out first (`node/whitespace?`,
`node/comment?`; see Algorithm step 2). This is what makes R3 hold for
whitespace- and comment-only changes: the filtered forms convert to
equal values.

Assumption (verified during implementation): reader conditionals and
dispatch readers parse without evaluation via rewrite-clj. If `zip/of`
cannot represent some construct that parses successfully, the fallback
is `rewrite-clj.node/sexp`, which has the same EDN-compatibility
properties. This does not change scope; it changes only the internal
conversion call.

### D6. No evaluation anywhere

Parsing uses rewrite-clj's reader-level parser only. Nothing in the
pipeline calls `read-string`, `eval`, or user tag readers, satisfying
the no-evaluation constraint (R2 and project quality requirement).

## Coverage of acceptance criteria

| Criterion | Covered by |
|---|---|
| Identical source → no changes | D4: equal counts yield empty vectors |
| Whitespace/comment changes → no changes | D5 + Algorithm step 2: whitespace/comment nodes are filtered before conversion; structural equality ignores the rest |
| Added form → one addition | D4 |
| Removed form → one removal | D4 |
| Modified form → one removal + one addition | D4 (no matching, per scope) |
| Duplicate form added → one addition | D4: count increases by one |
| Empty source valid | D1/D2: empty string parses to zero forms; difference against empty is well-defined |
| Invalid source → explicit failure | D2: `{:error msg}` |
| EDN-compatible results (R6) | D5 |
| No evaluation | D6 |
| Determinism | D3 + pure function |

## Invariants

- The function is pure: same inputs, same output, no side effects.
- Success and failure maps are disjoint (`:error` present iff parsing
  failed).
- `:added`/`:removed` are always vectors, possibly empty.

## Out of scope (unchanged from requirements)

Form identity/matching, ordering-change detection, configurable
equivalence, public EDN schema, CLI, Git/file/namespace handling.

Ready to plan.