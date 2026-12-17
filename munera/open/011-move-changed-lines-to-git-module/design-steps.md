# Design steps (ambiguity review follow-ups)

- [ ] D5 test-migration gap: `fx/with-git-diff-shim`'s handler receives
  only the call's opts map, not argv, so it cannot force a failure for a
  specific pathspec or count matches per path. The newline-in-path
  one-line-error test (path-conditional forcing, fired-count exactly 1)
  and R5b's unit-level literal-matching tests need argv-sensitive
  shims. Decide in plan/design: extend `with-git-diff-shim` (e.g. pass
  argv to the handler or record argv per call) or keep targeted custom
  `with-redefs` for those cases. Either way, every forced-failure test
  must still assert its shim fired (R5).