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