# Task decisions: task 013

Task-internal execution decisions. The durable, promotable decisions
live in project-decisions.md (PD-07..PD-10); owner rulings T-Q1..T-Q5
live in requirements.md and are referenced, not restated, here.

## TD-01: single private helper `pair-updated` in core.clj

Per design D5: one private function over the two labelled description
lists, called from `compare-top-level-forms` between excess computation
and result assembly. No new public functions; no similarity machinery
(T-Q1 ruling keeps the correlation surface to name + type).

## TD-02: acceptance tests colocated in existing test files

Tests use the existing state-based style (call the public functions,
assert on returned values); no mocks, matching the suite convention.
New pairing tests join `core_test.clj`; the text renderer case joins
`text_test.clj`. The task 009 pinning tests that assume one edit to a
named form reports removal + addition are updated in the same slice —
a test still passing on old behaviour would be a missed update, not
compatibility (requirements: supersession clause).

## TD-03: verify under both runtimes after every code slice

Per steps.md and project convention (tasks 009–012): `clj -M:test` and
`bb test` must both be green before a slice closes.