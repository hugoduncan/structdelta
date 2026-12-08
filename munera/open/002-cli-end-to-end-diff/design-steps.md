# Design steps: follow-ups from plan review

- [x] Add `bb fmt check` and `bb lint` to the verification pass (Slice 2
      or final verification): new files `src/structdelta/cli.clj` and
      `test/structdelta/cli_test.clj` must pass the project's existing
      formatting and lint gates defined in `bb.edn`.
- [x] Run `bb test` after Slice 1, not only after Slice 2: Slice 1
      modifies `structdelta.test-runner`, which `bb test` also uses; an
      early check catches runner-registration breakage sooner.
- [x] Correct the plan/steps wording for test-runner registration: there is
      no `run-tests` function in `structdelta.test-runner`; `-main` calls
      `clojure.test/run-tests` inline. Registration means requiring
      `[structdelta.cli-test]` and adding `'structdelta.cli-test` to the
      existing `t/run-tests` call (plan review, Slice 1 step 3).