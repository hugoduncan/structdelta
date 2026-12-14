# Plan: Structured diff for a revision range

## Approach

No new namespaces. The design maps onto changes in two source files
and two test files, all existing:

1. `src/structdelta/core.clj`: add the public function
   `diff-revision-range` plus private helpers (Clojure-extension
   check, per-entry analysis, line-range git invocation and hunk-header
   parsing). Core already requires `[structdelta.git :as git]` (task
   005) and rewrite-clj; it gains a require of
   `[babashka.process :as process]` if not already present, and uses
   `babashka.fs` (already used per task 004). No new namespace, so no
   new alias decision.
2. `test/structdelta/git_fixtures.clj`: extend the shared fixture
   helpers with a builder that produces a repo exercising the full
   status matrix (modified/added/deleted/renamed `.clj`, changed
   non-Clojure file, tags/branches). This follows task 005's pattern
   of a rename-capable multi-commit builder; placement in the shared
   helpers namespace avoids duplication with `git_test.clj`'s existing
   builder (decide during implementation: extend `create-fixture-repo!`
   or add a sibling builder — record in task-decisions).
3. `test/structdelta/core_test.clj`: acceptance tests for AC1–AC7,
   following the existing `<behaviour>-<condition>-succeeds|fails`
   naming convention and testing-without-mocks style (real fixture git
   repos in temp dirs).

No dependency changes (`babashka/process`, `babashka.fs` present). No
README change (no CLI surface; requirements exclusion). No change to
`structdelta.git`: design D4 explicitly rejects a hunk-header helper
there; the line-range git call is direct via `babashka.process/shell`
with the same environment hygiene as the private `run-git` (duplication
risk accepted and recorded in D4).

Implementation order: three slices. Slice 1 delivers the core pipeline
(listing, checkout lifecycle, Clojure-file analysis) with unit tests.
Slice 2 adds non-Clojure line ranges and per-file error isolation.
Slice 3 closes out quality gates and artifacts. Each slice keeps the
suite green under both runtimes before proceeding.

## Slice 1: pipeline skeleton — listing, checkout, Clojure files

Steps (in order):

1. **Scaffold `diff-revision-range` with listing pass-through.** In
   `src/structdelta/core.clj`, add `(defn diff-revision-range
   [repo-path revision-a revision-b] ...)` whose body only calls
   `changed-files-between` and returns its result unchanged, with a
   docstring stating both result shapes (design decision 1; R2, D7).
   Implements: envelope reuse, empty-range passthrough. Requires:
   nothing. Check: namespace loads under `bb test`; calling the
   function on a fixture pair with a bad revision returns the same
   error as `changed-files-between` (unblocks part of AC6).

2. **Add checkout lifecycle.** Extend `diff-revision-range`: create
   two temp dirs via `babashka.fs/create-temp-dir`, call
   `git/checkout-revision` for each endpoint into its own dir, return
   the error (after cleanup) if either fails; capture the resolved
   `:sha` values from both results for later line-range use; wrap the
   whole body so `fs/delete-tree` with `{:must-exist? false}` runs in a
   `finally` covering every return path (design decision 2; R3, D2).
   Requires: step 1. Check: success and forced second-checkout-failure
   both leave no temp dirs behind (part of AC5; the full before/after
   snapshot test lands in slice 3 once all code paths exist).

3. **Analyse Clojure entries.** In the same function, per listed
   entry whose path (`:path` or `:to`) has extension `.clj`, `.cljc`,
   or `.cljs`: read the before/after file contents from the two
   checkouts (path joined onto checkout root; missing side reads as
   `""`, D6) with `clojure.core/slurp`, call
   `compare-top-level-forms` on them, and merge into an entry keyed
   `:diff`. Wrap per-entry work in `try` so an unexpected exception
   becomes `{:error msg}` under `:diff` (R4, R6, D3). Return
   `{:files [...]}` preserving the sorted order of the listing (R7).
   Non-Clojure entries temporarily pass through unchanged until slice
   2. Requires: step 2. Check: on a fixture pair with an edited `.clj`
   file, the entry's `:diff` equals the direct
   `compare-top-level-forms` result for the same contents (AC1);
   added/deleted/renamed `.clj` entries report all-added /
   all-removed / from-to diffs respectively (AC2).

## Slice 2: non-Clojure line ranges and error isolation

Steps:

