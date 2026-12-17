# Design steps (ambiguity review follow-ups)

- [x] D5 test-migration gap: RESOLVED by TD-07 (2026-12-16, human owner):
  extend `fx/with-git-diff-shim` — record each matched call's argv alongside
  opts in `*git-diff-shim-calls*` (handler signature unchanged), giving the
  newline-in-path test and R5b per-pathspec sensitivity. Bespoke
  `with-redefs` rejected to keep one shim idiom across migrated tests. Every
  forced-failure test still asserts its shim fired (R5). Implementation of
  the fixture change is part of the test-migration step.