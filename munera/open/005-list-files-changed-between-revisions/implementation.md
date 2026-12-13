# Implementation log: 005 list files changed between revisions

- Slice 1 delivered: `resolve-revision` made public; private
  `parse-name-status` parser and public `changed-files` query added in
  `structdelta.git`; `changed-files-between` facade added in
  `structdelta.core`. No new dependencies; works under bb and clj.
- Parser implementation notes: NUL splitting via an `indexOf` loop on
  `(str (char 0))` (regex escape forms proved fragile across
  runtimes); status dispatch via a string-key map; rename score
  validated against `^\d+$` before `parse-long`. A rename-record bounds
  off-by-one found during test authoring was fixed
  (`(<= (+ i 2) (dec token-count))`).
- Tests: multi-commit fixture with content-preserving renames,
  space/non-ASCII paths; AC1 cross-check uses the same `diff-tree -z`
  plumbing as production because porcelain `diff --name-status` quotes
  non-ASCII paths (would have caused a false mismatch). Facade tests in
  `core_test.clj`. Identical revisions pinned to `{:files []}`.
- Reviews: test review found nested `deftest` forms (inline-def) and a
  fixture flakiness risk (`git branch main` fails when the default
  branch is already `main`) — both fixed; cross-check helper switched
  to `-z`. Code review: score validation added, nested `if-let` error
  shadowing flattened. Remaining noted items: pre-existing `run-git`
  trims stdout (filenames with trailing whitespace unsupported — out of
  scope); `changed-files` visibility widening recorded in
  task-decisions TD-01.
- Quality gates green at slice close: `bb test`, `clj -M:test` (75
  tests, 0 failures), `bb fmt check`, `bb lint` all clean.
- Implementation review (facets: code, tests, docs): no must-fix in
  code; one must-fix test-hermeticity issue and 12 follow-up items added
  to steps.md.
