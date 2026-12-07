# Steps: Top-level structural comparison

## Slice 1: Parse and extract top-level forms

- [ ] Add private `parse-root` helper to `structdelta.core` using
  `rewrite-clj.parser/parse-string`; returns parsed root or error
  value; no evaluation (D6, R7 groundwork)
- [ ] Add private `top-level-forms` helper: `zip/children`, filter
  `node/whitespace?` and `node/comment?`, convert with `zip/of`
  (Algorithm step 2, D5); fallback to `node/sexp` only if a construct
  is not representable
- [ ] Verify namespace loads and helpers behave on a quick REPL check
- [ ] Add extraction unit tests: empty string; whitespace-only;
  comment-only; mixed forms with interleaved comments/blank lines
  (R3 groundwork)
- [ ] Run `clj -M:test`; all green before starting Slice 2

## Slice 2: Multiset difference and public function

- [ ] Implement `structdelta.core/compare-top-level-forms` per
  Algorithm steps 1–4: parse `before` first (short-circuit on
  failure), then `after`; frequency-count forms; excess occurrences in
  source order for `:added`/`:removed` (D2, D3, D4)
- [ ] Manual check against the requirements example (foo/bar → foo/baz)
- [ ] Add acceptance tests, one per requirements table row:
  - [ ] Identical source → no changes (R4, R5)
  - [ ] Whitespace changes → no changes (R3)
  - [ ] Comment changes → no changes (R3)
  - [ ] Added form → one addition (R2, R5)
  - [ ] Removed form → one removal (R2, R5)
  - [ ] Modified form → one removal and one addition (R4, R5)
  - [ ] Duplicate form added → one addition (R5)
  - [ ] Empty source valid; empty vs non-empty both directions (R1)
  - [ ] Invalid `before` → error naming `before`; invalid `after` →
    error naming `after`; both invalid → `before` error only (R7,
    first-input-wins per design)
- [ ] Add additional-criteria tests: results are EDN-compatible data
  (R6); no evaluation of analysed code — test with reader-level
  constructs (tagged literal `#foo {:x 1}`, reader conditional
  `#?(:clj 1 :cljs 2)`) and assert a successful result map, not an
  error; EDN compatibility (R6): for a representative result containing
  tagged-literal forms, assert `(edn/read-string (pr-str result))`
  round-trips to an `=` value; repeated calls return equal results
  (determinism)
- [ ] Run `clj -M:test`; full suite green
- [ ] Run `bb test` to exercise Babashka compatibility; record outcome
- [ ] Record outcome in implementation.md