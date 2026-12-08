# Design steps: follow-ups from review

- [ ] Abbreviated commit SHAs (e.g. `a1b2c3d`): the design's 40-hex
  regex sends them to the tag/branch checks, which fail, producing a
  "revision not found" error even though the revision exists. R1 says
  "commit SHA" without specifying full length, and R7 requires errors
  to say which case failed. Decide: either accept abbreviated SHAs
  (resolve via `git rev-parse --verify <sha>^{commit}` with a
  uniqueness check) or reject them explicitly with a message stating
  that only full 40-character SHAs are accepted. Record the decision
  in task-decisions.md.