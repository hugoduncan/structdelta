- no ambiguity review feedback
- Plan review follow-ups applied: `bb test` now runs after Slice 1 (shared runner), and `bb fmt check` + `bb lint` added to final verification. Gates live in bb.edn (`fmt` shells out to cljfmt, `lint` to clj-kondo).
- Second plan review (against current source): plan is consistent with the
  design and codebase. One wording fix needed: `structdelta.test-runner` has
  no `run-tests` function; `-main` calls `clojure.test/run-tests` inline, so
  registering `cli-test` means adding `'structdelta.cli-test` to that call.
  Tracked in design-steps.md.

- Plan-review follow-up applied: test-runner registration wording
  corrected in plan.md (Slice 1 step 3) and steps.md. Registration =
  require `[structdelta.cli-test]` + add `'structdelta.cli-test` to the
  `t/run-tests` call inside `structdelta.test-runner/-main`
  (`test/structdelta/test_runner.clj`); there is no `run-tests`
  function in that namespace. design-steps.md item marked done; all
  follow-ups now complete.
