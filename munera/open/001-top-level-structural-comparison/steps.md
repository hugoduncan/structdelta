# Steps: Top-level structural comparison

## Slice 1: Parse and extract top-level forms

- [x] Add private `parse-root` helper to `structdelta.core` using
  `rewrite-clj.parser/parse-string`; returns parsed root or error
  value; no evaluation (D6, R7 groundwork)
- [x] Add private `top-level-forms` helper: `zip/children`, filter
  `node/whitespace?` and `node/comment?`, convert with `zip/of`
  (Algorithm step 2, D5); fallback to `node/sexp` only if a construct
  is not representable
- [x] Verify namespace loads and helpers behave on a quick REPL check
- [x] Add extraction unit tests: empty string; whitespace-only;
  comment-only; mixed forms with interleaved comments/blank lines
  (R3 groundwork)
- [x] Run `clj -M:test`; all green before starting Slice 2

## Slice 2: Multiset difference and public function

- [x] Implement `structdelta.core/compare-top-level-forms` per
  Algorithm steps 1–4: parse `before` first (short-circuit on
  failure), then `after`; frequency-count forms; excess occurrences in
  source order for `:added`/`:removed` (D2, D3, D4)
- [x] Manual check against the requirements example (foo/bar → foo/baz)
- [x] Add acceptance tests, one per requirements table row:
  - [x] Identical source → no changes (R4, R5)
  - [x] Whitespace changes → no changes (R3)
  - [x] Comment changes → no changes (R3)
  - [x] Added form → one addition (R2, R5)
  - [x] Removed form → one removal (R2, R5)
  - [x] Modified form → one removal and one addition (R4, R5)
  - [x] Duplicate form added → one addition (R5)
  - [x] Empty source valid; empty vs non-empty both directions (R1)
  - [x] Invalid `before` → error naming `before`; invalid `after` →
    error naming `after`; both invalid → `before` error only (R7,
    first-input-wins per design)
- [x] Add additional-criteria tests: results are EDN-compatible data
  (R6); no evaluation of analysed code — test with reader-level
  constructs (tagged literal `#foo {:x 1}`, reader conditional
  `#?(:clj 1 :cljs 2)`) and assert a successful result map, not an
  error; EDN compatibility (R6): for a representative result containing
  tagged-literal forms, assert `(edn/read-string (pr-str result))`
  round-trips to an `=` value; repeated calls return equal results
  (determinism)
- [x] Run `clj -M:test`; full suite green
- [x] Run `bb test` to exercise Babashka compatibility; record outcome
- [x] Record outcome in implementation.md

## Review follow-ups

- [x] Tagged literal representation collides with `(quote ...)` source:
  `form-value` converts `#foo bar` to `(quote foo bar)`, which compares
  equal to an actual `(quote foo bar)` form. Use a representation that
  cannot collide with user code (e.g. a namespaced keyword sentinel or
  a vector with a marker element).
- [x] Remove unused requires from `core_test.clj`: `rewrite-clj.zip`
  and `structdelta.cli` are required but only used in trivial
  scaffolding tests that could be removed or moved.
- [x] Metadata stripping: `form-value` does not handle `:meta` nodes, so
  `node/sexpr` strips metadata. Forms with different metadata (or with vs
  without metadata) compare as equal, violating R4 (structural equality).
  Decide whether to preserve metadata in the representation or document
  the stripping as intentional scope exclusion.
- [x] Tagged-literal sentinel collision: `[:structdelta.core/tagged-literal
  tag form]` can collide with a user-written vector of the same shape.
  Use a less predictable sentinel (e.g. a random UUID keyword or a
  non-EDN-compatible marker) to eliminate the collision.
- [x] Tagged-literal set-discriminator still collides: the current
  `#{::tagged-literal}` set discriminator can be reproduced by user code
  writing `[#{:structdelta.core/tagged-literal} foo bar]`, which compares
  equal to `#foo bar`. The existing collision test uses a keyword (not a
  set) and does not cover this case. Either document as a known limitation
  (acceptable given extreme unlikeliness in real code) or use a truly
  non-collidable representation.
