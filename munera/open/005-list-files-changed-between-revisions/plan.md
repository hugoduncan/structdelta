# Plan: List files changed between two revisions

## Approach

Note (post-review): TD-01/TD-02 in `task-decisions.md` supersede the
visibility and parser-name details below — `changed-files` is public
and the parser is named `parse-name-status` (no bang). A later review
follow-up also updated the README Maturity section, contradicting the
"No README change" statement below and in the self-review note.

No new namespaces. The design maps onto three code changes, all in
existing files:

1. `src/structdelta/git.clj`: promote the private `resolve-revision`
   to a public var (visibility change only), add a private
   `parse-name-status!` parser and a private `changed-files` query
   built on the existing hardened `run-git`.
2. `src/structdelta/core.clj`: add the public facade function
   `changed-files-between`, delegating to the git query. Core gains a
   require of `[structdelta.git :as git]`; alias convention matches
   tests and consumers (`git`, per task 003 precedent). No new
   namespace, so no new alias decision beyond this require.
3. `test/structdelta/git_test.clj`: extend the existing fixture
   helpers with a rename-capable multi-commit fixture builder and add
   one test file for the new behaviour — `test/structdelta/core_test.clj`
   gets the facade tests, `git_test.clj` gets the query-level edge
   cases. Both files already exist and are registered in the test
   runner; no runner change needed.

No dependency changes (`babashka/process`, `babashka.fs` already
present). No README change (no CLI surface, R exclusions).

Testing style follows testing-without-mocks: real fixture git repos
in temp dirs via `fs/with-temp-dir`, reusing the existing
`run-git!`/helper patterns in `git_test.clj`. The rename fixture must
use content-preserving renames (`git mv` with unchanged content) so
git emits R records; this was called out as an assumption in design.

Implementation order: two slices. Slice 1 delivers the full feature
with unit tests under both test invocations. Slice 2 closes out
quality gates and artifacts.

## Slice 1: implementation and unit tests

Steps (in order):

1. **Expose revision resolution.** In `src/structdelta/git.clj`,
   change `resolve-revision` from `defn-` to `defn` with a docstring
   stating the result-map convention. Implements design decision 2
   (reuse, single source of truth) and R5. Requires: nothing. Check:
   existing `git_test` suite still green (`bb test`) — this step must
   be behaviour-neutral.

2. **Implement the changed-files query.** In
   `src/structdelta/git.clj`, add private `changed-files` with a
   docstring in the style of `checkout-revision`:
   - validate repo with the same `rev-parse --git-dir` check as
     `checkout-revision` (R6);
   - resolve both revisions via `resolve-revision`; on error return
     that error map unchanged (R5, R6);
   - run `git diff-tree -r --name-status -M -z sha1 sha2` through the
     existing `run-git` (R8, design decision 1: plumbing with `-z`);
   - on non-zero exit return `{:error ...}` naming git's stderr;
   - parse NUL-delimited records via a private parser into sorted
     vectors of maps: `{:status :added|:deleted|:modified :path s}`,
     renames as `{:status :renamed :from s :to s :similarity n}`;
     unknown status token (e.g. `U`, `T`) or malformed record
     returns `{:error ...}` — never silently dropped, never thrown
     (R6, design decision on defensive parsing);
   - success value `{:files [...]}` sorted by path, plain EDN data
     (R3, R4, R7).
   Implements R1–R8 at the query level and design decisions 1–5.
   Requires: step 1. Check: namespace loads under both runtimes; a
   quick REPL check against a scratch fixture repo returns a correct
   `{:files [...]}` for a known commit pair.

3. **Add the public facade.** In `src/structdelta/core.clj`, add
   `(defn changed-files-between [repo-path revision-a revision-b]
   ...)` delegating to `git/changed-files`; docstring states arguments
   and both result shapes. Implements R1 (interface location, D-05
   core/git split) and R6 pass-through. Requires: step 2. Check:
   `bb test` green; scratch REPL call through the facade matches the
   git-level result.

4. **Extend fixture helpers.** In `test/structdelta/git_test.clj`,
   add a builder (following `create-fixture-repo!` style) creating a
   repo with: an initial commit containing added, modified and deleted
   files plus one non-Clojure file; a later commit performing
   content-preserving renames (`git mv`) of two files including one
   under a path with a space and one non-ASCII filename; and tags and
   branches on the commits. Returns repo dir and both SHAs. This is
   test infrastructure, not production code. Requires: nothing (can
   run in parallel with steps 2–3). Check: builder produces a repo
   where `git diff-tree -r --name-status -M` on the two SHAs shows
   the expected R records (verified by the first query test).

