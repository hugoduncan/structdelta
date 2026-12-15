# Plan: Replace single-file CLI with revision-range diff

## Overview

Rewrite `src/structdelta/cli.clj` so the CLI diffs two git revisions
via `structdelta.core/diff-revision-range`. The three-part CLI shape
(`run`, `-main`, `fail!`/`print-line!`) is preserved; only argument
handling, repository discovery, and delegation change. Tests in
`test/structdelta/cli_test.clj` are rewritten around fixture repos
(mirroring acceptance examples X1–X5). `README.md` Usage and Maturity
sections are revised (human decision on SCOPE_QUESTION). No changes to
`structdelta.core`, `structdelta.git`, or the library API.

## Implementation order

### Slice 1: CLI rewrite (`src/structdelta/cli.clj`)

Steps:

1. **Add private `(repo-root dir)` helper.** Runs
   `git rev-parse --show-toplevel` via `babashka.process/shell` with
   the spawn options duplicated from `structdelta.git/run-git`
   (`{:out :string :err :string :continue true}` and env
   `GIT_CONFIG_GLOBAL "" GIT_CONFIG_SYSTEM ""`, per design), plus
   `{:dir dir}` so the searched directory is explicit. Returns a
   trimmed path string on zero exit, nil otherwise; never throws on
   non-zero git exit (R4's handled-failure guarantee is structural:
   `:continue true` suppresses throw; a missing git binary falls under
   R4's permitted unexpected-internal-error path, same assumption as
   `run-git`). Requires: nothing. Check: scratch call from a fixture
   repo and a subdirectory returns the root path; from a fresh temp
   dir returns nil.

2. **Rewrite `run`'s decision sequence.** Delete `read-source` and the
   `compare-top-level-forms` require (single-file mode is removed).
   New sequence in `run`:
   1. `(not= 2 (count args))` → usage line
      `structdelta: usage: structdelta <before> <after>` on err, exit
      1 (R1, R4, X5).
   2. Discover the repository root with
      `(repo-root (System/getProperty "user.dir"))`; nil → fixed
      message `structdelta: not inside a git repository` on err, exit
      1 (R2, R4, X3).
   3. Delegate `(diff-revision-range repo before after)`:
      - `{:error msg}` → `fail!` passes the message through verbatim,
        exit 1 (bad-ref messages come from task 006 unchanged; X4).
      - success → `(print-line! out (pr-str result))`, return 0 (R3);
        `{:files []}` prints as ordinary EDN, no special case.
   `fail!` and `print-line!` stay as-is. Nothing is written to `out`
   before a successful delegation, so "stdout empty on every failure"
   holds structurally. Requires: step 1. Check: manual invocations for
   arg-count mismatch, non-repo cwd, bad ref, and a real fixture pair.

Cwd seam (design open question 1, resolved here): the design hint is
adopted — `repo-root` takes `dir` explicitly rather than reading cwd
implicitly at git-spawn time, and `run` passes `(System/getProperty
"user.dir")`. This gives tests a deterministic injection point without
process-level invocation. Fallback if a problem emerges: stub the
helper with `with-redefs` in tests instead of varying `user.dir`; same
seam shape, different mechanism (record whichever is used in
implementation.md).

### Slice 2: CLI tests (`test/structdelta/cli_test.clj`)

Steps:

3. **Rewrite the test suite around fixture repos.** Replace temp-file
   fixtures with reuse of `test/structdelta/git_fixtures.clj` builders
   (e.g. `create-simple-fixture!` / `create-two-commit-fixture!`; pick
   the lightest builder that yields two diffable revisions). One
   `deftest` per acceptance example, all through `(run args sw1 sw2)`:
   - X1: two revisions in the fixture repo → status 0; stdout parses
     as one EDN form containing `:files`; stderr empty.
   - X2: same call with cwd a subdirectory of the fixture repo →
     byte-identical behaviour to X1 (bind `user.dir` around the call,
     restore after).
   - X3: cwd a fresh non-repo temp dir → status 1; one stderr line
     containing "not inside a git repository"; stdout empty.
   - X4: bad second revision → status 1; stderr matches
     `#"revision not found: no-such-ref"` (exact substring from
     `resolve-revision`); stdout empty.
   - X5: 0, 1, and 3 args → status 1; usage line naming `<before>
     <after>` on stderr; stdout empty.
   The suite must not depend on this project's own git repository
   state. Requires: steps 1–2. Check: `clj -M:test` green for the CLI
   namespace.

