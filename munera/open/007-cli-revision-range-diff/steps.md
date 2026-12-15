# Steps: 007 CLI revision-range diff

## Slice 1: CLI rewrite

- [x] Step 1: private `(repo-root dir)` in `structdelta.cli` —
      `git rev-parse --show-toplevel` via `babashka.process/shell`,
      spawn options duplicated from `run-git` (`:continue true`,
      `GIT_CONFIG_*` neutralisation, explicit `:dir dir`); return path
      string or nil; never throws on non-zero exit (R2, R4)
- [x] Step 2: rewrite `run` — delete `read-source`/`compare-top-level-forms`;
      arg-count check with new usage line (R1, X5); discover via
      `(repo-root user.dir)`, fixed "not inside a git repository" on nil
      (R2, X3); delegate to `diff-revision-range`, verbatim error
      passthrough via `fail!` (X4), `pr-str` result + exit 0 on success
      (R3); stdout untouched until success

## Slice 2: CLI tests

- [x] Step 3: rewrite `cli_test.clj` on fixture repos — X1 (success,
      one EDN form with `:files`), X2 (subdir cwd, identical behaviour),
      X3 (non-repo cwd, stderr message, empty stdout), X4 (bad ref,
      `"revision not found: no-such-ref"` substring), X5 (0/1/3 args,
      usage line); `clj -M:test` green

## Slice 3: docs, quality gates, artifacts

- [x] Step 4: revise README.md Usage and Maturity sections and the
      `bb.edn` `diff` task doc to revision-range diffing; drop "future
      work" claim; no document describes single-file usage as current
      (bb.edn in scope by human decision)
- [x] Step 5: quality gates — `bb fmt check`, `bb lint`, `clj -M:test`,
      `bb test` all green
- [x] Step 6: record decisions in `task-decisions.md`; fill
      `implementation.md`; commit

## Review follow-ups (implementation review)

- [ ] Strengthen X1 (`success-revision-range-in-repo`) content
      assertion: assert something derived from the fixture — e.g. that
      `(:files form)` includes `src.clj` — so an argument-passing
      regression in `run` cannot pass vacuously; while doing so, either
      drop `success-from-subdirectory` or rename it to state it covers
      cwd-independence through the stub seam (it is near-tautological:
      both calls inject the identical root)
- [ ] Resolve the D1/D2 revisit condition: `repo-root` duplicates
      `run-git`'s spawn options and `structdelta.git/repo-or-error` is a
      near-sibling of repository discovery; extract one shared private
      helper into `structdelta.git`, or record an explicit deferral
      decision in `task-decisions.md` (do not leave the satisfied
      revisit condition unaddressed)