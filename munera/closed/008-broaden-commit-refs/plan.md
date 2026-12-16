# Plan: Broaden accepted commit refs

## Approach

One behavioural change in `src/structdelta/git.clj`: inside
`resolve-revision`, replace the regex matching and `resolve-tag-or-branch!`
helper with a single plumbing call, per design Algorithm:

```
git rev-parse --verify <revision>^{commit} --
```

Success yields `{:sha s}` from trimmed stdout; any non-zero exit yields
one-line `{:error "cannot resolve revision: <input>"}` (exact wording is
a task-internal detail). The existing guards (string revision, string
repo-path, repository presence) and the private `run-git` helper are
unchanged. Delete `full-sha-re`, `abbreviated-sha-re`,
`resolve-tag-or-branch!`, and the dedicated abbreviated-SHA error path.

All consumers inherit the broadened behaviour by delegation; no
call-site edits. Doc strings, README, bb.edn, and tests are updated to
drop assertions of the old restriction (R7).

Implementation order: three slices. Slice 1 makes the code change and
replaces the old-restriction tests with acceptance tests in the same
commit scope, so the suite is green after each slice. Slice 2 sweeps
docs. Slice 3 verifies both runtimes end to end and updates artifacts.

## Slice 1: resolve-revision rewrite and acceptance tests

Steps:

1. Rewrite `resolve-revision` per design Algorithm; delete
   `full-sha-re`, `abbreviated-sha-re`, `resolve-tag-or-branch!`, and
   the abbreviated-SHA error branch. Keep guards and `run-git` as-is.
   Update the `resolve-revision` doc string in the same edit (part of
   R7, cheap to do atomically). Implements design Summary/Algorithm/"What
   is removed"/"Guards kept unchanged"; satisfies R1–R3, R6 internally.
   Requires: nothing. Check: `clj -M:test` shows only the expected
   failures in old-restriction tests; REPL check on a scratch repo
   resolves `HEAD`, an abbreviated SHA, and `main~1`.
2. Fix fixtures where needed: ensure at least two reflog entries for
   HEAD (numeric selectors `HEAD@0}`/`HEAD@1}` per A1) and add fixture
   support for tag/ref name collision (A1a), a configured remote with a
   remote-tracking ref (A1b), and an uppercase-SHA case. The existing
   `fx/run-git!` helper is reused to obtain live git expectations.
   Requires: step 1. Check: fixture helpers work under both runtimes.
3. Replace old-restriction tests in `git_test.clj`
   (`abbreviated-sha-gives-error`, the tag-on-tree peel test wording,
   hex-named-ref note) and `core_test.clj` (abbreviated-SHA pass-through
   assertions) with acceptance tests per design Test strategy.

   Complete inventory of existing tests matching the narrow syntax
   (grep for `abbrev` and for "revision not found" / "not accepted"
   across all test namespaces before editing — grep `abbrev` catches
   abbreviated-SHA assertions that do not carry the old error phrases):
   - `git_test.clj`: `unknown-revision-gives-error` (all-zeros SHA —
     stays an error; only the message wording changes),
     `abbreviated-sha-gives-error` and
     `changed-files-abbreviated-sha-gives-error` (both replaced by
     acceptance tests), `head-specifier-gives-error` (`HEAD` becomes
     accepted — invert to a success expectation or fold into A1
     equivalence coverage), `unresolvable-specifier-gives-error`
     (`main~1` becomes an accepted class — invert or fold into A1),
     `changed-files-unknown-revision-gives-error` (stays an error;
     wording only), `changed-files-tree-named-tag-gives-error` (error
     stays per R3 peel; wording only).
   - `core_test.clj`: `changed-files-between-abbreviated-sha-gives-error`
     becomes a pass-through success test;
     `diff-revision-range-bad-endpoint-revisions-give-listing-errors-fails`
     (~line 312) uses an abbreviated SHA as a bad endpoint and asserts both
     endpoints error — after broadening, rework it so the abbreviated-SHA
     case becomes a success expectation (identical result to passing the
     full SHA), keeping an unresolvable-input case for the error path.
   - `cli_test.clj`: `failure-bad-revision` pins
     `#"revision not found: no-such-ref"` in stderr; must be updated to
     the new error wording (slice 2 step 1 owns this file).

   Then add acceptance tests per design Test strategy:
   - equivalence-to-live-git tests for each representative class
     (A1): abbreviated SHA, `HEAD`, `HEAD~1`, `main~1`, `v1.0^{}`,
     qualified ref (`refs/heads/main`, `refs/tags/v1.0`), numeric
     reflog entries; expected value from live
     `git rev-parse <rev>^{commit}` in the same fixture/run.
   - ambiguity test (A1a): explicit collision fixture; outcome taken
     from live git in the same run; success path carries only `{:sha s}`
     with no warning surfaced. Note: no cheap fixture exists for a
     genuinely unresolvable ambiguous input, so the R6 one-error shape on
     ambiguity failure is covered indirectly by the A3
     unresolvable-input tests; recorded as a deliberate gap in
     implementation.md. The existing
     `tag-and-branch-same-name-resolves-to-tag-succeeds` test pins a
     structdelta policy (annotated tag wins over branch on bare-name
     collision) that is design-owned under R6, not an implementation
     detail: decide during slice 1 whether to qualify the input to
     `refs/tags/shared-name` (keeps the tag-wins property via git's own
     precedence and removes the policy claim from structdelta) or to
     invert the expectation to match unqualified bare-name behaviour.
     The qualified-ref form is preferred because it keeps the coverage
     with no structdelta-owned tie-break rule; record the choice in
     implementation.md.
   - ruled classes (A1b): uppercase full SHA equals lowercase result;
     remote-tracking ref equals its target; sha256 fixture test skipped
     with reason when runtime git lacks `--object-format=sha256`.
   - unresolvable + option-looking inputs (A3): `no-such-ref`,
     `--help`, `--upload-pack=...` each give one `{:error msg}` naming
     the input.
   - guard regressions (A4) kept/extended: non-string revision and
     repo-path errors unchanged; non-repo path gives one error naming
     the input.
   Requires: step 2. Check: `clj -M:test` green.

