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
- [x] README Maturity section will be stale after this task: it says
      "Scaffolding stage only... The tool is not usable for diffing",
      which contradicts the delivered `bb diff` command. Plan Slice 2
      step 3 says to leave other README sections unchanged, which would
      keep the false statement. Decide during implementation: update the
      Maturity wording as part of R7 (preferred; documentation accuracy,
      not scope creep) or record an explicit deferral in
      task-decisions.md.
      Resolved by plan review: decision recorded in task-decisions.md —
      update the Maturity wording as part of R7. Plan Slice 2 step 3 and
      steps.md updated accordingly; implementation must follow.