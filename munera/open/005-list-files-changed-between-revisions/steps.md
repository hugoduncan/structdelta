# Steps: list files changed between two revisions

## Slice 1: implementation and unit tests

- [x] Expose `resolve-revision` in `structdelta.git` (defn-, docstring;
      behaviour-neutral — existing `bb test` green)
- [x] Implement private `structdelta.git/changed-files`: repo check;
      resolve both revisions; `git diff-tree -r --name-status -M -z`;
      NUL parser to sorted `{:files [...]}`; unknown status is error;
      never throws (implemented as public `changed-files` + private
      `parse-name-status`; see task-decisions TD-01/TD-02)
- [x] Quick REPL check against a scratch fixture repo (both runtimes)
- [x] Add `structdelta.core/changed-files-between` facade delegating
      to the git query; docstring covers args and result shapes
- [x] Extend test fixtures: multi-commit builder with add/modify/
      delete, content-preserving renames (`git mv`), paths with spaces
      and non-ASCII names, tags (branch fixture dropped after review:
      `git branch main` is flaky when the default branch is `main`)
- [x] AC1 test: fixture pair returns exactly the expected changed
      files; renames are single entries with `:from`/`:to`; unchanged
      files absent; cross-checked against the same `-z` plumbing call
      (porcelain quotes non-ASCII paths, so plain `git diff
      --name-status -M` is not a valid oracle)
- [x] AC2 tests: tag input resolves; branch inputs resolve (tested at
      git level and facade); abbreviated SHA gives the inherited
      rejection error
- [x] AC3 tests: non-repo dir, unknown revision (either argument) —
      `{:error ...}`, no throw
- [x] AC4 test: success value round-trips through `pr-str`/`read-string`
- [x] Edge tests: identical revisions give empty `:files`; unknown
      status handled per parser design
- [x] `clj -M:test` green

## Slice 2: quality gates and artifacts

- [x] `bb fmt check` (fix if needed) and `bb lint` clean
- [x] `bb test` green (AC5, R8)
- [x] Write `project-decisions.md` (candidate Systura refinements:
      `-z` plumbing convention; closed status vocabulary with
      unknown-is-error rule)
- [x] Write `task-decisions.md` (private names, parser shape, fixture
      builder placement)
- [x] Update `implementation.md` log; update steps.md; commit