Edge cases pinned by unit tests beyond X1–X5: none identified in the
design; empty-range `{:files []}` printing is exercised implicitly only
if a fixture yields an empty range, and the design assigns it no test
(library level covers it). Do not add.

### Slice 3: docs, quality gates, artifacts

Steps:

4. **Revise README.md.** Two sections (human decision):
   - Usage: document two-revision invocation (`bb diff <before>
     <after>` and `clojure -M -m structdelta.cli <before> <after>`),
     revisions as full SHA, tag, or branch name; discovery from the
     current working directory; one EDN form with `:files` on stdout;
     `structdelta: <msg>` + non-zero exit on handled failure.
   - Maturity: reword "compares two Clojure files" to revision-range
     diffing; drop the "end-to-end diffing of two revisions is future
     work" claim; optionally keep the task 006 repeated-resolution
     caveat as a named limitation.
   `bb.edn`'s `diff` task doc stays stale (no human decision covers
   it); noted as an open follow-up, not updated here. Requires: steps
   1–2 (behaviour must exist before documenting). Check: no document
   in the repository describes single-file diff usage as current.

5. **Quality gates.** `bb fmt check` (fix if needed), `bb lint`, then
   `clj -M:test` and `bb test`; all green on both runtimes. Requires:
   step 3.

6. **Artifacts and commit.** Record execution decisions in
   `task-decisions.md` (cwd seam choice, repo-root duplication
   rationale carried from design, README/bb.edn scope outcome); fill
   `implementation.md` per slice; tick `steps.md`; commit. No new
   project-wide decision expected beyond what the design already fixed
   (repo-root placement is task-scoped and reversible). Requires: step
   5.

## Decisions implemented (design traceability)

- Design "Command structure" (three-part shape preserved, exact usage
  text, fixed no-repo message): steps 2, 3.
- Design "Repository discovery helper" (`repo-root`, duplicated spawn
  options, never-throw on non-zero exit, git-absent as unexpected
  error): step 1; unit-checked in step 3 via X2/X3.
- Design hint for open question 1 (explicit cwd argument): adopted in
  step 1/`run` wiring; fallback recorded above.
- Design "Failure model" (single handled-failure path, no catch-all,
  stdout-empty-structurally): step 2, asserted by X3–X5 stdout-empty
  checks.
- Design "Testing design" (fixture repos only, X1–X5 mapping, exact
  X4 substring): step 3.
- Design "Scope of change" (README Usage + Maturity in scope; bb.edn
  deferred): step 4.
- Inherited constraints: no library-API changes (`structdelta.core`,
  `structdelta.git` untouched); delegation to `diff-revision-range`
  unchanged (task 006 contract).

## New project-wide decisions

None identified. All new choices (cwd seam, repo-root placement) are
task-scoped and recorded in `task-decisions.md`.

## Risks and fallbacks

- Cwd seam: `(System/getProperty "user.dir")` + `{:dir dir}` is
  deterministic in-process, but if babashka behaves unexpectedly, fall
  back to `with-redefs` on `repo-root`; record the technique chosen.
- Fixture builder choice: if no existing builder gives two cheaply
  diffable revisions with a clean branch/tag pair, add the lightest
  new builder to `git_fixtures.clj` (established convention) rather
  than extending an unrelated one.
- bb.edn staleness: accepted by scope; surface as an obstacle if a
  later consumer complaint makes deferral untenable (would need a
  design revision, so do not decide silently).

## Self-review note

Covered: every design section maps to a step; X1–X5 each have a named
test; README's two sections are both planned; bb.edn exclusion is
explicit. Gaps checked: no library-file edits (per design scope); no
new acceptance tests invented beyond the design; unit test needs are
limited to discovery-helper behaviour exercised through X2/X3. Ready
to implement.