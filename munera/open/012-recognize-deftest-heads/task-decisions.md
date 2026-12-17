# Task decisions: task 012

Task-internal execution decisions. The owner's scope decisions (D1/D2)
live in requirements.md and are referenced, not restated, here.

## TD-01: implement as a single set-membership change plus tests

Per design: the only code change is adding `deftest` to
`docstring-definition-heads` in `src/structdelta/core.clj`. No new
functions or special-case paths (keeps PD-03 / task 009 R5 intact).

## TD-02: acceptance tests colocated in `test/structdelta/core_test.clj`

Tests use the existing state-based style (call
`structdelta.core/compare-top-level-forms`, assert on selected
`:name`/`:type`/`:doc` keys); no mocks, matching the rest of the suite.
One new `deftest` block covering AC1–AC3.

## TD-03: verify under both runtimes

Per steps.md, `clj -M:test` and `bb test` must both be green before
slice 1 closes (project convention for dual-runtime verification).
## TD-04: precedence-discrepancy test asserts actual behaviour

The AC2 "leading string vs pre-name ^{:doc}" test documents current
code (leading string wins) with an NB comment rather than the TD-09
wording, because fixing the code is out of scope here; follow-up item
added in steps.md for owner ruling. Superseded by TD-10: the owner has
ruled; see that entry for the correction this decision anticipated.

## TD-10: owner ruling — a leading string wins over a pre-name `^{:doc}` (amend documents, keep code)

The owner ruled on the Cluster A finding (RTI-01 / TS-ADVISORY-01 /
review-task-docs-A1). Ruling criteria: correctness, simplicity, and
preserving optionality. Decision: **amend the decision text and docs to
match actual behaviour; do not change `pre-name-walk`.**

Rationale:
- Correctness: the code's other asserted precedence (post-name string
  beats `^{:doc}`) already means "position, not kind, decides". A rule
  where a leading string also beats a pre-name `^{:doc}` is coherent;
  the TD-09 wording (metadata first) would make precedence incoherent.
- Simplicity: docs-only change, zero regression surface. A code fix to
  `pre-name-walk` would alter `defn` behaviour inherited from closed
  task 009 for a doubly-rare input shape.
- Optionality: behaviour is unchanged, so reversing this later stays a
  small scoped follow-up (touching `pre-name-walk` plus its tests).

The rule to record: for docstring definition heads, precedence is
post-name string > pre-name `^{:doc}` > legacy leading string; and when
a leading string coexists with a pre-name `^{:doc}`, the leading string
wins (the code's actual behaviour, previously contradicted by task 009
TD-09's wording). Task 009 TD-09 is amended in place with a pointer to
this ruling.

Also decided: add the TTR-01 middle-leg test (`(deftest ^{:doc "m"} foo
body)` claims doc `"m"`) in this correction pass, and fold CS-M1 (re-wrap
`docs/architecture.md` lines 36–37) into it.

## TD-11: owner ruling — reopen D1; `deftest` is a plain definition head

The user challenged the PD-05 premise ("deftest does not have doc
strings"). Empirical verification confirmed it on both counts (see
PD-06 for evidence). Owner ruled option (a): reopen the D1 premise.

Implementation:
- New private set `plain-definition-heads` (`#{deftest}`) in
  src/structdelta/core.clj; `named-heads` = value-binding ∪ plain
  ∪ docstring ∪ ns.
- `pre-name-walk`: for non-docstring heads, a leading string is
  skipped (not claimed as doc); doc return paths are gated on
  `docstring-take?`. `pre-name-region` and post-name claiming needed no
  change: they are already scoped by head class.
- Test block renamed to `compare-deftest-is-a-named-head-succeeds`;
  assertions re-cut: strings never claimed, `^{:doc}` still claimed,
  degrade rules unchanged. TRR-A1 resolved — no string-doc leg exists.
- TD-10's leading-string precedence is unaffected; it was always scoped
  to docstring definition heads.

Both runtimes green after the change: 190 tests / 894 assertions,
0 failures (`clj -M:test` and `bb test`).
