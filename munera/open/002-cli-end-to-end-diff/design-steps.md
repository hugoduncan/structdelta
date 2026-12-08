# Design steps: follow-ups from plan review

- [ ] Add `bb fmt check` and `bb lint` to the verification pass (Slice 2
      or final verification): new files `src/structdelta/cli.clj` and
      `test/structdelta/cli_test.clj` must pass the project's existing
      formatting and lint gates defined in `bb.edn`.
- [ ] Run `bb test` after Slice 1, not only after Slice 2: Slice 1
      modifies `structdelta.test-runner`, which `bb test` also uses; an
      early check catches runner-registration breakage sooner.