5. **Write acceptance and edge-case tests** (one `deftest` per case,
   names follow existing `<behaviour>-<condition>-succeeds|fails`
   convention):
   - AC1: fixture two-commit pair; facade result contains exactly the
     added/modified/deleted files with correct statuses, and each
     rename as one entry with `:from`/`:to`; unchanged files absent;
     non-Clojure files present. Cross-check: compare against the
     in-test git oracle for the same pair (R1–R4). (Superseded: the
     oracle is the `-z` plumbing call `git diff-tree -r --name-status
     -M -z`, not plain `git diff --name-status -M`, because porcelain
     quotes non-ASCII paths.) Edge cases exercised here: rename under a path with a
     space; non-ASCII filename — both survive raw thanks to `-z`.
   - AC2: tag and branch inputs resolve like `checkout-revision`;
     abbreviated 7–39 hex SHA input returns the dedicated rejection
     error (inherited from `resolve-revision`).
   - AC3: non-repo directory path, unknown revision string, second
     argument bad — each returns `{:error ...}`, no throw.
   - AC4: success value survives `(-> result pr-str read-string)`
     unchanged.
   - Parser edge cases (git level): identical revisions yield empty
     `:files`; fabricated unknown-status input path is covered by
     whatever minimal seam the implementation offers (prefer testing
     through real git; if no real status code triggers it, test the
     private parser directly).
   Facade tests live in `core_test.clj` (require `[structdelta.git
   :as git]` fixture helpers or duplicate minimal builder — prefer
   moving the shared builder into a small helper namespace only if
   duplication is awkward; decide during implementation and record in
   task-decisions). Requires: steps 2–4. Check: `clj -M:test` green.

## Slice 2: quality gates and artifacts

Steps:

6. **Formatting, linting, dual runtime.** Run `bb fmt check` (fix if
   needed) and `bb lint`; then `clj -M:test` and `bb test`, both
   green. Verifies R8/AC5 across runtimes. Requires: step 5.

7. **Decision files and artifacts.** Record new project-wide decision
   candidates in `project-decisions.md` (plumbing-first `-z`
   convention; closed status keyword vocabulary with unknown-is-error
   rule — both recorded as candidate refinements for the Systura
   model, following task 004's format). Record execution decisions in
   `task-decisions.md` (private names, parser shape, fixture-builder
   placement). Fill `implementation.md` log entries as slices close.
   Update `steps.md`. Commit. Requires: step 6.

## Decisions implemented (design traceability)

- Design decision 1 (plumbing `-z` over porcelain): step 2.
- Design decision 2 (reuse `resolve-revision` by making it public):
  step 1.
- Design decision 3 (renames on, default similarity, score exposed):
  step 2; verified by AC1 tests.
- Design decision 4 (query in git, facade in core, D-05): steps 2–3.
- Design decision 5 (no short-circuit): respected — nothing added;
  identical-revision case covered in step 5 edge tests.
- Inherited project decisions honoured: D-01/D-08 (babashka only),
  task 003 D3 (revision rules untouched).

## Risks and fallbacks

- Rename detection depends on git's default similarity; if a system
  git behaves differently the AC1 cross-check against
  `git diff --name-status -M` (superseded: oracle is the `-z`
  plumbing `git diff-tree -r --name-status -M -z` call) uses the same
  local git, so the tests
  stay honest. If rename records prove flaky in fixtures (content
  drift in `git mv`), fall back to recording the actual behaviour and
  adjusting the fixture, not the requirements — renames with changed
  content are legitimately delete+add per design assumption.
- Test-runner registration: both test files already exist; if the
  builder is shared into a helper namespace, that namespace must be
  added to `bb.edn`/test paths only if outside `src` or `test`
  (expected not to be).

## Self-review note

Covered: every design concept maps to a step; all five ACs have named
tests; unit edge cases enumerated for parser, resolution, and repo
validation. Gap check: no step edits README (correctly — no CLI);
docs/architecture.md needs no change (no architectural decision new
to it). Ready to implement.