- [x] Fix collision test coverage: `compare-tagged-literal-does-not-collide-with-user-vector`
  tests `[structdelta.core/tagged-literal :foo {:x 1}]` (keyword-based),
  which does not collide with the current set-based representation. Add a
  test for the actual collision case `[#{:structdelta.core/tagged-literal} foo bar]`
  vs `#foo bar`, or remove the misleading test if the limitation is documented.
- [x] Correct test count in implementation.md: states "16 tests, 27 assertions"
  but actual count is "15 tests, 28 assertions".
- [x] Anonymous function determinism bug: `node/sexpr` on `:fn` nodes produces
  non-deterministic gensym names (e.g. `p1__2937#` vs `p1__2939#`). This causes
  identical source containing `#()` to report false additions/removals and breaks
  the determinism requirement. Affects any form with anonymous functions, even
  nested (e.g. `(defn foo [] #(inc %))`). Fix: use a stable representation for
  `:fn` nodes (e.g. `node/string` or a custom conversion that avoids gensyms).
- [x] Remove unnecessary `(declare form-value)` from `core.clj`: coding
  standards say "Only use `declare` for mutual recursion"; `form-value` is
  self-recursive only, so the declare adds noise with no benefit.
- [x] Nested reader-discarded forms (`#_...`) inside compound forms cause an
  exception. `filtered-children` does not filter `:uneval` nodes, so
  `form-value` tries to convert them via `node/sexpr` which throws. Affects
  valid Clojure source like `(+ 1 #_2 3)`, `[1 #_2 3]`, `{(fn [] #_2 %) :a}`.
  Fix: filter `:uneval` nodes in `filtered-children` or add an `:uneval` case
  to `form-value`.
- [x] Odd map (e.g. `{:a 1 :b}`) causes an exception because
  `(apply hash-map ...)` requires an even number of arguments. Affects valid
  Clojure source that parses successfully. Fix: handle odd-length maps in the
  `:map` case of `form-value` (e.g. pad with nil, or use a representation that
  preserves the odd structure).
- [x] The `:fn` sentinel `[:structdelta.core/fn ...]` collides with
  user-written vectors of the same shape. This is the same class of issue as
  the documented tagged-literal collision but is not documented. Either
  document it as a known limitation in the `form-value` docstring or use a
  less predictable sentinel.
- [x] Syntax-quote without fn descendants collides with quote: `node/sexpr`
  converts `` `(a b) `` to `(quote (a b))`, which is identical to the
  representation produced by the `:quote` case for `'(a b)`. This violates R4
  (structural equality). The inconsistency is that syntax-quote WITH fn
  descendants uses a sentinel (`[:structdelta.core/syntax-quote ...]`) but
  WITHOUT fn descendants falls through to `node/sexpr`. Fix: always use a
  sentinel for `:syntax-quote`, eliminating the `fn-descendant?` branch.
- [x] `fn-descendant?` uses try/catch for flow control, violating coding
  standards ("Do not use try catch exception handling for flow control").
  This function exists solely to decide between `node/sexpr` and a sentinel
  for `:syntax-quote`. Fixing the syntax-quote collision (previous item) by
  always using a sentinel would eliminate this function entirely.
- [x] The `:eval` case in `form-value` produces `(eval (quote ...))` which
  collides with user-written code of the same shape. `#=(+ 1 2)` and
  `(eval (quote (+ 1 2)))` are structurally different in source (different
  AST nodes: `:eval` vs `:list`) but compare as equal, violating R4. Unlike
  the `:deref`, `:unquote`, and `:var` cases where the collision is
  semantically correct (they ARE the same thing), `#=` is read-time evaluation
  while `(eval ...)` is a runtime form. Fix: use a sentinel representation
  like `[:structdelta.core/eval form]` to avoid the collision, similar to how
  `:syntax-quote` is handled.