Design decisions applied: single-call delegation, trailing `--`,
stderr ignored on success (partial ambiguity accepted silently), stable
summarising error message (git stderr not passed through).

## Slice 2: CLI end-to-end and documentation sweep

Steps:

1. Add/extend `cli_test.clj` coverage (A2/A3): broadened forms produce
   one diff on stdout with exit 0, identical to the equivalent full SHA
   (asserted directly: CLI result for the broadened revision equals the
   CLI result of passing both endpoint full SHAs);
   unresolvable revision gives one stderr line prefixed `structdelta:`,
   empty stdout, exit 1; option-looking inputs fail the same way. Update
   the pinned `#"revision not found: no-such-ref"` match in
   `failure-bad-revision` to the new error wording.
   Requires: slice 1. Check: `clj -M:test` green.
2. Sweep user-facing text (R7/A5): doc strings in `git.clj`
   (`resolve-revision` done in slice 1; namespace doc line "full SHA,
   tag, or branch name"; `checkout-revision`; `changed-files` parameter
   doc and its "abbreviated revision" wording), `core.clj`
   (`changed-files-between`, including the "by full SHA, tag name, or
   ..." line in the namespace area), README (usage section lists
   "commit SHA, tag, or branch"), and bb.edn task docs. Replace every
   assertion of the narrow syntax; describe broadened acceptance per
   simplified technical English.
   Requires: step 1 (CLI behaviour fixed before docs are written).
   Check: grep for "abbreviated", "full SHA", "40-character" finds no
   stale restriction claims.

## Slice 3: dual-runtime verification and artifacts

Steps:

1. Run `clj -M:test` and `bb test`; both green (A6, dual-runtime
   constraint). Requires: slices 1–2. Check: exit status 0 for both;
   the sha256 skip-with-reason path visible in output or noted as
   exercised/skipped deterministically.
2. Update `steps.md` checkboxes and `implementation.md`; commit.
   Requires: step 1.

## Review coverage (plan → acceptance criteria)

- A1: slice 1 step 3 (equivalence tests). A1a: slice 1 step 3.
- A1b: slice 1 steps 2–3 (uppercase, sha256 skip-with-reason,
  remote-tracking). A2: slice 1 step 3 (library) + slice 2 step 1
  (CLI identical-to-full-SHA, D-07 failure shape).
- A3: slice 1 step 3 (unresolvable/option-looking) + slice 2 step 1
  (CLI). A4: slice 1 step 3 (guard regressions). A5: slice 2 step 2.
- A6: slice 3 step 1. R7 doc sweep: slice 2 step 2 (resolve-revision
  doc string done atomically in slice 1 step 1).
- Design "What is removed": slice 1 step 1. Guards kept: enforced by
  unchanged code plus A4 tests.

Not covered beyond the above: nothing; the plan maps every acceptance
criterion to a slice.

## Decisions made in this plan

- Three slices, with doc-string edits for `resolve-revision` folded
  into the rewrite (atomic, avoids a doc/code mismatch window).
- CLI tests live in slice 2 rather than slice 1, keeping slice 1 focused
  on library behaviour and keeping each runtime verification cheap.
- Error wording pinned by tests only; plan does not fix final phrasing
  (design leaves it open deliberately).