4. **Implement the line-range helper.** Add a private function in
   `src/structdelta/core.clj` that runs
   `git diff -U0 <sha-a> <sha-b> -- <path>` in the original repository
   via `babashka.process/shell` (trimmed output, `GIT_CONFIG_*`
   cleared, `:continue true` — same hygiene as the private `run-git`;
   D4), parses hunk headers with a regex
   (`@@ -oldStart[,oldCount] +newStart[,newCount] @@`, omitted counts
   default to 1), discards body text, and returns
   `{:lines [...]}` or `{:error msg}` when git fails or output does not
   parse. Use the endpoint SHAs captured in step 2 as range endpoints;
   use `:to` for renames (D5). Runs against the original repo, never a
   checkout (design: "Line ranges for non-Clojure files"). Requires:
   step 3 (uses its checkout results' SHAs); can be unit-checked
   directly by exercising the private helper only through public
   behaviour in step 5. Check: scratch call on a fixture pair with a
   modified `.md` file returns expected hunk records; pure-insertion
   and pure-deletion hunks show correct zero counts.

5. **Wire non-Clojure entries.** Route every listed entry whose path
   is not Clojure through the step-4 helper, merging `:lines` (or
   `{:error msg}` under `:lines`) into the entry; renamed non-Clojure
   entries carry `:from`/`:to` from the listing unchanged (R5, R6, D3,
   D4). Confirm no entry ever carries file text or parsed forms for a
   non-Clojure path. Requires: step 4. Check: fixture with changed
   `.md` yields `{:status :modified :path ... :lines [...]}` and no
   text (AC3); an unparseable `.clj` entry coexists with healthy
   entries in the same result (AC4).

## Slice 3: acceptance tests, quality gates, artifacts

Steps:

6. **Extend shared fixtures.** In
   `test/structdelta/git_fixtures.clj`, add a builder producing one
   repo whose second commit contains: an edited `.clj` file, an added
   `.clj`, a deleted `.clj`, a content-preserving renamed `.clj`, an
   unparseable `.clj`, and a modified non-Clojure file (e.g. `.md`),
   plus tags/branches on both commits. Test infrastructure only.
   Requires: nothing (may run in parallel with slices 1–2). Check:
   `changed-files-between` on the pair shows the expected statuses.

7. **Write acceptance tests AC1–AC7** in
   `test/structdelta/core_test.clj`, one `deftest` per criterion,
   using step 6's builder and `fs/with-temp-dir`:
   - AC1: modified `.clj` entry's `:diff` matches
     `compare-top-level-forms` of the two contents exactly.
   - AC2: added/deleted `.clj` report all forms added/removed; renamed
     `.clj` carries `:from`/`:to` and a diff.
   - AC3: non-Clojure entry has `:lines`, no content text, no parsed
     forms.
   - AC4: unparseable `.clj` yields `{:error ...}` under `:diff`; all
     other entries present and correct in the same call.
   - AC5: snapshot the parent temp area before a successful call and
     after a call whose second `checkout-revision` fails (force via a
     fixture where the second endpoint becomes unresolvable between
     listing and checkout — e.g. invalid revision string that passes
     nothing; if no natural trigger exists, record in
     implementation.md how the failure was forced, possibly by pointing
     the function's internal flow at a deleted repo path mid-call;
     simplest acceptable approach: a non-repo path cannot work since it
     fails pre-checkout — use `with-redefs`-free approach if possible,
     otherwise record the technique chosen) — assert no stray dirs.
   - AC6: abbreviated SHA and unknown revision as either endpoint
     return `{:error ...}` in the existing style; tag and branch names
     resolve.
   - AC7: two identical calls produce equal results; `(-> result
     pr-str read-string)` round-trips unchanged.
   Edge cases with unit tests: empty range (identical revisions)
   returns `{:files []}` not an error (design decision 1); hunk header
   with omitted count defaults to 1 (exercised by a pure single-line
   insertion in the non-Clojure fixture). Requires: steps 3, 5, 6.
   Check: `clj -M:test` green.

8. **Quality gates.** Run `bb fmt check` (fix if needed) and `bb lint`;
   then `clj -M:test` and `bb test`, both green (R8, AC7 dual-runtime).
   Requires: step 7.

9. **Artifacts and commit.** Record execution decisions in
   `task-decisions.md` (fixture-builder placement, forced-failure
   technique for AC5, error-message wording); fill `implementation.md`
   log entries per slice; update `steps.md`; commit. No new project-
   decision promotion expected: all design decisions D1–D7 are task-
   scoped reuse choices already recorded in `task-decisions.md`; the
   direct-git-invocation duplication (D4) is flagged there for future
   promotion if a second consumer appears. Requires: step 8.

## Decisions implemented (design traceability)

- Design decision 1 (`diff-revision-range`, `{:files [...]}`, empty =
  `{:files []}`): steps 1, 7 (edge test).
- Design decision 2 (self-created temp dirs, cleanup in finally):
  steps 2, 7 (AC5).
- Design decision 3 (errors inside `:diff`/`:lines` as `{:error msg}`):
  steps 3, 5; verified by AC4.
- Design decision 4 (`git diff -U0`, hunk records, per-file
  invocation): step 4; verified by AC3.
- Design decision 5 (renamed non-Clojure keep `:from`/`:to`, ranges
  across range endpoints): steps 4–5.
- Design decision 6 (missing side reads as empty string): step 3;
  verified by AC2.
- Inherited constraints honoured: D7 (reuse `changed-files-between`,
  `checkout-revision`, `compare-top-level-forms` unchanged), R2
  revision-resolution reuse (step 1 passthrough, AC6), babashka
  compatibility and `babashka.fs`/`babashka.process` usage (R8, step
  8), core/git separation (no CLI surface).

## Risks and fallbacks

- Forced second-checkout failure for AC5: no natural fixture may make
  the *second* checkout fail while listing succeeds. Fallback order:
  (a) find a revision state where `checkout-revision` fails post-
  listing; (b) record in implementation.md that the failure was forced
  via test-only means and justify it meets R3's intent. The design's
  wording ("e.g. force the second checkout-revision to fail") permits
  implementation choice of mechanism.
- `run-git` hygiene duplication: accepted by design; if drift appears,
  the fallback is a small helper in `structdelta.git` — but that needs
  a design revision, so surface it as an obstacle rather than deciding
  silently.
- Git hunk-header parsing edge cases (e.g. paths with spaces under
  `-- <path>`): single-pathspec invocation avoids multi-file output
  quirks; if the fixture needs a spaced path for AC3 coverage, verify
  manually before relying on it.

## Self-review note

Covered: every design concept maps to a step; all seven ACs have named
tests (AC5's mechanism has an explicit fallback); edge cases enumerated
for empty range and hunk-count defaults. Gap check: no step edits
README or CLI (correct — excluded by requirements); `structdelta.git`
untouched (per D4). Ready to implement.