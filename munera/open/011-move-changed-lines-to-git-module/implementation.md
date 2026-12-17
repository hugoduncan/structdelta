# Implementation

- ambiguity review added 1 new design step (design-steps.md): with-git-diff-shim handler cannot see argv; newline-in-path and R5b unit tests need path-sensitive shims — decide fixture extension vs targeted custom with-redefs during planning.
- second ambiguity/design review (2026-12-17): no new actionable feedback; design consistent with requirements and TD-07 fixture already implemented

## Implementation pass (2026-12-16)

- Slice 1: `changed-lines-by-sha` added to structdelta.git after
  changed-files-by-sha, on top of run-git; benign-mode-re moved with it;
  private one-line duplicated per TD-05. Happy-path test in git_test pins
  records (two hunks for the fixture edit; omitted counts default to 1 —
  note the fixture's insertion emits an explicit old-count 0 hunk).
- Slice 2: analyse-non-clojure-entry re-pointed at git/changed-lines-by-sha;
  changed-lines-result, benign-mode-re and the babashka.process require
  deleted from core. Grep confirms src/ builds git spawn options only in
  run-git (AC1/AC5).
- Slice 3: newline-in-path one-line error test migrated to git_test using
  fx/with-git-diff-shim with fired-exactly-once assertion; behaviour-level
  coverage for mode-only, empty add/delete, tricky names and forced diff
  failure retained in core_test through diff-revision-range (superset holds);
  R5a (mode + content reports real ranges) and R5b (metacharacter/colon
  path matched literally, argv recording verifies :(literal) prefix) added.
- Slice 4 verification: bb fmt check, bb lint (0 errors/warnings),
  clj -M:test and bb test all green — 187 tests, 879 assertions, on both
  runtimes.
- No stale changed-lines-result references remain in src/ or test/.
