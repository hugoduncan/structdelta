# Steps: list files changed between two revisions

## Slice 1: implementation and unit tests

- [ ] Expose `resolve-revision` in `structdelta.git` (defn-, docstring;
      behaviour-neutral — existing `bb test` green)
- [ ] Implement private `structdelta.git/changed-files`: repo check;
      resolve both revisions; `git diff-tree -r --name-status -M -z`;
      NUL parser to sorted `{:files [...]}`; unknown status is error;
      never throws
- [ ] Quick REPL check against a scratch fixture repo (both runtimes)
- [ ] Add `structdelta.core/changed-files-between` facade delegating
      to the git query; docstring covers args and result shapes
- [ ] Extend test fixtures: multi-commit builder with add/modify/
      delete, content-preserving renames (`git mv`), paths with spaces
      and non-ASCII names, tags and branches
- [ ] AC1 test: fixture pair returns exactly the expected changed
      files; renames are single entries with `:from`/`:to`; unchanged
      files absent; cross-checked against `git diff --name-status -M`
- [ ] AC2 tests: tag and branch inputs resolve; abbreviated SHA gives
      the inherited rejection error
- [ ] AC3 tests: non-repo dir, unknown revision (either argument) —
      `{:error ...}`, no throw
- [ ] AC4 test: success value round-trips through `pr-str`/`read-string`
- [ ] Edge tests: identical revisions give empty `:files`; unknown
      status handled per parser design
- [ ] `clj -M:test` green

## Slice 2: quality gates and artifacts

- [ ] `bb fmt check` (fix if needed) and `bb lint` clean
- [ ] `bb test` green (AC5, R8)
- [ ] Write `project-decisions.md` (candidate Systura refinements:
      `-z` plumbing convention; closed status vocabulary with
      unknown-is-error rule)
- [ ] Write `task-decisions.md` (private names, parser shape, fixture
      builder placement)
- [ ] Update `implementation.md` log; update steps.md; commit