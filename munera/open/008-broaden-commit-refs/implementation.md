# Implementation notes: task 008

- design review (2026-12-15): no ambiguity or inconsistency feedback; design satisfies R1–R7 and A1–A6. The only open item (A1a assertion-style pinning question) is already recorded in design.md as non-blocking with a safe default.
- requirements+design review (2026-12-15, second pass): no new actionable ambiguity or inconsistency feedback; trailing `--` rev-parse form re-verified empirically (option-looking inputs fail as "Needed a single revision", exit 128). Implementation note for later steps: git rejects any revision name containing whitespace or newline (`git check-ref-format --branch` fails), so R1's accepted-input space contains no such strings; the error message `"cannot resolve revision: <input>"` therefore stays one line by construction, and `perform-checkout`'s fetch of the resolved full SHA receives only hex-SHA input — no quoting concerns.
- plan review (2026-12-15): see design-steps.md. Main gaps: the old-test
  inventory is incomplete (`head-specifier-gives-error`,
  `unresolvable-specifier-gives-error`,
  `changed-files-abbreviated-sha-gives-error`, and the pinned
  `revision not found` stderr match in `cli_test.clj`), and the existing
  tag-wins-over-branch collision test's expectation is a design decision
  under R6, not an implementation detail.
- plan-review follow-up (2026-12-15): all three actionable
  design-steps.md items dispositioned in plan.md/steps.md; boxes ticked.
  Verified inventory of old-restriction assertions by grep:
  `git_test.clj` lines ~138/177/208/218/563/581-585/642 (`revision not
  found` or "not accepted"), `core_test.clj` abbreviated-SHA
  pass-through, `cli_test.clj:69` pinned `revision not found:
  no-such-ref`. Deliberate gap: no cheap fixture for a git-failing
  ambiguous ref, so R6's one-error-on-ambiguity shape is covered only
  indirectly via the A3 unresolvable-input tests. Implementation must
  decide the collision-test policy (qualify to `refs/tags/shared-name`
  preferred) and record it here. Stale narrow-syntax text lives in
  `git.clj` namespace doc, lines ~73-75/104-108/292-296, `core.clj:172`,
  README usage section (~line 35).
- plan-review follow-up, second pass (2026-12-15): both remaining
  design-steps.md items dispositioned in plan.md/steps.md; boxes ticked.
  Notes for implementation:
  - Grep sweep must include `abbrev` (e.g. `core_test.clj:312`,
    `diff-revision-range-bad-endpoint-revisions-give-listing-errors-fails`
    uses an abbreviated SHA as a bad endpoint and currently asserts both
    endpoints error — rework so the abbreviated case becomes a success
    expectation, keeping an unresolvable input for the error path).
  - A2 "results identical" is checked directly: the test must assert
    equality of CLI/library results between the broadened revision and
    the equivalent full-SHA run, not merely observe exit codes.
- plan review (2026-12-15, third pass): no new actionable feedback.
  Re-verified independently against live sources: old-test inventory in
  plan slice 1 step 3 matches greps of git_test/core_test/cli_test;
  stale narrow-syntax text list matches src/ and README; all A1-A6 map
  to concrete steps. Observation only: bb.edn task docs contain no
  restricted-syntax assertion, so that sweep item will be a no-op
  confirmation. Plan is implementation-ready; further plan reviews have
  diminishing returns.