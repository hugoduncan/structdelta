# Design follow-up: plan review (2026-12-15)

Actionable findings from the plan review, for disposition during design
revision or implementation.

## Existing-restriction tests not fully inventoried

- [x] The plan's old-test replacement list is incomplete. Additional
      existing tests encode the narrow syntax and must be replaced or
      inverted: `head-specifier-gives-error` (asserts `HEAD` rejected),
      `unresolvable-specifier-gives-error` (asserts `main~1` rejected —
      now an accepted class), and `changed-files-abbreviated-sha-gives-error`
      (`git_test.clj`; the plan names only `core_test.clj`). Enumerate all
      assertions matching "revision not found"/"not accepted" in tests,
      docs, and `cli_test.clj` (e.g. the pinned `revision not found:
      no-such-ref` stderr match) before slice 2's sweep.

## Tag/branch collision semantics change

- [x] `tag-and-branch-same-name-resolves-to-tag-succeeds` asserts a
      structdelta policy (tag wins over branch on name collision). After
      the rewrite, bare `shared-name` follows git's rev-parse precedence
      instead; per R6 the test's expectation is design-owned. Decide:
      qualify to `refs/tags/shared-name` (keeps the tag-wins property via
      git) or invert to match unqualified bare-name behaviour.
      Dispositioned in plan.md slice 1 step 3 and steps.md slice 1;
      final choice made during implementation.

## Ambiguous-argument message not pinned

- [x] R6 says where git fails on ambiguity, one `{:error msg}` naming the
      input is returned; A1a's live-git delegation covers resolution but
      no planned step pins the error shape for a git-failing ambiguous
      ref. Add one assertion if such a fixture is cheap; otherwise note
      the gap deliberately in implementation.md. No cheap fixture exists;
      gap recorded in plan.md slice 1 step 3 and noted here as
      deliberate (A3 unresolvable-input tests cover the error shape).

## Non-blocking observation

- Fixture plumbing: `git_fixtures.clj` has `run-git!`, so live-git
  expectations are feasible as planned; collision and remote fixtures
  need new helpers (steps.md already covers this).