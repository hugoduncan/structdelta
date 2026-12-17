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
added in steps.md for owner ruling.
