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

## Review follow-ups (implementation review, 2026-12-12)

- [ ] Fix fixture rename-detection hermeticity: repo sets no
      `diff.renames`/`diff.renameLimit`, so host git config can turn
      renames into delete+add and fail four tests spuriously
      (must-fix). Set e.g. `git -c diff.renames=true ...` or a
      repo-local `config diff.renames true` in the fixture init.
- [ ] `parse-name-status`: `(vec (remove str/blank? tokens))` over-removes
      and would mis-pair status/path after an all-whitespace filename;
      strip only the single trailing empty token instead.
- [ ] Add a direct assertion of the sorted `:files` invariant (design
      Q-01 determinism); current tests convert to sets or re-sort, so
      unsorted output would pass.
- [ ] De-duplicate the ~60-line fixture / `run-git!` / `assert-success`
      copied verbatim between `git_test.clj` and `core_test.clj`
      (copies have already drifted: git copy sets `core.autocrlf input`,
      core copy does not); revisit TD-03 with a shared test namespace.
- [ ] Update stale `structdelta.git` namespace docstring ("Shallow
      checkout of a single revision") to cover resolution and
      tree comparison.
- [ ] Update stale "Current scope note" in `docs/requirements.md`
      (git revision input is now delivered as
      `structdelta.core/changed-files-between`); consider the README
      Maturity section too.
- [ ] Rename misleading binding `resolved` in `changed-files` (it holds
      an error message, e.g. `res-error`).
- [ ] Hoist the status→kind map out of the `parse-name-status` loop to a
      top-level private def; keep one source of truth for the closed
      vocabulary (the A/M/D branch currently restates it).
- [ ] Extract duplicated repo check (`rev-parse --git-dir` + error
      message) shared by `checkout-revision` and `changed-files` into a
      small private helper.
- [ ] Fix steps.md Slice 1 wording: "Expose `resolve-revision` …
      (`defn-`, docstring)" reads as if it stayed private; it was
      promoted to public (TD-01).
- [ ] `resolve-revision` docstring cites "design D3", a task-artifact
      reference not resolvable from the source; state the rule directly.
- [ ] Low priority: consider memoizing/read-only shared fixtures in
      tests (~12 tests each rebuild the same repo); only if suite
      runtime becomes noticeable.
